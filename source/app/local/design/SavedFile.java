package app.local.design;

import android.net.Uri;

import org.json.JSONObject;

import java.io.File;
import java.util.Locale;

import app.morphe.extension.shared.patches.SaveOffer;

/** One saved video or song, as the Downloads page shows it. It does not change; after a change the page asks for a new one. */
final class SavedFile {
    /** Finds the notes of this file, see {@link SavedFiles}. */
    final String key;
    final Uri uri;
    /** The name of the file with its ending, and its kind, for example "video/mp4". */
    final String name, type;
    final String title, channel, quality, videoId;
    /** In bytes, in milliseconds since 1970, and in milliseconds. */
    final long size, date, length;
    /** The picture that the app keeps for this file, or null. */
    final File picture;
    /** True when the user has chosen the picture, and true when YouTube's picture is there too. */
    final boolean ownPicture, hasFirstPicture;
    /** True when the user took it out of the app's list. The file itself is still on the phone. */
    final boolean hidden;

    /** Puts together what Android knows of the file and what the app has noted about it. */
    SavedFile(String key, Uri uri, String name, String type, long size, long date, long length, String channel, String quality, JSONObject notes, File pictures) {
        this.key = key;
        this.uri = uri;
        this.name = name;
        this.type = type == null ? "" : type;
        this.size = size;
        this.date = date;
        this.length = length > 0 ? length : notes.optLong("length");
        int dot = name.lastIndexOf('.');
        // When the file got another name in another app, the noted title is no longer right.
        title = name.equals(notes.optString("name")) ? notes.optString("title", name) : dot > 0 ? name.substring(0, dot) : name;
        this.channel = notes.optString("channel", channel == null ? "" : channel);
        this.quality = notes.optString("quality", quality == null ? "" : quality);
        videoId = notes.optString("video");
        ownPicture = notes.optBoolean("own");
        hidden = notes.optBoolean("hidden");
        File first = new File(pictures, notes.optString("picture", "none")), own = own(first);
        hasFirstPicture = first.isFile();
        picture = ownPicture && own.isFile() ? own : hasFirstPicture ? first : null;
    }

    /** Where the picture that the user chose is kept, beside YouTube's picture. */
    static File own(File first) {
        return new File(first.getPath() + ".own");
    }

    /** True for a song, false for a video. */
    boolean isSound() {
        return type.startsWith("audio/");
    }

    /** The ending of the file name with its dot, for example ".mp4". */
    String ending() {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot) : "";
    }

    /** The facts in one line, for example "MP4 · 720p · 14 MB". */
    String facts() {
        return kind() + (quality.isEmpty() ? "" : quality + " · ") + SaveOffer.megabytes(size);
    }

    /** The same for the list, where there is less room: "MP3 · 3.8 MB" for a song, "720p · 14 MB" for a video. */
    String shortFacts() {
        return (isSound() || quality.isEmpty() ? kind() : quality + " · ") + SaveOffer.megabytes(size);
    }

    /** The kind as the file's ending says it, for example "MP4 · ". */
    private String kind() {
        return ending().isEmpty() ? "" : ending().substring(1).toUpperCase(Locale.ROOT) + " · ";
    }

    /** A length of time the way players write it, for example "2:30" or "1:02:30". */
    static String time(long milliseconds) {
        long seconds = Math.max(0, milliseconds) / 1000;
        long hours = seconds / 3600, minutes = seconds / 60 % 60;
        return hours > 0 ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds % 60) : String.format(Locale.US, "%d:%02d", minutes, seconds % 60);
    }
}
