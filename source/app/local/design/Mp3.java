package app.local.design;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/** Turns a loaded sound file into an MP3, on the phone itself. {@link Opus} or Android reads the sound, {@link Mp3Writer} writes it. */
public final class Mp3 {
    /** Told again and again during the work how much is done, from 0 to 1. It may throw to stop the work. */
    public interface Progress {
        void at(float part) throws IOException;
    }

    /** How long to wait for the next piece of sound before looking again. */
    private static final long LOOK_AGAIN_US = 10000;
    /** A decoder that gives nothing for this long has broken down. */
    private static final long BROKEN_AFTER_MS = 20000;

    private Mp3() {
    }

    /** Reads the sound of a file and writes it to "to" as an MP3 with this many kilobits per second. "forAndroid" is the same file, in the way Android reads it. */
    public static void make(File from, MediaDataSource forAndroid, OutputStream to, int kilobits, Progress progress) throws IOException {
        try (WebmFile sound = open(from); Opus quick = sound == null ? null : Opus.openFor(sound)) {
            if (quick != null) {
                changeQuickly(sound, quick, to, kilobits, progress);
                return;
            }
        }
        make(forAndroid, to, kilobits, progress);
    }

    /** Opens YouTube's usual kind of sound file. Returns null for all others. */
    private static WebmFile open(File file) throws IOException {
        try {
            return new WebmFile(file);
        } catch (Unusual | RuntimeException e) {
            return null;
        }
    }

    /** Does the work with Android's own reader and decoder. They know every kind of sound, but are slower. */
    private static void make(MediaDataSource from, OutputStream to, int kilobits, Progress progress) throws IOException {
        MediaExtractor file = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            file.setDataSource(from);
            if (file.getTrackCount() == 0) throw new IOException("There is no sound in the file");
            file.selectTrack(0);
            MediaFormat kind = file.getTrackFormat(0);
            long length = kind.containsKey(MediaFormat.KEY_DURATION) ? kind.getLong(MediaFormat.KEY_DURATION) : 0;
            decoder = MediaCodec.createDecoderByType(kind.getString(MediaFormat.KEY_MIME));
            decoder.configure(kind, null, null, 0);
            decoder.start();
            change(file, decoder, to, kilobits, length, progress);
        } finally {
            if (decoder != null) decoder.release();
            file.release();
        }
    }

    /** Takes the sound piece by piece from YouTube's own decoder and gives it to the MP3 writer, until the end. */
    private static void changeQuickly(WebmFile file, Opus decoder, OutputStream to, int kilobits, Progress progress) throws IOException {
        long length = Math.round(file.duration * 1000);
        try (Mp3Writer writer = new Mp3Writer(to, Opus.RATE, 2, kilobits)) {
            do {
                decoder.change(file, writer);
                progress.at(part(file.time() / 1e3f + writer.seconds(), length));
            } while (file.next());
            finish(writer, length, progress);
        }
    }

    /** Waits until everything that was read is also written. */
    private static void finish(Mp3Writer writer, long length, Progress progress) throws IOException {
        writer.finish();
        while (writer.next()) progress.at(part(length / 1e6f + writer.seconds(), length));
    }

    /** Feeds the decoder from the file and gives the sound that comes out to the MP3 writer, until the end. */
    private static void change(MediaExtractor file, MediaCodec decoder, OutputStream to, int kilobits, long length, Progress progress) throws IOException {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        Mp3Writer writer = null;
        int channels = 2;
        short[] sound = new short[0];
        boolean allGiven = false;
        long lastSound = SystemClock.elapsedRealtime();
        try {
            while ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0) {
                if (!allGiven) allGiven = feed(file, decoder);
                int number = decoder.dequeueOutputBuffer(info, LOOK_AGAIN_US);
                if (number < 0) {
                    info.flags = 0;
                    if (SystemClock.elapsedRealtime() - lastSound > BROKEN_AFTER_MS) throw new IOException("The phone's sound decoder gives nothing");
                    continue;
                }
                lastSound = SystemClock.elapsedRealtime();
                if (info.size > 0) {
                    if (writer == null) {
                        // Only the decoder knows for sure how many channels and samples there are.
                        MediaFormat heard = decoder.getOutputFormat();
                        if (heard.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) != AudioFormat.ENCODING_PCM_16BIT) throw new IOException("Unknown kind of sound");
                        channels = heard.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        writer = new Mp3Writer(to, heard.getInteger(MediaFormat.KEY_SAMPLE_RATE), Math.min(channels, 2), kilobits);
                    }
                    ShortBuffer samples = decoder.getOutputBuffer(number).order(ByteOrder.nativeOrder()).asShortBuffer();
                    int count = samples.remaining();
                    if (sound.length < count) sound = new short[count];
                    samples.get(sound, 0, count);
                    writer.write(sound, channels > 2 ? firstTwo(sound, count, channels) : count);
                    progress.at(part(info.presentationTimeUs / 1e6f + writer.seconds(), length));
                }
                decoder.releaseOutputBuffer(number, false);
            }
            if (writer == null) throw new IOException("The file holds no sound");
            finish(writer, length, progress);
        } finally {
            if (writer != null) writer.close();
        }
    }

    /** How much is done: every second of the sound has to be read and has to be written. */
    private static float part(float seconds, long length) {
        return length > 0 ? Math.min(1, seconds / 2 / (length / 1e6f)) : 0;
    }

    /** Gives the decoder as much as it takes at the moment. True when the whole file has been given. */
    private static boolean feed(MediaExtractor file, MediaCodec decoder) {
        int number;
        while ((number = decoder.dequeueInputBuffer(0)) >= 0) {
            int size = file.readSampleData(decoder.getInputBuffer(number), 0);
            if (size < 0) {
                decoder.queueInputBuffer(number, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                return true;
            }
            decoder.queueInputBuffer(number, 0, size, file.getSampleTime(), 0);
            file.advance();
        }
        return false;
    }

    /** Keeps only the left and right front channel of cinema sound, at the start of the same array. Returns how many samples are left. */
    private static int firstTwo(short[] sound, int count, int channels) {
        int kept = 0;
        for (int i = 0; i + 1 < count; i += channels) {
            sound[kept++] = sound[i];
            sound[kept++] = sound[i + 1];
        }
        return kept;
    }
}
