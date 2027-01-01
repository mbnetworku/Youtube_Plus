package app.morphe.extension.shared.patches;

import android.os.SystemClock;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import app.morphe.extension.shared.requests.Requester;

/**
 * Loads files in pieces, over a few connections at once. That is faster than one long connection, and
 * when the internet goes away for a moment only the rest of a piece is asked for again, not the whole file.
 */
final class PieceLoader {
    /** Hears what happens. All calls come from the loading threads. */
    interface Listener {
        /** So many more bytes are on the phone. Throws when the user has stopped the download. */
        void loaded(int bytes) throws SaveJob.Stopped;

        /** The internet went away (false) or gives something again (true). */
        void internet(boolean there);
    }

    private static final int CONNECTIONS = 3;
    private static final int PIECE = 4 << 20;
    private static final int TIMEOUT_MS = 15000;
    private static final int TRY_AGAIN_MS = 2000;
    /** Gives up when nothing at all has arrived for this long. */
    private static final int GIVE_UP_MS = 120000;

    /** A part of a file that is still to be loaded. */
    private static final class Piece {
        final String address;
        final RandomAccessFile file;
        final long end;
        long at;

        /** Keeps the web address, the file it goes to, and the first byte and the byte after the last. */
        Piece(String address, RandomAccessFile file, long at, long end) {
            this.address = address;
            this.file = file;
            this.at = at;
            this.end = end;
        }
    }

    private final Queue<Piece> waiting = new ConcurrentLinkedQueue<>();
    private final List<RandomAccessFile> files = new ArrayList<>();
    private final String userAgent;
    private final Listener listener;
    private volatile long lastByte = SystemClock.elapsedRealtime();
    private volatile boolean broken;

    /** Gets ready to load files that are asked for under this name. */
    PieceLoader(String userAgent, Listener listener) {
        this.userAgent = userAgent;
        this.listener = listener;
    }

    /** Adds one file: its web address, its size, and where it goes. */
    void add(String address, long size, File to) throws IOException {
        RandomAccessFile file = new RandomAccessFile(to, "rw");
        files.add(file);
        file.setLength(size);
        for (long at = 0; at < size; at += PIECE) waiting.add(new Piece(address, file, at, Math.min(size, at + PIECE)));
    }

    /** Loads all files and returns when they are complete. */
    void run() throws IOException, InterruptedException {
        ExecutorService threads = Executors.newFixedThreadPool(CONNECTIONS);
        try {
            List<Future<?>> parts = new ArrayList<>();
            for (int i = 0; i < CONNECTIONS; i++) {
                parts.add(threads.submit(() -> {
                    loadPieces();
                    return null;
                }));
            }
            for (Future<?> part : parts) part.get();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException) throw (IOException) e.getCause();
            throw new IOException(e.getCause());
        } finally {
            broken = true;
            threads.shutdownNow();
            for (RandomAccessFile file : files) file.close();
        }
    }

    /** The work of one connection: takes the next piece until none is left. */
    private void loadPieces() throws IOException, InterruptedException {
        try {
            for (Piece piece = waiting.poll(); piece != null && !broken; piece = waiting.poll()) {
                while (piece.at < piece.end && !broken) loadRest(piece);
            }
        } catch (IOException | InterruptedException | RuntimeException e) {
            broken = true;
            throw e;
        }
    }

    /** Loads what is missing of a piece. When the connection breaks it waits a moment, and the caller tries again. */
    private void loadRest(Piece piece) throws IOException, InterruptedException {
        HttpURLConnection connection = null;
        try {
            connection = Requester.openConnection(piece.address);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", userAgent);
            connection.setRequestProperty("Range", "bytes=" + piece.at + "-" + (piece.end - 1));
            int answer = connection.getResponseCode();
            if (answer == 403 || answer == 404 || answer == 410) throw new SaveJob.Refused("answer " + answer);
            if (answer != 206) throw new IOException("answer " + answer);
            keep(connection.getInputStream(), piece);
        } catch (SaveJob.Stopped | SaveJob.Refused e) {
            throw e;
        } catch (IOException e) {
            if (SystemClock.elapsedRealtime() - lastByte > GIVE_UP_MS) throw e;
            listener.internet(false);
            listener.loaded(0);
            Thread.sleep(TRY_AGAIN_MS);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** Writes everything that arrives to its place in the file. */
    private void keep(InputStream from, Piece piece) throws IOException {
        byte[] bytes = new byte[1 << 16];
        int count;
        while (piece.at < piece.end && !broken && (count = from.read(bytes)) > 0) {
            count = (int) Math.min(count, piece.end - piece.at);
            ByteBuffer arrived = ByteBuffer.wrap(bytes, 0, count);
            while (arrived.hasRemaining()) piece.file.getChannel().write(arrived, piece.at + arrived.position());
            piece.at += count;
            lastByte = SystemClock.elapsedRealtime();
            listener.internet(true);
            listener.loaded(count);
        }
    }
}
