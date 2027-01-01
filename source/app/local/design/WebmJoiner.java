package app.local.design;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** Makes one film out of YouTube's two WebM files, the picture and the sound. Neither of them is changed. */
public final class WebmJoiner {
    /** The names of the parts of a WebM file that are only written, as numbers. */
    private static final int MAP = 0x114d9b74, MAP_LINE = 0x4dbb, MAP_NAME = 0x53ab, MAP_PLACE = 0x53ac, MAKER = 0x4d80, WRITER = 0x5741;
    private static final int CUES = 0x1c53bb6b, CUE = 0xbb, CUE_TIME = 0xb3, CUE_PLACE = 0xb7, CUE_TRACK = 0xf7, CUE_CLUSTER = 0xf1;
    /** A player loads the film in clusters. After this time a new one begins, at the latest. */
    private static final int LONGEST_MS = 4000;
    private static final int PICTURE = 1, SOUND = 2;

    private WebmJoiner() {
    }

    /** Makes the film. Throws {@link Unusual} when Android has to do it. */
    public static void join(File picture, File sound, FileDescriptor to, NewFile.Listener listener) throws IOException {
        try (WebmFile film = new WebmFile(picture); WebmFile music = new WebmFile(sound)) {
            NewFile file = new NewFile(to, listener);
            file.write(film.front);
            file.write(open(WebmFile.SEGMENT));
            long begin = file.place();
            byte[] maker = "YouTube".getBytes(StandardCharsets.US_ASCII);
            byte[] info = part(WebmFile.INFO, part(WebmFile.TIME_UNIT, number(WebmFile.MILLISECOND, 4)), part(WebmFile.DURATION, number(Double.doubleToLongBits(Math.max(film.duration, music.duration)), 8)), part(MAKER, maker), part(WRITER, maker));
            byte[] tracks = part(WebmFile.TRACKS, part(WebmFile.TRACK, film.track(PICTURE)), part(WebmFile.TRACK, music.track(SOUND)));
            file.write(map(info, 0));
            file.write(info);
            file.write(tracks);
            byte[] cues = writeClusters(film, music, file, begin);
            long cuesAt = file.place() - begin;
            file.write(cues);
            file.change(begin, map(info, cuesAt));
            close(file, begin);
            file.flush();
        }
    }

    /** Writes pictures and sounds in the order of their times. Returns the list of places where a player can start. */
    private static byte[] writeClusters(WebmFile film, WebmFile music, NewFile file, long begin) throws IOException {
        ByteArrayOutputStream cues = new ByteArrayOutputStream();
        long cluster = -1, start = 0;
        boolean shows = film.next(), sounds = music.next();
        while (shows || sounds) {
            boolean show = shows && (!sounds || film.time() < music.time() || film.time() == music.time() && film.isKey());
            WebmFile next = show ? film : music;
            boolean key = show && film.isKey();
            if (cluster < 0 || key || next.time() - start >= LONGEST_MS) {
                if (cluster >= 0) close(file, cluster);
                start = next.time();
                if (key) cues.write(part(CUE, part(CUE_TIME, number(start, 4)), part(CUE_PLACE, part(CUE_TRACK, number(PICTURE, 1)), part(CUE_CLUSTER, number(file.place() - begin, 8)))));
                file.write(open(WebmFile.CLUSTER));
                cluster = file.place();
                file.write(part(WebmFile.CLUSTER_TIME, number(start, 4)));
            }
            next.copyTo(file, show ? PICTURE : SOUND, next.time() - start);
            if (show) shows = film.next();
            else sounds = music.next();
        }
        if (cues.size() == 0) throw new Unusual("no place to start from");
        close(file, cluster);
        return part(CUES, cues.toByteArray());
    }

    /** The map at the start of the film. It tells a player where to find the other parts. */
    private static byte[] map(byte[] info, long cuesAt) throws IOException {
        int length = mapLines(0, 0, 0).length;
        return mapLines(length, length + info.length, cuesAt);
    }

    /** The map with these three places. It always has the same size. */
    private static byte[] mapLines(long infoAt, long tracksAt, long cuesAt) throws IOException {
        return part(MAP, mapLine(WebmFile.INFO, infoAt), mapLine(WebmFile.TRACKS, tracksAt), mapLine(CUES, cuesAt));
    }

    /** One line of the map. */
    private static byte[] mapLine(int name, long place) throws IOException {
        return part(MAP_LINE, part(MAP_NAME, number(name, 4)), part(MAP_PLACE, number(place, 8)));
    }

    /** One part: its name, its size, and what is in it. */
    private static byte[] part(int name, byte[]... inside) throws IOException {
        int size = 0;
        for (byte[] piece : inside) size += piece.length;
        ByteArrayOutputStream all = new ByteArrayOutputStream(size + 12);
        all.write(head(name, size));
        for (byte[] piece : inside) all.write(piece);
        return all.toByteArray();
    }

    /** The name and the size of a part, in as few bytes as possible. */
    static byte[] head(int name, long size) {
        int nameLength = 4 - Integer.numberOfLeadingZeros(name) / 8, sizeLength = 1;
        while (size >= (1L << 7 * sizeLength) - 1) sizeLength++;
        byte[] head = new byte[nameLength + sizeLength];
        for (int i = 0; i < nameLength; i++) head[i] = (byte) (name >> 8 * (nameLength - 1 - i));
        for (int i = 0; i < sizeLength; i++) head[nameLength + i] = (byte) (size >> 8 * (sizeLength - 1 - i));
        head[nameLength] |= (byte) (0x80 >> sizeLength - 1);
        return head;
    }

    /** The start of a part whose size is not known yet: {@link #close} writes it later. */
    private static byte[] open(int name) {
        return ByteBuffer.allocate(12).putInt(name).putLong(1L << 56).array();
    }

    /** Writes the size of a part that ends here. "inside" is where its content begins. */
    private static void close(NewFile file, long inside) throws IOException {
        file.change(inside - 8, number(1L << 56 | file.place() - inside, 8));
    }

    /** A whole number in so many bytes. */
    private static byte[] number(long number, int length) {
        byte[] bytes = new byte[length];
        for (int i = length - 1; i >= 0; i--, number >>= 8) bytes[i] = (byte) number;
        return bytes;
    }
}
