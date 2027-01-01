package app.morphe.extension.shared.patches;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.BitmapFactory;
import android.media.MediaDataSource;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import app.local.design.Mp3Writer;

/**
 * Puts a title, an artist and a picture into a finished file, so that the phone's own apps show them too.
 * The sound and the film in the file stay exactly as they are.
 */
public final class FileTags {
    /** The names of the parts of an MP4 file, as numbers. */
    private static final int MOOV = 0x6d6f6f76, MOOF = 0x6d6f6f66, UDTA = 0x75647461, META = 0x6d657461, FREE = 0x66726565;
    /** The table of contents of a film that lasts many hours is still smaller than this. */
    public static final int BIGGEST_TABLE = 64 << 20;

    private FileTags() {
    }

    /** Makes a file name out of a title, without the signs that Android does not allow there. */
    public static String fileName(String title) {
        return OfflineVideoExporter.getFileName(title);
    }

    /** Writes the tags into a file that this app has saved. Returns false when such a file has no place for them, as WebM. */
    public static boolean write(Context context, Uri file, String type, String title, String artist, byte[] picture) throws IOException {
        ContentResolver files = context.getContentResolver();
        if ("video/mp4".equals(type)) {
            try (ParcelFileDescriptor open = open(files, file, "rw")) {
                return writeFilm(open.getFileDescriptor(), title, artist, picture);
            }
        }
        boolean mp3 = "audio/mpeg".equals(type);
        if (!mp3 && !"audio/mp4".equals(type)) return false;
        // The new song is first made beside the old one. So nothing is lost when something goes wrong.
        File made = File.createTempFile("song", null, context.getCacheDir());
        try {
            try (ParcelFileDescriptor open = open(files, file, "r"); OutputStream to = new BufferedOutputStream(new FileOutputStream(made), 1 << 16)) {
                if (mp3) writeMp3(open.getFileDescriptor(), to, title, artist, picture);
                else AudioTagWriter.writeMp4(new Source(open), to, new AudioTagWriter.Tags(title, artist, null, artwork(picture), null), () -> {
                });
            }
            try (FileInputStream from = new FileInputStream(made); ParcelFileDescriptor open = open(files, file, "rwt")) {
                copy(from.getChannel(), 0, new FileOutputStream(open.getFileDescriptor()).getChannel());
            }
            return true;
        } finally {
            made.delete();
        }
    }

    /** Opens a file of the phone's Download folder. */
    private static ParcelFileDescriptor open(ContentResolver files, Uri file, String how) throws IOException {
        ParcelFileDescriptor open = files.openFileDescriptor(file, how);
        if (open == null) throw new FileNotFoundException(file.toString());
        return open;
    }

    /** The picture in the way the app's own writer wants it. */
    private static AudioTagWriter.Artwork artwork(byte[] picture) {
        if (picture == null) return null;
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(picture, 0, picture.length, size);
        return new AudioTagWriter.Artwork(picture, size.outMimeType, size.outWidth, size.outHeight);
    }

    /** Copies everything from a place on to the end. */
    private static void copy(FileChannel from, long start, FileChannel to) throws IOException {
        for (long at = start, end = from.size(); at < end; ) at += from.transferTo(at, end - at, to);
    }

    /** An MP3 with new tags: they stand in front of the sound, and the old ones are left out. */
    private static void writeMp3(FileDescriptor file, OutputStream to, String title, String artist, byte[] picture) throws IOException {
        FileChannel from = new FileInputStream(file).getChannel();
        ByteBuffer head = ByteBuffer.allocate(10);
        long sound = 0;
        if (from.read(head, 0) == 10 && head.get(0) == 'I' && head.get(1) == 'D' && head.get(2) == '3') {
            sound = 10 + (head.get(6) << 21 | head.get(7) << 14 | head.get(8) << 7 | head.get(9));
        }
        to.write(Mp3Writer.names(title, artist, picture, picture == null ? null : kind(picture)));
        byte[] piece = new byte[1 << 16];
        ByteBuffer room = ByteBuffer.wrap(piece);
        for (int count; (count = from.read(room, sound)) > 0; sound += count) {
            to.write(piece, 0, count);
            room.clear();
        }
    }

    /** What kind of picture it is. Only these two are allowed in songs and films. */
    private static String kind(byte[] picture) {
        return picture[0] == (byte) 0x89 ? "image/png" : "image/jpeg";
    }

    /**
     * Writes the tags into an MP4 film. Its table of contents is written once more at another place of the file, now
     * with the tags, and only then the old one is given up. So also a big film is ready at once, and it can be played at any moment.
     */
    static boolean writeFilm(FileDescriptor file, String title, String artist, byte[] picture) throws IOException {
        FileChannel from = new FileInputStream(file).getChannel();
        FileChannel to = new FileOutputStream(file).getChannel();
        long end = from.size(), at = 0, place = -1, length = 0;
        // The biggest empty room. Empty parts side by side are one room.
        long room = -1, free = 0, start = -1, stop = -1;
        ByteBuffer head = ByteBuffer.allocate(16);
        while (at + 8 <= end) {
            head.clear();
            from.read(head, at);
            long size = head.getInt(0) & 0xffffffffL;
            int name = head.getInt(4);
            if (name == MOOV) {
                place = at;
                length = size;
            }
            if (size == 1) size = head.getLong(8);
            else if (name == FREE) {
                if (stop != at) start = at;
                stop = at + size;
                if (stop - start > free) {
                    room = start;
                    free = stop - start;
                }
            }
            // Films that are cut into many pieces would need another way. The app does not make such files.
            if (size < 8 || name == MOOF) return false;
            at += size;
        }
        if (at != end || place < 0 || length < 8 || length > BIGGEST_TABLE) return false;
        byte[] table = new byte[(int) length];
        ByteBuffer old = ByteBuffer.wrap(table);
        while (old.hasRemaining() && from.read(old, place + old.position()) > 0) ;
        byte[] made = withTags(table, title, artist, picture);
        if (free == made.length || free >= made.length + 8) {
            // It fits into empty room, for example where an earlier table was. First that becomes one empty part. The
            // first bytes of the table come last, only they make it count: the film can be played at any moment.
            write(to, ByteBuffer.allocate(4).putInt((int) free).array(), room);
            if (free > made.length) write(to, ByteBuffer.allocate(8).putInt((int) (free - made.length)).putInt(FREE).array(), room + made.length);
            write(to, Arrays.copyOfRange(made, 8, made.length), room + 8);
            write(to, Arrays.copyOf(made, 8), room);
        } else {
            try {
                write(to, made, end);
            } catch (IOException | RuntimeException e) {
                // For example no free space on the phone: the film stays as it was.
                to.truncate(end);
                throw e;
            }
            end += made.length;
        }
        if (place + length == end) to.truncate(place);
        else write(to, ByteBuffer.allocate(4).putInt(FREE).array(), place + 4);
        return true;
    }

    /** Writes bytes to one place of a file. */
    private static void write(FileChannel to, byte[] bytes, long place) throws IOException {
        ByteBuffer left = ByteBuffer.wrap(bytes);
        while (left.hasRemaining()) to.write(left, place + left.position());
    }

    /** The table of contents of a film with the tags in it. Everything else in it stays. */
    public static byte[] withTags(byte[] table, String title, String artist, byte[] picture) throws IOException {
        ByteArrayOutputStream kept = new ByteArrayOutputStream(table.length), user = new ByteArrayOutputStream();
        ByteBuffer parts = ByteBuffer.wrap(table);
        for (int at = 8, size; at + 8 <= table.length; at += size) {
            size = size(parts, at, table.length);
            if (parts.getInt(at + 4) != UDTA) {
                kept.write(table, at, size);
                continue;
            }
            for (int inner = at + 8, part; inner + 8 <= at + size; inner += part) {
                part = size(parts, inner, at + size);
                if (parts.getInt(inner + 4) != META) user.write(table, inner, part);
            }
        }
        byte[] handler = new byte[25];
        System.arraycopy(bytes("mdirappl"), 0, handler, 8, 8);
        byte[] list = box("ilst", text("\u00a9nam", title), text("\u00a9ART", artist), picture(picture));
        user.write(box("meta", new byte[4], box("hdlr", handler), list));
        return box("moov", kept.toByteArray(), box("udta", user.toByteArray()));
    }

    /** The size of one part, which must end inside the part around it. */
    private static int size(ByteBuffer parts, int at, int end) throws IOException {
        int size = parts.getInt(at);
        if (size < 8 || at + size > end) throw new IOException("an unusual film");
        return size;
    }

    /** One line of text among the tags, or nothing. */
    private static byte[] text(String name, String text) throws IOException {
        if (text == null || text.isEmpty()) return new byte[0];
        return box(name, box("data", new byte[]{0, 0, 0, 1, 0, 0, 0, 0}, text.getBytes(StandardCharsets.UTF_8)));
    }

    /** The picture among the tags, or nothing. */
    private static byte[] picture(byte[] picture) throws IOException {
        if (picture == null) return new byte[0];
        byte kind = (byte) (kind(picture).equals("image/png") ? 14 : 13);
        return box("covr", box("data", new byte[]{0, 0, 0, kind, 0, 0, 0, 0}, picture));
    }

    /** One part of an MP4 file: its size, its name, and what is in it. */
    public static byte[] box(String name, byte[]... inside) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(all);
        int size = 8;
        for (byte[] part : inside) size += part.length;
        out.writeInt(size);
        out.write(bytes(name));
        for (byte[] part : inside) out.write(part);
        return all.toByteArray();
    }

    /** Letters as bytes, one byte for each. */
    public static byte[] bytes(String letters) {
        return letters.getBytes(StandardCharsets.ISO_8859_1);
    }

    /** Lets the app's own writer read from an open file. */
    private static final class Source extends MediaDataSource {
        private final FileChannel from;

        /** Reads from this file. */
        Source(ParcelFileDescriptor file) {
            from = new FileInputStream(file.getFileDescriptor()).getChannel();
        }

        /** Reads a piece from one place. -1 says that the file ends before it. */
        @Override public int readAt(long place, byte[] to, int start, int count) throws IOException {
            return count == 0 ? 0 : from.read(ByteBuffer.wrap(to, start, count), place);
        }

        /** How long the file is. */
        @Override public long getSize() throws IOException {
            return from.size();
        }

        /** The one who opened the file also closes it. */
        @Override public void close() {
        }
    }
}
