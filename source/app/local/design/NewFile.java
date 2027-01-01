package app.local.design;

import java.io.EOFException;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/** Writes a new file from front to back in big pieces, which is what a phone's storage does fastest. */
public final class NewFile {
    /** Told after every big piece how many bytes the file has now. It may throw to stop the work. */
    public interface Listener {
        void at(long bytes) throws IOException;
    }

    private static final int ROOM = 1 << 20;

    private final FileChannel to;
    private final Listener listener;
    private final ByteBuffer room = ByteBuffer.allocateDirect(ROOM);
    /** The bytes that are in the file already. Those in the room come behind them. */
    private long written;

    /** Starts an empty file. */
    NewFile(FileDescriptor file, Listener listener) throws IOException {
        this.listener = listener;
        to = new FileOutputStream(file).getChannel();
        empty(file);
    }

    /** Throws away what is in a file, so that it can be written from the start once more. */
    public static void empty(FileDescriptor file) throws IOException {
        new FileOutputStream(file).getChannel().truncate(0).position(0);
    }

    /** The place where the next byte will be. */
    long place() {
        return written + room.position();
    }

    /** Adds these bytes. */
    void write(byte[] bytes) throws IOException {
        write(bytes, 0, bytes.length);
    }

    /** Adds some of these bytes. */
    void write(byte[] bytes, int start, int count) throws IOException {
        for (int now; count > 0; start += now, count -= now) {
            if (!room.hasRemaining()) flush();
            now = Math.min(count, room.remaining());
            room.put(bytes, start, now);
        }
    }

    /** Adds a piece of another file. */
    void copy(FileChannel from, long start, long count) throws IOException {
        for (int now; count > 0; start += now, count -= now) {
            if (!room.hasRemaining()) flush();
            room.limit((int) Math.min(ROOM, room.position() + count));
            now = from.read(room, start);
            room.limit(ROOM);
            if (now <= 0) throw new EOFException("a part ends too early");
        }
    }

    /** Puts right some bytes that were written before. */
    void change(long place, byte[] bytes) throws IOException {
        if (place < written && place + bytes.length > written) flush();
        if (place >= written) {
            for (int i = 0; i < bytes.length; i++) room.put((int) (place - written) + i, bytes[i]);
            return;
        }
        ByteBuffer left = ByteBuffer.wrap(bytes);
        while (left.hasRemaining()) to.write(left, place + left.position());
    }

    /** Hands over what is still in the room. Has to be called at the end. */
    void flush() throws IOException {
        room.flip();
        while (room.hasRemaining()) written += to.write(room, written);
        room.clear();
        listener.at(written);
    }
}
