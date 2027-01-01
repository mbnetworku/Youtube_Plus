package app.local.design;

import java.io.Closeable;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.morphe.extension.shared.patches.FileTags;

/**
 * Makes one ordinary film out of YouTube's two MP4 files. One holds the picture, the other one the sound, both cut
 * into pieces of some seconds. Picture and sound stay exactly as they are, only the table of contents is new.
 * Android can do this too, but it asks another process for every single picture, which takes many times longer.
 */
public final class Mp4Joiner {
    /** An MP4 counts its dates from 1904 on, a phone from 1970 on. These are the seconds between the two. */
    private static final long SINCE_1904 = 2082844800L;
    /** From this size on, places in the film need bigger numbers. Some room is left for the table of contents. */
    private static final long BIG = 0xf0000000L;
    private static final long BIGGEST_NUMBER = 0xffffffffL;
    /** In the film, picture and sound take turns this many times in a second. */
    private static final int TURNS = 2;

    private Mp4Joiner() {
    }

    /** Makes the film, with its title, its channel and its picture in it. Throws {@link Unusual} when Android has to do it. */
    public static void join(File picture, File sound, FileDescriptor to, String title, String artist, byte[] cover, NewFile.Listener listener) throws IOException {
        try (Track film = new Track(picture); Track music = new Track(sound)) {
            List<Chunk> chunks = inTurn(film, music);
            long bytes = 0;
            for (Chunk chunk : chunks) bytes += chunk.bytes;
            boolean big = bytes > BIG;
            byte[] kind = kind(film), head = big ? ByteBuffer.allocate(16).putInt(1).putInt(code("mdat")).putLong(bytes + 16).array() : ByteBuffer.allocate(8).putInt((int) (bytes + 8)).putInt(code("mdat")).array();
            // The table stands in front of the film and says where its pieces are. So first its size has to be known.
            long place = kind.length + FileTags.withTags(table(film, music, big), title, artist, cover).length + head.length;
            for (Chunk chunk : chunks) {
                chunk.newPlace = place;
                place += chunk.bytes;
            }
            byte[] table = FileTags.withTags(table(film, music, big), title, artist, cover);
            NewFile file = new NewFile(to, listener);
            file.write(kind);
            file.write(table);
            file.write(head);
            for (Chunk chunk : chunks) file.copy(chunk.from, chunk.place, chunk.bytes);
            file.flush();
            if (file.place() != place) throw new Unusual("the film has a wrong size");
        }
    }

    /** Puts the pieces of picture and sound in the order in which a player needs them. */
    private static List<Chunk> inTurn(Track film, Track music) {
        List<Chunk> all = new ArrayList<>(film.chunks.size() + music.chunks.size());
        int next = 0;
        for (Chunk chunk : film.chunks) {
            while (next < music.chunks.size() && music.chunks.get(next).second < chunk.second) all.add(music.chunks.get(next++));
            all.add(chunk);
        }
        all.addAll(music.chunks.subList(next, music.chunks.size()));
        return all;
    }

    /** The first part of the film. It says which players can show it. */
    private static byte[] kind(Track film) throws IOException {
        String codec = film.codec();
        boolean known = codec.equals("avc1") || codec.equals("av01");
        return FileTags.box("ftyp", FileTags.bytes("isom\0\0\2\0isomiso2mp41"), known ? FileTags.bytes(codec) : new byte[0]);
    }

    /** The table of contents of the film, without a title. */
    private static byte[] table(Track film, Track music, boolean big) throws IOException {
        long now = System.currentTimeMillis() / 1000 + SINCE_1904, unit = film.movieUnit;
        byte[] movie = dated(film.movie, now);
        put(movie, 24, 32, Math.max(film.length(unit), music.length(unit)));
        // The number for a track that somebody adds later.
        ByteBuffer.wrap(movie).putInt(movie.length - 4, 3);
        return FileTags.box("moov", movie, film.table(1, unit, now, big), music.table(2, unit, now, big));
    }

    /** A copy of a part that begins with the day it was made, with a new day. So the phone's gallery shows the film as a new one. */
    private static byte[] dated(Part part, long now) throws Unusual {
        byte[] copy = part.bytes();
        put(copy, 12, 12, now);
        put(copy, 16, 20, now);
        return copy;
    }

    /** Writes a number into a part. Parts of the newer kind have more room for it, at the second place. */
    private static void put(byte[] part, int place, int newerPlace, long number) throws Unusual {
        ByteBuffer to = ByteBuffer.wrap(part);
        if (part[8] == 1) to.putLong(newerPlace, number);
        else if (number <= BIGGEST_NUMBER) to.putInt(place, (int) number);
        else throw new Unusual("a very long film");
    }

    /** The four letters of a name as a number. */
    private static int code(String name) {
        return name.charAt(0) << 24 | name.charAt(1) << 16 | name.charAt(2) << 8 | name.charAt(3);
    }

    /** One part of an MP4 file that is in memory. Most parts hold other parts. */
    private static final class Part {
        private final byte[] all;
        final int start, end;

        /** The part between two places. */
        Part(byte[] all, int start, int end) {
            this.all = all;
            this.start = start;
            this.end = end;
        }

        /** The first part with this name that begins inside this one, from a place on, or null. */
        Part find(String name, int from) throws Unusual {
            ByteBuffer parts = ByteBuffer.wrap(all);
            for (int at = from, size; at + 8 <= end; at += size) {
                size = parts.getInt(at);
                if (size < 8 || size > end - at) throw new Unusual("a part is cut off");
                if (parts.getInt(at + 4) == code(name)) return new Part(all, at, at + size);
            }
            return null;
        }

        /** The part with this name, or null. There must not be two of them. */
        Part find(String name) throws Unusual {
            Part found = find(name, start + 8);
            if (found != null && find(name, found.end) != null) throw new Unusual("more than one " + name);
            return found;
        }

        /** The part with this name. It has to be there, and only once. */
        Part get(String name) throws Unusual {
            Part found = find(name);
            if (found == null) throw new Unusual("no " + name);
            return found;
        }

        /** A copy of the whole part. */
        byte[] bytes() {
            return Arrays.copyOfRange(all, start, end);
        }

        /** What is in the part, to read it number by number. */
        ByteBuffer content() {
            return ByteBuffer.wrap(all, start + 8, end - start - 8);
        }
    }

    /** Some pictures or some sound that lie side by side in YouTube's file, and will also do so in the film. */
    private static final class Chunk {
        final FileChannel from;
        final long place;
        final double second;
        long bytes, newPlace;
        int count;

        /** A piece that begins at this place and is shown or heard from this second on. */
        Chunk(FileChannel from, long place, double second) {
            this.from = from;
            this.place = place;
            this.second = second;
        }
    }

    /** A list of numbers that grows. */
    private static final class Numbers {
        int[] all = new int[256];
        int count;

        /** Adds one number. */
        void add(int number) {
            if (count == all.length) all = Arrays.copyOf(all, count * 2);
            all[count++] = number;
        }

        /** The list as a part of the table of contents. "before" stands in front of it. */
        byte[] part(String name, int... before) throws IOException {
            ByteBuffer bytes = ByteBuffer.allocate((before.length + count) * 4);
            for (int number : before) bytes.putInt(number);
            for (int i = 0; i < count; i++) bytes.putInt(all[i]);
            return FileTags.box(name, bytes.array());
        }
    }

    /** A list in which the same number often comes again. It only keeps how often. */
    private static final class Runs {
        final Numbers pairs = new Numbers();
        /** True when a number is not zero, and when one is less than zero. */
        boolean used, negative;

        /** Adds one number. */
        void add(int number) {
            used |= number != 0;
            negative |= number < 0;
            if (pairs.count > 0 && pairs.all[pairs.count - 1] == number) {
                pairs.all[pairs.count - 2]++;
                return;
            }
            pairs.add(1);
            pairs.add(number);
        }

        /** Makes the last number bigger or smaller. */
        void changeLast(long by) throws Unusual {
            if (pairs.count == 0) throw new Unusual("it does not begin at the start");
            long number = pairs.all[pairs.count - 1] + by;
            if (number < 0 || number > Integer.MAX_VALUE) throw new Unusual("a strange time");
            if (--pairs.all[pairs.count - 2] == 0) pairs.count -= 2;
            add((int) number);
        }
    }

    /** The picture or the sound: one of YouTube's files. */
    private static final class Track implements Closeable {
        private final FileInputStream file;
        private final FileChannel from;
        final List<Chunk> chunks = new ArrayList<>();
        /** What the file says about the film and about this track. */
        private Part movie, track, usual;
        /** How many parts a second has, in the times of the film and in those of this track. */
        long movieUnit, unit;
        /** How long it lasts. */
        private long length;
        private final Numbers sizes = new Numbers(), keys = new Numbers();
        private final Runs durations = new Runs(), shifts = new Runs();

        /** Reads all lists of the file, but not the pictures or the sound. */
        Track(File name) throws IOException {
            file = new FileInputStream(name);
            from = file.getChannel();
            try {
                long end = from.size(), size;
                for (long at = 0; at < end; at += size) {
                    ByteBuffer head = ByteBuffer.wrap(read(at, (int) Math.min(16, end - at)));
                    size = head.getInt() & BIGGEST_NUMBER;
                    int kind = head.getInt();
                    if (size == 1) size = head.getLong();
                    if (size < 8 || size > end - at) throw new Unusual("a part is cut off");
                    if (kind == code("moov")) readTable(new Part(read(at, size), 0, (int) size));
                    if (kind == code("moof")) readPiece(at, new Part(read(at, size), 0, (int) size));
                }
                if (sizes.count == 0) throw new Unusual("nothing to play");
                for (Chunk chunk : chunks) if (chunk.place < 0 || chunk.place + chunk.bytes > end) throw new Unusual("a piece is missing");
            } catch (IOException | RuntimeException e) {
                file.close();
                throw e;
            }
        }

        /** Reads some bytes of the file. */
        private byte[] read(long place, long count) throws IOException {
            if (count > FileTags.BIGGEST_TABLE) throw new Unusual("a part is too big");
            ByteBuffer bytes = ByteBuffer.allocate((int) count);
            while (bytes.hasRemaining() && from.read(bytes, place + bytes.position()) > 0) ;
            if (bytes.hasRemaining()) throw new Unusual("the file ends too early");
            return bytes.array();
        }

        /** Reads what the file says about everything in it. */
        private void readTable(Part table) throws IOException {
            movie = table.get("mvhd");
            track = table.get("trak");
            usual = table.get("mvex").get("trex");
            Part media = track.get("mdia").get("mdhd");
            movieUnit = ByteBuffer.wrap(movie.bytes()).getInt(movie.bytes()[8] == 1 ? 28 : 20);
            unit = ByteBuffer.wrap(media.bytes()).getInt(media.bytes()[8] == 1 ? 28 : 20);
            if (movieUnit <= 0 || unit <= 0) throw new Unusual("no time");
            ByteBuffer before = list("stsz").content();
            if (before.getInt(before.position() + 8) != 0) throw new Unusual("already an ordinary film");
        }

        /** One of the lists about the pictures or the sound. */
        private Part list(String name) throws IOException {
            return track.get("mdia").get("minf").get("stbl").get(name);
        }

        /** The kind of the picture or the sound in four letters, for example "avc1". */
        String codec() throws IOException {
            return new String(list("stsd").bytes(), 20, 4, StandardCharsets.ISO_8859_1);
        }

        /** Reads the list of one piece of some seconds, which begins at this place of the file. */
        private void readPiece(long at, Part piece) throws IOException {
            if (track == null) throw new Unusual("no table");
            Part part = piece.get("traf");
            ByteBuffer head = part.get("tfhd").content(), time = part.get("tfdt").content(), normal = usual.content();
            int given = head.getInt(), first = normal.position();
            head.getInt();
            long base = (given & 1) != 0 ? head.getLong() : at;
            if (((given & 2) != 0 ? head.getInt() : normal.getInt(first + 8)) != 1) throw new Unusual("more than one kind of picture");
            int usualDuration = (given & 8) != 0 ? head.getInt() : normal.getInt(first + 12);
            int usualSize = (given & 0x10) != 0 ? head.getInt() : normal.getInt(first + 16);
            int usualKind = (given & 0x20) != 0 ? head.getInt() : normal.getInt(first + 20);
            long start = time.get() == 1 ? time.getLong(time.position() + 3) : time.getInt(time.position() + 3) & BIGGEST_NUMBER;
            if (start != length) {
                // The last picture before a gap is simply shown a little longer.
                durations.changeLast(start - length);
                length = start;
            }
            long place = base;
            for (Part run = part.find("trun", part.start + 8); run != null; run = part.find("trun", run.end)) {
                ByteBuffer lines = run.content();
                int has = lines.getInt(), count = lines.getInt();
                if ((has & 1) != 0) place = base + lines.getInt();
                int firstKind = (has & 4) != 0 ? lines.getInt() : usualKind;
                for (int i = 0; i < count; i++) {
                    int duration = (has & 0x100) != 0 ? lines.getInt() : usualDuration;
                    int size = (has & 0x200) != 0 ? lines.getInt() : usualSize;
                    int kind = (has & 0x400) != 0 ? lines.getInt() : i == 0 ? firstKind : usualKind;
                    add(place, size, duration, (has & 0x800) != 0 ? lines.getInt() : 0, (kind & 0x10000) == 0);
                    place += size;
                }
            }
        }

        /** Takes over one picture or one bit of sound: where it lies, how big it is, how long it lasts, how much later it is shown, and if a player can start with it. */
        private void add(long place, int size, int duration, int shift, boolean key) throws Unusual {
            if (size < 0 || duration < 0) throw new Unusual("a strange size");
            double second = length / (double) unit;
            Chunk chunk = chunks.isEmpty() ? null : chunks.get(chunks.size() - 1);
            if (chunk == null || place != chunk.place + chunk.bytes || second - chunk.second >= 1.0 / TURNS) chunks.add(chunk = new Chunk(from, place, second));
            chunk.bytes += size;
            chunk.count++;
            sizes.add(size);
            durations.add(duration);
            shifts.add(shift);
            if (key) keys.add(sizes.count);
            length += duration;
        }

        /** How long it lasts, in other parts of a second. A part that has begun counts as a whole one. */
        long length(long newUnit) {
            return (long) Math.ceil(length * (double) newUnit / unit);
        }

        /** The table of contents of this track in the new film, in which it has this number. */
        byte[] table(int number, long newUnit, long now, boolean big) throws IOException {
            byte[] head = dated(track.get("tkhd"), now);
            ByteBuffer.wrap(head).putInt(head[8] == 1 ? 28 : 20, number);
            put(head, 28, 36, length(newUnit));
            Part media = track.get("mdia"), info = media.get("minf"), kind = info.find("vmhd");
            byte[] mediaHead = dated(media.get("mdhd"), now);
            put(mediaHead, 24, 32, length);
            byte[] lists = FileTags.box("stbl", list("stsd").bytes(), durations.pairs.part("stts", 0, durations.pairs.count / 2),
                    shifts.used ? shifts.pairs.part("ctts", shifts.negative ? 1 << 24 : 0, shifts.pairs.count / 2) : new byte[0],
                    keys.count < sizes.count ? keys.part("stss", 0, keys.count) : new byte[0], counts(), sizes.part("stsz", 0, 0, sizes.count), places(big));
            return FileTags.box("trak", head, start(newUnit), FileTags.box("mdia", mediaHead, media.get("hdlr").bytes(),
                    FileTags.box("minf", (kind != null ? kind : info.get("smhd")).bytes(), info.get("dinf").bytes(), lists)));
        }

        /** Says at which moment of the track the film begins, if the file says so: some pictures need a little time before they can be shown. */
        private byte[] start(long newUnit) throws IOException {
            Part edits = track.find("edts");
            if (edits == null) return new byte[0];
            byte[] list = edits.get("elst").bytes();
            ByteBuffer lines = ByteBuffer.wrap(list);
            if (lines.getInt(12) != 1 || (list[8] == 1 ? lines.getLong(24) : lines.getInt(20)) < 0) throw new Unusual("the film is cut");
            put(list, 16, 16, length(newUnit));
            return FileTags.box("edts", list);
        }

        /** The list that says how many pictures or bits of sound each piece has. Only changes are written down. */
        private byte[] counts() throws IOException {
            Numbers lines = new Numbers();
            for (int i = 0; i < chunks.size(); i++) {
                int count = chunks.get(i).count;
                if (i > 0 && chunks.get(i - 1).count == count) continue;
                lines.add(i + 1);
                lines.add(count);
                lines.add(1);
            }
            return lines.part("stsc", 0, lines.count / 3);
        }

        /** The list that says where the pieces are in the film. */
        private byte[] places(boolean big) throws IOException {
            ByteBuffer places = ByteBuffer.allocate(8 + chunks.size() * (big ? 8 : 4)).putInt(0).putInt(chunks.size());
            for (Chunk chunk : chunks) {
                if (big) places.putLong(chunk.newPlace);
                else places.putInt((int) chunk.newPlace);
            }
            return FileTags.box(big ? "co64" : "stco", places.array());
        }

        /** Closes YouTube's file. */
        @Override public void close() throws IOException {
            file.close();
        }
    }
}
