package app.local.design;

import java.io.Closeable;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Reads one of YouTube's WebM files from front to back. Such a file holds either the picture or the sound of a film.
 * Android could read it too, but it asks another process for every single picture, which takes many times longer.
 */
final class WebmFile implements Closeable {
    /** The names of the parts of a WebM file, as numbers. */
    static final int EBML = 0x1a45dfa3, SEGMENT = 0x18538067, INFO = 0x1549a966, TRACKS = 0x1654ae6b, CLUSTER = 0x1f43b675;
    static final int TIME_UNIT = 0x2ad7b1, DURATION = 0x4489, TRACK = 0xae, CLUSTER_TIME = 0xe7;
    private static final int TRACK_NUMBER = 0xd7, CODEC = 0x86, CODEC_HEAD = 0x63a2, PIECE = 0xa3, GROUP = 0xa0, GROUP_PIECE = 0xa1;
    /** Times in the file are milliseconds: so many nanoseconds. */
    static final int MILLISECOND = 1000000;
    private static final int WINDOW = 1 << 18;

    private final FileInputStream file;
    private final FileChannel from;
    private final long end;
    /** A piece of the file that is in memory, and where in the file it lies. */
    private final byte[] window = new byte[WINDOW];
    private long windowAt;
    private int windowSize;

    /** The very first part of the file, which says what kind of file it is. */
    byte[] front;
    /** What the decoder has to know before it starts, or null. */
    byte[] head;
    /** The kind of picture or sound, for example "A_OPUS". */
    String codec;
    /** How long it lasts, in milliseconds. */
    double duration;
    private byte[] track;
    /** Where in "track" its number stands. */
    private int numberAt;

    /** Where the next part begins. After {@link #part} the name and the size of the part, and "at" stands behind them. */
    private long at;
    private int name;
    private long size;

    private long clusterTime;
    /** The piece that {@link #next} has found: where it lies, and in it the block with the picture or the sound. */
    private long piece, pieceSize, block, blockSize, time;
    private boolean group, key;

    /** Opens a file and reads everything that stands in front of the first picture or sound. */
    WebmFile(File name) throws IOException {
        file = new FileInputStream(name);
        from = file.getChannel();
        end = from.size();
        try {
            open();
        } catch (IOException | RuntimeException e) {
            file.close();
            throw e;
        }
    }

    /** Reads the start of the file. */
    private void open() throws IOException {
        part();
        if (name != EBML) throw new Unusual("not a WebM file");
        front = bytes(0, at + size);
        at += size;
        part();
        if (name != SEGMENT) throw new Unusual("no film in the file");
        while (at < end) {
            long start = at;
            part();
            if (name == CLUSTER) {
                at = start;
                break;
            }
            if (name == INFO) readInfo(bytes(at, size));
            if (name == TRACKS) readTracks(bytes(at, size));
            at += size;
        }
        if (track == null) throw new Unusual("no track");
    }

    /** Reads how long it lasts. */
    private void readInfo(byte[] info) throws IOException {
        int[] unit = find(info, 0, TIME_UNIT), length = find(info, 0, DURATION);
        if (unit != null && number(info, unit) != MILLISECOND) throw new Unusual("another kind of time");
        if (length != null) duration = length[1] - length[0] == 4 ? ByteBuffer.wrap(info).getFloat(length[0]) : ByteBuffer.wrap(info).getDouble(length[0]);
    }

    /** Reads what the file holds. It has to be one picture or one sound. */
    private void readTracks(byte[] tracks) throws IOException {
        int[] only = find(tracks, 0, TRACK);
        if (only == null || find(tracks, only[1], TRACK) != null) throw new Unusual("not one track");
        track = Arrays.copyOfRange(tracks, only[0], only[1]);
        int[] number = find(track, 0, TRACK_NUMBER), kind = find(track, 0, CODEC), first = find(track, 0, CODEC_HEAD);
        if (number == null || number[1] - number[0] != 1 || track[number[0]] <= 0 || track[number[0]] > 126 || kind == null) throw new Unusual("an unusual track");
        numberAt = number[0];
        codec = new String(track, kind[0], kind[1] - kind[0], StandardCharsets.ISO_8859_1);
        if (first != null) head = Arrays.copyOfRange(track, first[0], first[1]);
    }

    /** What the file says about its picture or sound, for a new film in which it has this number. */
    byte[] track(int number) {
        byte[] copy = track.clone();
        copy[numberAt] = (byte) number;
        return copy;
    }

    /** Looks for a part by its name, from a place on. Returns where its content begins and ends, or null. */
    private static int[] find(byte[] parts, int from, int wanted) throws Unusual {
        for (int at = from; at < parts.length; ) {
            int nameLength = length(parts[at], 4);
            int found = (int) read(parts, at, nameLength, 0xff);
            at += nameLength;
            if (at >= parts.length) break;
            int sizeLength = length(parts[at], 8);
            long size = read(parts, at, sizeLength, 0xff >> sizeLength);
            at += sizeLength;
            if (size > parts.length - at) throw new Unusual("a part is cut off");
            if (found == wanted) return new int[]{at, at + (int) size};
            at += (int) size;
        }
        return null;
    }

    /** How many bytes a name or a size has. Its first byte says so. */
    private static int length(byte first, int most) throws Unusual {
        int length = Integer.numberOfLeadingZeros(first & 0xff) - 23;
        if (length > most) throw new Unusual("not a WebM part");
        return length;
    }

    /** A number of some bytes. Of the first byte only the bits in "mask" count. */
    private static long read(byte[] from, int at, int length, int mask) {
        long number = from[at] & mask;
        for (int i = 1; i < length; i++) number = number << 8 | from[at + i] & 0xff;
        return number;
    }

    /** The whole number that is the content of a part. */
    private static long number(byte[] parts, int[] where) {
        long number = 0;
        for (int i = where[0]; i < where[1]; i++) number = number << 8 | parts[i] & 0xff;
        return number;
    }

    /** Reads the name and the size of the part that begins at "at", and goes behind them. */
    private void part() throws IOException {
        int start = need(at, (int) Math.min(12, end - at)), nameLength = length(window[start], 4);
        name = (int) read(window, start, nameLength, 0xff);
        int sizeLength = length(window[start + nameLength], 8), mask = 0xff >> sizeLength;
        size = read(window, start + nameLength, sizeLength, mask);
        at += nameLength + sizeLength;
        // Parts that only hold other parts may have an open end. Their size is not needed.
        if (name != SEGMENT && name != CLUSTER && size > end - at) throw new Unusual("a part is cut off");
    }

    /** Makes sure that some bytes of the file are in the window. Returns where in the window they begin. */
    private int need(long place, int count) throws IOException {
        if (place < windowAt || place + count > windowAt + windowSize) {
            ByteBuffer to = ByteBuffer.wrap(window);
            while (to.hasRemaining() && from.read(to, place + to.position()) > 0) ;
            windowAt = place;
            windowSize = to.position();
            if (windowSize < count) throw new EOFException("the file ends too early");
        }
        return (int) (place - windowAt);
    }

    /** A copy of some bytes of the file. Only for small parts. */
    private byte[] bytes(long place, long count) throws IOException {
        if (count > WINDOW) throw new Unusual("a part is too big");
        int start = need(place, (int) count);
        return Arrays.copyOfRange(window, start, start + (int) count);
    }

    /** Goes to the next picture or the next bit of sound. Returns false at the end of the file. */
    boolean next() throws IOException {
        while (at < end) {
            part();
            // What is inside these two follows as if it stood alone.
            if (name == CLUSTER || name == SEGMENT) continue;
            if (name == PIECE || name == GROUP) {
                found();
                return true;
            }
            if (name == CLUSTER_TIME) clusterTime = number(window, new int[]{need(at, (int) size), need(at, (int) size) + (int) size});
            at += size;
        }
        return false;
    }

    /** Looks at the piece that begins at "at", and goes behind it. */
    private void found() throws IOException {
        group = name == GROUP;
        piece = at;
        pieceSize = size;
        if (group) {
            // Beside its block a group says, for example, how much silence to leave out at the end.
            for (part(); name != GROUP_PIECE; part()) {
                at += size;
                if (at >= piece + pieceSize) throw new Unusual("a group without a block");
            }
        }
        block = at;
        blockSize = size;
        int start = need(block, 4), flags = window[start + 3];
        if (blockSize < 4 || (window[start] & 0xff) != (0x80 | track[numberAt]) || (flags & 6) != 0) throw new Unusual("an unusual block");
        time = clusterTime + (short) (window[start + 1] << 8 | window[start + 2] & 0xff);
        key = !group && (flags & 0x80) != 0;
        at = piece + pieceSize;
    }

    /** When the piece is shown or heard, in milliseconds. */
    long time() {
        return time;
    }

    /** True when a player can start with this picture. */
    boolean isKey() {
        return key;
    }

    /** Puts the picture or the sound of this piece into "to", from its start on. Returns how many bytes it has. */
    int read(ByteBuffer to) throws IOException {
        int count = (int) blockSize - 4;
        if (count > to.capacity()) throw new IOException("a piece is too big");
        to.clear();
        to.put(window, need(block + 4, count), count);
        to.flip();
        return count;
    }

    /** Writes the piece into a new film, with another number of its track and another time. */
    void copyTo(NewFile film, int number, long relative) throws IOException {
        if (relative != (short) relative) throw new Unusual("a piece at a strange time");
        film.write(WebmJoiner.head(group ? GROUP : PIECE, pieceSize));
        copy(film, piece, block - piece);
        film.write(new byte[]{(byte) (0x80 | number), (byte) (relative >> 8), (byte) relative});
        copy(film, block + 3, piece + pieceSize - block - 3);
    }

    /** Copies some bytes, big pieces without the way through the window. */
    private void copy(NewFile film, long place, long count) throws IOException {
        if (count > WINDOW / 4) film.copy(from, place, count);
        else film.write(window, need(place, (int) count), (int) count);
    }

    /** Closes the file. */
    @Override public void close() throws IOException {
        file.close();
    }
}
