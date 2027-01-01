package app.local.design;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.morphe.extension.shared.patches.FileTags;

/**
 * The videos and songs that the app has saved on the phone: the list of them, and what can be done with one. Android
 * knows the files; the channel, the size of the picture and YouTube's picture are noted by the app itself. None of
 * this needs the internet. The functions that read or change files take a moment: never call them on the main thread.
 */
public final class SavedFiles {
    /** The name of our notes, and of the folder for the pictures. */
    private static final String NOTES = "local_downloads";
    private static final int MOST = 1000;
    /** Notes about a file that is gone are kept for a day, in case the phone's storage was only away for a moment. */
    private static final long FORGET_AFTER_MS = 24 * 3600 * 1000L;

    /** Something did not work. The words are written for the user. */
    static final class Problem extends Exception {
        /** Keeps the words, and the reason for the log. */
        Problem(String words, Throwable reason) {
            super(words, reason);
            Log.e(Setup.TAG, words, reason);
        }
    }

    private SavedFiles() {
    }

    /** Our notes, one for each file. */
    private static SharedPreferences notes(Context context) {
        return context.getSharedPreferences(NOTES, Context.MODE_PRIVATE);
    }

    /** The folder for the pictures. */
    private static File pictures(Context context) {
        return new File(context.getFilesDir(), NOTES);
    }

    /** Finds the notes of a file: by its number in Android's list, or by its whole address when it is in a folder that the user picked. */
    static String key(Uri file) {
        return MediaStore.AUTHORITY.equals(file.getAuthority()) ? file.getLastPathSegment() : file.toString();
    }

    /** True for a file in a folder that the user picked in the app's settings. Android has other functions for those. */
    private static boolean isPicked(String key) {
        return key.startsWith("content:");
    }

    /** What is noted about one file. Empty when the app knows nothing of it. */
    private static JSONObject note(Context context, String key) {
        try {
            return new JSONObject(notes(context).getString(key, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /** Called when a download is ready: notes where it comes from, and keeps YouTube's picture of it. */
    public static void remember(Context context, Uri file, String title, String channel, String quality, String videoId, byte[] picture) {
        try {
            JSONObject note = new JSONObject().put("title", title).put("channel", channel).put("quality", quality).put("video", videoId)
                    .put("date", System.currentTimeMillis()).put("name", nameOf(context, file));
            if (picture != null) {
                note.put("picture", newPictureName());
                write(new File(pictures(context), note.getString("picture")), picture);
            }
            // Of a file in a picked folder Android does not know the length.
            if (isPicked(key(file))) note.put("length", lengthOf(context, file));
            keep(context, key(file), note);
        } catch (IOException | JSONException | RuntimeException e) {
            // The file itself is there. The list then shows what Android knows of it.
            Log.e(Setup.TAG, "could not note the saved file", e);
        }
    }

    /** How long a video or song is, in milliseconds. */
    private static long lengthOf(Context context, Uri file) {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(context, file);
            return Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
        } catch (RuntimeException e) {
            return 0;
        } finally {
            close(reader);
        }
    }

    /** A name for a picture that no other picture has. */
    private static String newPictureName() {
        return Long.toString(System.currentTimeMillis(), 36) + Long.toString(System.nanoTime(), 36) + ".jpg";
    }

    /** Writes a small file whole, or not at all. */
    private static void write(File file, byte[] bytes) throws IOException {
        File folder = file.getParentFile(), half = new File(file.getPath() + ".new");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("no folder " + folder);
        try (FileOutputStream to = new FileOutputStream(half)) {
            to.write(bytes);
        }
        if (!half.renameTo(file)) throw new IOException("could not keep " + file);
    }

    /** All saved files that are still there, the newest first. Also the hidden ones, which only the phone shows. */
    static List<SavedFile> all(Context context) {
        List<SavedFile> files = new ArrayList<>();
        Set<String> there = new HashSet<>();
        boolean sure = addDownloads(context, null, files);
        for (String key : notes(context).getAll().keySet()) {
            SavedFile file = isPicked(key) ? inPickedFolder(context, key) : null;
            if (file != null) files.add(file);
        }
        for (SavedFile file : files) there.add(file.key);
        files.sort((a, b) -> Long.compare(b.date, a.date));
        if (sure) forgetGone(context, there);
        return files;
    }

    /** One file as it is now, or null when it is gone. */
    static SavedFile find(Context context, String key) {
        if (isPicked(key)) return inPickedFolder(context, key);
        List<SavedFile> files = new ArrayList<>();
        addDownloads(context, key, files);
        return files.isEmpty() ? null : files.get(0);
    }

    /** The same for the address of a file, as the notification has it. */
    static SavedFile find(Context context, Uri file) {
        return find(context, key(file));
    }

    /** Asks Android for the films and songs in the Download folder that belong to this app, or for only one of them. Returns false when Android gives no sure answer. */
    private static boolean addDownloads(Context context, String only, List<SavedFile> files) {
        Uri all = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        List<String> wanted = new ArrayList<>();
        for (String column : new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.DURATION, MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT}) wanted.add(column);
        if (Build.VERSION.SDK_INT >= 30) wanted.add(MediaStore.MediaColumns.ARTIST);
        String mine = MediaStore.MediaColumns.OWNER_PACKAGE_NAME + " = ? AND " + MediaStore.MediaColumns.IS_PENDING + " = 0 AND ("
                + MediaStore.MediaColumns.MIME_TYPE + " LIKE 'video/%' OR " + MediaStore.MediaColumns.MIME_TYPE + " LIKE 'audio/%')";
        if (only != null) mine += " AND " + MediaStore.MediaColumns._ID + " = " + Long.parseLong(only);
        File pictures = pictures(context);
        try (Cursor found = context.getContentResolver().query(all, wanted.toArray(new String[0]), mine, new String[]{context.getPackageName()}, MediaStore.MediaColumns._ID + " DESC")) {
            if (found == null) return false;
            while (found.moveToNext() && files.size() < MOST) {
                String key = Long.toString(found.getLong(0)), type = found.getString(2);
                int width = found.getInt(6), height = found.getInt(7), small = width > 0 ? Math.min(width, height) : height;
                String quality = small > 0 && type.startsWith("video/") ? small + "p" : null, artist = Build.VERSION.SDK_INT >= 30 ? found.getString(8) : null;
                if (MediaStore.UNKNOWN_STRING.equals(artist)) artist = null;
                files.add(new SavedFile(key, ContentUris.withAppendedId(all, found.getLong(0)), found.getString(1), type, found.getLong(3),
                        found.getLong(4) * 1000, found.getLong(5), artist, quality, note(context, key), pictures));
            }
            return Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState());
        } catch (RuntimeException e) {
            Log.e(Setup.TAG, "could not list the saved files", e);
            return false;
        }
    }

    /** A file in a folder that the user picked in the app's settings, or null when it is gone. */
    private static SavedFile inPickedFolder(Context context, String key) {
        Uri file = Uri.parse(key);
        String[] wanted = {DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE};
        try (Cursor found = context.getContentResolver().query(file, wanted, null, null, null)) {
            if (found == null || !found.moveToFirst()) return null;
            JSONObject note = note(context, key);
            return new SavedFile(key, file, found.getString(0), found.getString(1), found.getLong(2), note.optLong("date"), 0, null, null, note, pictures(context));
        } catch (RuntimeException e) {
            // Deleted, or the user has taken the folder away from the app.
            return null;
        }
    }

    /** Throws away the notes and pictures of files that have been gone for a day. */
    private static void forgetGone(Context context, Set<String> there) {
        long now = System.currentTimeMillis();
        for (String key : notes(context).getAll().keySet()) {
            JSONObject note = note(context, key);
            long gone = note.optLong("gone");
            try {
                if (there.contains(key)) {
                    if (gone > 0) keep(context, key, note.put("gone", 0));
                } else if (gone == 0) {
                    keep(context, key, note.put("gone", now));
                } else if (now - gone > FORGET_AFTER_MS) {
                    forget(context, key);
                }
            } catch (JSONException e) {
                Log.e(Setup.TAG, "could not note that a file is gone", e);
            }
        }
    }

    /** Writes the notes of one file. */
    private static void keep(Context context, String key, JSONObject note) {
        notes(context).edit().putString(key, note.toString()).commit();
    }

    /** Throws away what is noted about one file, with its pictures. */
    private static void forget(Context context, String key) {
        String picture = note(context, key).optString("picture");
        if (!picture.isEmpty()) {
            File first = new File(pictures(context), picture);
            first.delete();
            SavedFile.own(first).delete();
        }
        notes(context).edit().remove(key).commit();
    }

    /** The name that a file really has, with its ending. Android adds a number when the name was taken. */
    private static String nameOf(Context context, Uri file) throws IOException {
        try (Cursor found = context.getContentResolver().query(file, new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
            if (found == null || !found.moveToFirst()) throw new IOException("the file is not there");
            return found.getString(0);
        }
    }

    /** The free space on the phone, in bytes. */
    static long free(Context context) {
        return new StatFs(context.getFilesDir().getPath()).getAvailableBytes();
    }

    /** True when a file can still be opened. Android's list may name one that somebody else has taken away. */
    static boolean isThere(Context context, SavedFile file) {
        try (ParcelFileDescriptor open = context.getContentResolver().openFileDescriptor(file.uri, "r")) {
            return open != null;
        } catch (FileNotFoundException e) {
            return false;
        } catch (IOException | RuntimeException e) {
            // Something else is wrong. Better not to say that the file is gone.
            return true;
        }
    }

    /** Takes a file out of the app's list, or puts it back. The file itself stays as it is. */
    static void hide(Context context, SavedFile file, boolean hidden) throws Problem {
        try {
            keep(context, file.key, noteWithFacts(context, file).put("hidden", hidden));
        } catch (JSONException e) {
            throw new Problem("The list could not be changed.", e);
        }
    }

    /** Deletes a file from the phone. */
    static void delete(Context context, SavedFile file) throws Problem {
        ContentResolver files = context.getContentResolver();
        Exception reason = null;
        try {
            if (isPicked(file.key)) DocumentsContract.deleteDocument(files, file.uri);
            else files.delete(file.uri, null, null);
        } catch (IOException | RuntimeException e) {
            reason = e;
        }
        if (find(context, file.key) != null) throw new Problem("Android did not let the app delete this file. You can delete it in the phone's own Files app.", reason);
        forget(context, file.key);
    }

    /** Gives a file another name, outside and inside, because players show the one inside. Returns the file as it is then. */
    static SavedFile rename(Context context, SavedFile file, String title) throws Problem {
        ContentResolver files = context.getContentResolver();
        String wanted = FileTags.fileName(title);
        // A dot at the start would hide the file.
        while (wanted.startsWith(".")) wanted = wanted.substring(1).trim();
        if (wanted.isEmpty()) throw new Problem("This name has no letters that a file can have. Please take a different one.", null);
        wanted += file.ending();
        try {
            // First everything that is known now, because the new name could otherwise hide it.
            JSONObject note = noteWithFacts(context, file);
            Uri now = file.uri;
            if (!wanted.equals(file.name)) {
                if (isPicked(file.key)) {
                    Uri moved = DocumentsContract.renameDocument(files, file.uri, wanted);
                    if (moved != null) now = moved;
                } else {
                    ContentValues name = new ContentValues();
                    name.put(MediaStore.MediaColumns.DISPLAY_NAME, wanted);
                    files.update(file.uri, name, null, null);
                }
            }
            note.put("title", title.trim()).put("name", nameOf(context, now));
            if (!key(now).equals(file.key)) notes(context).edit().remove(file.key).commit();
            keep(context, key(now), note);
            SavedFile renamed = find(context, now);
            writeTags(context, renamed, null);
            return renamed;
        } catch (IOException | JSONException | RuntimeException e) {
            throw new Problem("This name did not work. Perhaps another file already has it. Please take a different one.", e);
        }
    }

    /** Gives a file another picture, or YouTube's picture again when "picture" is null. Returns the file as it is then. */
    static SavedFile changePicture(Context context, SavedFile file, byte[] picture) throws Problem {
        try {
            JSONObject note = noteWithFacts(context, file);
            if (note.optString("picture").isEmpty()) note.put("picture", newPictureName());
            File first = new File(pictures(context), note.getString("picture")), own = SavedFile.own(first);
            if (picture != null) write(own, picture);
            else if (own.delete() && first.isFile()) picture = Files.readAllBytes(first.toPath());
            keep(context, file.key, note.put("own", own.isFile()));
            // So the phone's own apps show the picture too. Only a WebM video has no place for it.
            if (picture != null) writeTags(context, file, picture);
            return find(context, file.key);
        } catch (IOException | JSONException | RuntimeException e) {
            throw new Problem("The picture could not be changed. Perhaps the phone has no free space.", e);
        }
    }

    /** The notes of a file. When there are none, for example for a file of an older version, they are made from what is known. */
    private static JSONObject noteWithFacts(Context context, SavedFile file) throws JSONException {
        JSONObject note = note(context, file.key);
        if (!file.name.equals(note.optString("name"))) note.put("title", file.title).put("name", file.name);
        if (!note.has("channel")) note.put("channel", file.channel).put("quality", file.quality).put("date", file.date);
        return note;
    }

    /** Writes the title, the channel and the picture into the file itself. Without a picture the one that it has stays. */
    private static void writeTags(Context context, SavedFile file, byte[] picture) throws IOException {
        if (file == null) return;
        if (picture == null) picture = file.picture != null ? Files.readAllBytes(file.picture.toPath()) : pictureInside(context, file);
        FileTags.write(context, file.uri, file.type, file.title, file.channel, picture);
    }

    /** The picture that is in the file itself, or null. */
    static byte[] pictureInside(Context context, SavedFile file) {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(context, file.uri);
            return reader.getEmbeddedPicture();
        } catch (RuntimeException e) {
            return null;
        } finally {
            close(reader);
        }
    }

    /** Closes a reader. Newer Androids say that this can fail, which changes nothing here. */
    static void close(MediaMetadataRetriever reader) {
        try {
            reader.release();
        } catch (IOException | RuntimeException e) {
            Log.w(Setup.TAG, "a film did not close", e);
        }
    }

    /** Notes where the user stopped, so that a long video goes on there next time. 0 begins anew. */
    static void noteStop(Context context, SavedFile file, int milliseconds) {
        try {
            keep(context, file.key, noteWithFacts(context, file).put("stop", milliseconds));
        } catch (JSONException e) {
            Log.w(Setup.TAG, "could not note the place", e);
        }
    }

    /** Where the user stopped last time, in milliseconds. */
    static int lastStop(Context context, SavedFile file) {
        return note(context, file.key).optInt("stop");
    }

    /** Lets the user send a file to somebody or to another app. */
    static void share(Context context, SavedFile file) {
        Uri address = SharedFiles.address(context, file);
        Intent send = new Intent(Intent.ACTION_SEND).setType(file.type).putExtra(Intent.EXTRA_STREAM, address).putExtra(Intent.EXTRA_TITLE, file.title);
        // With this the window for sharing shows the file, and the app that gets it may read it.
        send.setClipData(new ClipData(file.title, new String[]{file.type}, new ClipData.Item(address)));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.startActivity(Intent.createChooser(send, null));
    }

    /** Opens a file in another app of the phone. Returns false when there is none for it. */
    static boolean openElsewhere(Context context, SavedFile file) {
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(file.uri, file.type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            context.startActivity(Intent.createChooser(view, null));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(Setup.TAG, "no player for " + file.type, e);
            return false;
        }
    }
}
