package app.local.design;

import android.util.Log;

import java.io.Closeable;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * YouTube's own decoder for its usual kind of sound (Opus). Android's decoder lives in another process and needs
 * some milliseconds for each of the fifty pieces in a second, this one only a few microseconds. So an MP3 is
 * ready much sooner. It is only used for normal stereo sound; everything else still goes through Android.
 */
final class Opus implements Closeable {
    /** Opus always gives this many samples in a second. */
    static final int RATE = 48000;
    private static final int CHANNELS = 2;
    /** The longest piece that is sure to fit, in samples: 60 milliseconds. YouTube's pieces have 20. */
    private static final int LONGEST = 2880;
    /** Room for one piece as it is in the file. */
    private static final int PACKET = 1 << 16;

    private static final String PLACE = "androidx.media3.decoder.";

    private final Object decoder, output;
    private final Method decode, reset, close;
    private final Field sound;
    private final long number;
    /** Samples at the start that are only there to get the decoder going. */
    private final int before;
    private final ByteBuffer packet = ByteBuffer.allocateDirect(PACKET);
    private final short[] samples = new short[LONGEST * CHANNELS];
    private int skip;

    /** Gets the decoder ready for a file, and tries it with the first piece, where the file then stands. Returns null when this sound needs Android's decoder. */
    static Opus openFor(WebmFile file) {
        if (!"A_OPUS".equals(file.codec) || file.head == null) return null;
        Opus opus = null;
        try {
            opus = new Opus(file.head);
            if (!file.next()) throw new IOException("empty");
            opus.decode(file.read(opus.packet));
            opus.reset.invoke(opus.decoder, opus.number);
            opus.skip = opus.before;
            return opus;
        } catch (Exception | LinkageError e) {
            Log.w(Setup.TAG, "YouTube's sound decoder cannot be used here", e);
            if (opus != null) opus.close();
            return null;
        }
    }

    /** Finds the decoder in the app and opens it. "head" is the start of the sound, which says how it is packed. */
    private Opus(byte[] head) throws ReflectiveOperationException, IOException {
        if (head.length < 19 || !new String(head, 0, 8, StandardCharsets.ISO_8859_1).equals("OpusHead") || head[9] != CHANNELS || head[18] != 0) throw new IOException("unusual sound");
        if (!(Boolean) Class.forName(PLACE + "opus.OpusLibrary").getMethod("a").invoke(null)) throw new IOException("no library");
        Class<?> type = Class.forName(PLACE + "opus.OpusDecoder"), outputType = Class.forName(PLACE + "SimpleDecoderOutputBuffer");
        decode = find(type, "opusDecode");
        reset = find(type, "opusReset");
        close = find(type, "opusClose");
        // The usual way to make one would also start a thread that nobody needs here.
        Class<?> maker = Class.forName("sun.misc.Unsafe");
        Field only = maker.getDeclaredField("theUnsafe");
        only.setAccessible(true);
        decoder = maker.getMethod("allocateInstance", Class.class).invoke(only.get(null), type);
        output = outputType.getConstructors()[0].newInstance(new Object[]{null});
        sound = outputType.getField("data");
        before = head[10] & 0xff | (head[11] & 0xff) << 8;
        int louder = (short) (head[16] & 0xff | head[17] << 8);
        // One stream that holds the left and the right side.
        number = (Long) find(type, "opusInit").invoke(decoder, RATE, CHANNELS, 1, 1, louder, new byte[]{0, 1, 0, 0, 0, 0, 0, 0});
        if (number == 0) throw new IOException("the decoder did not open");
    }

    /** Finds one of the decoder's own functions by its name. */
    private static Method find(Class<?> type, String name) throws NoSuchMethodException {
        for (Method method : type.getDeclaredMethods()) {
            if (!method.getName().equals(name)) continue;
            method.setAccessible(true);
            return method;
        }
        throw new NoSuchMethodException(name);
    }

    /** Takes the piece at which the file stands and gives its sound to the MP3 writer. */
    void change(WebmFile file, Mp3Writer writer) throws IOException {
        int size = file.read(packet);
        if (size == 0) return;
        int count;
        try {
            count = decode(size);
        } catch (ReflectiveOperationException e) {
            throw new IOException("the sound could not be read", e);
        }
        int drop = Math.min(skip, count);
        skip -= drop;
        if (drop > 0) System.arraycopy(samples, drop * CHANNELS, samples, 0, (count - drop) * CHANNELS);
        if (count > drop) writer.write(samples, (count - drop) * CHANNELS);
    }

    /** Turns the piece that was read into sound, left and right in turn. Returns how many samples each side has. */
    private int decode(int size) throws ReflectiveOperationException, IOException {
        int count = length(size);
        if (count > LONGEST) throw new IOException("a long piece");
        int bytes = (Integer) decode.invoke(decoder, number, 0L, packet, size, output);
        ByteBuffer made = ((ByteBuffer) sound.get(output)).duplicate().order(ByteOrder.LITTLE_ENDIAN);
        made.position(0);
        made.limit(made.capacity());
        int wide = count * CHANNELS;
        if (bytes == wide * 2) {
            made.asShortBuffer().get(samples, 0, wide);
        } else if (bytes == wide * 4) {
            // YouTube's player can have asked the same library for finer numbers.
            for (int i = 0; i < wide; i++) samples[i] = (short) Math.max(-32768, Math.min(32767, Math.round(made.getFloat(i * 4) * 32767)));
        } else {
            throw new IOException("unexpected sound: " + bytes + " bytes for " + count + " samples");
        }
        return count;
    }

    /** How many samples the piece holds. Its first bytes say so. */
    private int length(int size) {
        int first = packet.get(0) & 0xff, kind = first >> 3, parts = first & 3;
        int frame;
        if (kind < 12) frame = (kind & 3) == 0 ? 480 : 960 * (kind & 3);
        else if (kind < 16) frame = (kind & 1) == 0 ? 480 : 960;
        else frame = 120 << (kind & 3);
        return frame * (parts == 0 ? 1 : parts < 3 ? 2 : size > 1 ? packet.get(1) & 0x3f : 0);
    }

    /** Gives the memory of the decoder back. */
    @Override public void close() {
        try {
            close.invoke(decoder, number);
        } catch (ReflectiveOperationException e) {
            Log.w(Setup.TAG, "the sound decoder did not close", e);
        }
    }
}
