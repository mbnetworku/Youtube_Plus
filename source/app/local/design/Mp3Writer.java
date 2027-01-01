package app.local.design;

import android.os.Process;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Queue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import de.sciss.jump3r.mp3.BitStream;
import de.sciss.jump3r.mp3.GainAnalysis;
import de.sciss.jump3r.mp3.ID3Tag;
import de.sciss.jump3r.mp3.Lame;
import de.sciss.jump3r.mp3.LameGlobalFlags;
import de.sciss.jump3r.mp3.MPEGMode;
import de.sciss.jump3r.mp3.Presets;
import de.sciss.jump3r.mp3.Quantize;
import de.sciss.jump3r.mp3.QuantizePVT;
import de.sciss.jump3r.mp3.Reservoir;
import de.sciss.jump3r.mp3.Takehiro;
import de.sciss.jump3r.mp3.VBRTag;
import de.sciss.jump3r.mp3.Version;
import de.sciss.jump3r.mpg.Common;
import de.sciss.jump3r.mpg.Interface;
import de.sciss.jump3r.mpg.MPGLib;

/**
 * Writes an MP3 file: first the title, artist and cover, then the sound that is given to it piece by piece.
 * The hard part is done by jump3r, the Java version of the LAME encoder (licence: LGPL 2.1 or later). It uses only
 * one processor core, so the sound is cut into stretches, and several encoders work on them at the same time.
 */
public final class Mp3Writer implements Closeable {
    /**
     * LAME's own scale from 0 (slow) to 9 (fast). 7 takes little more than half the time of 5, which LAME uses by
     * itself. Measured with these strengths, its noise was even lower: 26 dB below the music instead of 23.
     */
    private static final int EFFORT = 7;
    /** Room for the bytes that LAME gives back at once. */
    private static final int ROOM = 28800;
    /** The frames in one stretch: about 20 seconds of sound. */
    private static final int STRETCH = 800;
    /**
     * Every encoder also hears the last frames of the stretch before, so that it is in the same state at the join
     * and nothing can be heard there, and the first frames of the next one, because LAME looks ahead.
     */
    private static final int BEFORE = 10, AFTER = 3;
    /** One core stays free for reading the sound and for the screen. */
    private static final int CORES = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
    /** Less important than the screen and a playing video, but still more than background work, which gets only the slow cores. */
    private static final int GENTLE = 5;

    private final OutputStream to;
    private final int samplesPerSecond, channels, kilobits;
    /** The samples in one frame of an MP3. */
    private final int frame;
    private final ExecutorService cores = Executors.newFixedThreadPool(CORES, work -> new Thread(() -> {
        // What is on the screen goes first: a video that plays meanwhile must not get stuck.
        Process.setThreadPriority(GENTLE);
        work.run();
    }, "mp3"));
    /** The stretches that are being worked on, in their order. */
    private final Queue<Future<byte[]>> working = new ArrayDeque<>();
    /** The sound of the next stretch, how much of it is there, and how many frames at its start belong to the one before. */
    private short[] sound;
    private int filled, before;
    private long written;

    /** Gets ready for sound with one or two channels. */
    public Mp3Writer(OutputStream to, int samplesPerSecond, int channels, int kilobits) {
        this.to = to;
        this.samplesPerSecond = samplesPerSecond;
        this.channels = channels;
        // One channel needs only half of the room.
        this.kilobits = channels == 1 ? kilobits / 2 : kilobits;
        frame = samplesPerSecond < 32000 ? 576 : 1152;
        sound = new short[(STRETCH + AFTER) * frame * channels];
    }

    /** Takes the next samples. For two channels they stand in turns: left, right, left, right. */
    public void write(short[] samples, int length) throws IOException {
        for (int at = 0; at < length; ) {
            int count = Math.min(length - at, sound.length - filled);
            System.arraycopy(samples, at, sound, filled, count);
            filled += count;
            at += count;
            if (filled == sound.length) nextStretch();
        }
    }

    /** Gives a full stretch to a core, and begins the next one with the sound around the join. */
    private void nextStretch() throws IOException {
        short[] full = sound;
        work(false);
        int shared = (BEFORE + AFTER) * frame * channels;
        sound = new short[(BEFORE + STRETCH + AFTER) * frame * channels];
        System.arraycopy(full, full.length - shared, sound, 0, shared);
        filled = shared;
        before = BEFORE;
        while (working.size() > CORES) next();
    }

    /** Gives the sound that is there to the next free core. */
    private void work(boolean last) {
        short[] mine = sound;
        int length = filled, skip = before;
        working.add(cores.submit(() -> encode(mine, length, skip, last)));
    }

    /** Call it once, when all sound is given. After it, call {@link #next} until it says false. */
    public void finish() {
        work(true);
    }

    /** Waits for the next stretch and puts it into the file. False when none is left. */
    public boolean next() throws IOException {
        Future<byte[]> first = working.poll();
        if (first == null) return false;
        try {
            to.write(first.get());
        } catch (ExecutionException e) {
            throw new IOException(e.getCause());
        } catch (InterruptedException e) {
            throw new InterruptedIOException();
        }
        written += STRETCH;
        return true;
    }

    /** How many seconds of the sound are in the file already. */
    public float seconds() {
        return written * (float) frame / samplesPerSecond;
    }

    /** Ends all work, also when it is not finished. */
    @Override public void close() {
        cores.shutdownNow();
    }

    /** The work of one core: turns a stretch of sound into frames. The first "skip" frames belong to the stretch before and are left out. */
    private byte[] encode(short[] mine, int length, int skip, boolean last) throws IOException {
        Lame lame = new Lame();
        LameGlobalFlags settings = ready(lame);
        ByteArrayOutputStream all = new ByteArrayOutputStream(1 << 19);
        byte[] made = new byte[ROOM];
        int[] left = new int[frame], right = new int[frame];
        for (int at = 0; at < length && !Thread.currentThread().isInterrupted(); at += frame * channels) {
            int count = Math.min(frame, (length - at) / channels);
            for (int i = 0; i < count; i++) {
                left[i] = mine[at + i * channels] << 16;
                right[i] = mine[at + i * channels + channels - 1] << 16;
            }
            // A frame may put a part of its data into the free room of the frames before it. Across a join that must not happen.
            settings.disable_reservoir = settings.frameNum < skip;
            keep(all, made, lame.lame_encode_buffer_int(settings, left, right, count, made, 0, made.length));
        }
        if (last) keep(all, made, lame.lame_encode_flush(settings, made, 0, made.length));
        lame.lame_close(settings);
        byte[] frames = all.toByteArray();
        int from = after(frames, 0, skip, settings.brate);
        return Arrays.copyOfRange(frames, from, last ? frames.length : after(frames, from, STRETCH, settings.brate));
    }

    /** Keeps what the encoder made. */
    private static void keep(ByteArrayOutputStream all, byte[] made, int bytes) throws IOException {
        if (bytes < 0) throw new IOException("The MP3 encoder stopped with " + bytes);
        all.write(made, 0, bytes);
    }

    /** Finds the place after so many frames. Each frame begins with 11 set bits, and has a byte more when a certain bit is set. */
    private int after(byte[] frames, int place, int count, int brate) throws IOException {
        int size = frame / 8 * 1000 * brate / samplesPerSecond;
        for (int i = 0; i < count; i++) {
            if (place + size > frames.length || frames[place] != -1 || (frames[place + 1] & 0xE0) != 0xE0) throw new IOException("The MP3 encoder lost a frame");
            place += size + (frames[place + 2] >> 1 & 1);
        }
        return place;
    }

    /** Sets up one encoder for our sound. */
    private LameGlobalFlags ready(Lame lame) throws IOException {
        connectParts(lame);
        LameGlobalFlags settings = lame.lame_init();
        settings.num_channels = channels;
        settings.in_samplerate = samplesPerSecond;
        settings.out_samplerate = samplesPerSecond;
        settings.mode = channels == 1 ? MPEGMode.MONO : MPEGMode.JOINT_STEREO;
        settings.brate = kilobits;
        settings.quality = EFFORT;
        settings.write_id3tag_automatic = false;
        settings.bWriteVbrTag = false;
        if (lame.lame_init_params(settings) < 0) throw new IOException("The MP3 encoder does not take " + samplesPerSecond + " samples per second");
        return settings;
    }

    /** LAME is made of several parts that must know each other. */
    private static void connectParts(Lame lame) {
        GainAnalysis gain = new GainAnalysis();
        BitStream bits = new BitStream();
        Presets presets = new Presets();
        QuantizePVT steps = new QuantizePVT();
        Quantize quantize = new Quantize();
        VBRTag frame = new VBRTag();
        Version version = new Version();
        ID3Tag names = new ID3Tag();
        Reservoir reservoir = new Reservoir();
        Takehiro codes = new Takehiro();
        MPGLib reader = new MPGLib();
        Interface readerCore = new Interface();
        Common common = new Common();
        lame.setModules(gain, bits, presets, steps, quantize, frame, version, names, reader);
        bits.setModules(gain, reader, version, frame);
        names.setModules(bits, version);
        presets.setModules(lame);
        quantize.setModules(bits, reservoir, steps, codes);
        steps.setModules(codes, reservoir, lame.enc.psy);
        reservoir.setModules(bits);
        codes.setModules(steps);
        frame.setModules(lame, bits, version);
        reader.setModules(readerCore, common);
        readerCore.setModules(frame, common);
    }

    /** The first bytes of an MP3: title, artist and cover picture, as music players read them (ID3, version 2.3). */
    public static byte[] names(String title, String artist, byte[] cover, String coverType) throws IOException {
        ByteArrayOutputStream parts = new ByteArrayOutputStream();
        addText(parts, "TIT2", title);
        addText(parts, "TPE1", artist);
        if (cover != null) {
            ByteArrayOutputStream picture = new ByteArrayOutputStream();
            picture.write(0);
            picture.write(coverType.getBytes(StandardCharsets.ISO_8859_1));
            // End of the type, "front cover", and an empty description.
            picture.write(new byte[]{0, 3, 0});
            picture.write(cover);
            addPart(parts, "APIC", picture.toByteArray());
        }
        int size = parts.size();
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.write(new byte[]{'I', 'D', '3', 3, 0, 0});
        // The size in groups of 7 bits, so that it never looks like the start of the sound.
        for (int shift = 21; shift >= 0; shift -= 7) all.write(size >> shift & 0x7f);
        parts.writeTo(all);
        return all.toByteArray();
    }

    /** Adds one line of text, in Unicode, so that every language is right. */
    private static void addText(ByteArrayOutputStream parts, String name, String text) throws IOException {
        if (text == null || text.isEmpty()) return;
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        content.write(new byte[]{1, (byte) 0xff, (byte) 0xfe});
        content.write(text.getBytes(StandardCharsets.UTF_16LE));
        addPart(parts, name, content.toByteArray());
    }

    /** Adds one part: its name, its size, two empty bytes, then the content. */
    private static void addPart(ByteArrayOutputStream parts, String name, byte[] content) throws IOException {
        DataOutputStream out = new DataOutputStream(parts);
        out.writeBytes(name);
        out.writeInt(content.length);
        out.writeShort(0);
        out.write(content);
    }
}
