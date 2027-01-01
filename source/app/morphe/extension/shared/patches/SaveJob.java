package app.morphe.extension.shared.patches;

import android.os.Environment;
import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.StatFs;
import android.util.Log;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

import app.local.design.Mp3;
import app.local.design.Mp3Writer;
import app.local.design.Mp4Joiner;
import app.local.design.NewFile;
import app.local.design.SavedFiles;
import app.local.design.Unusual;
import app.local.design.WebmJoiner;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.patches.ExportVideoDownloader.FileSource;
import app.morphe.extension.shared.patches.ExportVideoDownloader.Stream;
import app.morphe.extension.shared.patches.OfflineVideoExporter.OutputFile;

/** One video or song that is being saved as a file: loads it, makes the file, and says how far it is. */
public final class SaveJob implements Runnable {
    /** Where the work stands. */
    public enum Step {WAITING, LOADING, NO_INTERNET, MAKING, DONE, FAILED, STOPPED}

    /** Thrown inside the work when the user has stopped it. */
    static final class Stopped extends IOException {
    }

    /** Thrown when YouTube says no. Asking again would not help. */
    static final class Refused extends IOException {
        /** Keeps YouTube's answer for the log. */
        Refused(String answer) {
            super(answer);
        }
    }

    private static final String TAG = "LocalDesign";
    private static final String FOLDER = "local_downloads";
    /** Free space to leave on the phone. */
    private static final long SPARE_SPACE = 50000000;
    private static final int LONGEST_FOR_PICTURE_S = 10;

    public final String videoId, title;
    /** What was chosen, for example "720p". */
    public final String name;
    private final SaveOffer offer;
    private final SaveOffer.Choice choice;
    private final List<Stream> streams = new ArrayList<>();
    /** All bytes that have to be loaded. */
    public final long size;
    private final AtomicLong loaded = new AtomicLong();
    /** How much of the file is made, from 0 to 1. */
    private volatile float made;
    private volatile boolean stop;
    private volatile Step step = Step.WAITING;
    private volatile String problem, place, type;
    private volatile Uri file;
    private final FutureTask<AudioTagWriter.Artwork> picture;

    /** Gets ready to save one line of an offer, with the sound in the language with this number. */
    public SaveJob(SaveOffer offer, SaveOffer.Choice choice, int language) {
        this.offer = offer;
        this.choice = choice;
        videoId = offer.video.videoId;
        title = offer.title;
        name = choice.name;
        if (choice.picture != null) {
            streams.add(choice.picture);
            streams.add(offer.soundFor(choice.picture, language));
        } else {
            streams.add(isMp3() ? offer.sourceForMp3(language) : offer.sound(ExportVideoDownloader.Codec.AAC, language));
        }
        long all = 0;
        for (Stream stream : streams) all += stream.contentLength();
        size = all;
        picture = new FutureTask<>(this::loadPicture);
    }

    /** Loads YouTube's picture of the video. Null when that does not work: the file is also good without it. */
    private AudioTagWriter.Artwork loadPicture() {
        try {
            return ExportVideoDownloader.getArtwork(offer.video);
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "no picture for " + videoId, e);
            return null;
        }
    }

    /** YouTube's picture of the video, or null while it is not there. */
    public byte[] picture() {
        AudioTagWriter.Artwork there = picture.isDone() ? artwork() : null;
        return there == null ? null : there.data();
    }

    /** Waits a moment for YouTube's picture. Null when there is none. */
    private AudioTagWriter.Artwork artwork() {
        try {
            return picture.get(LONGEST_FOR_PICTURE_S, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException | InterruptedException e) {
            Log.w(TAG, "the picture for " + videoId + " takes too long", e);
            return null;
        }
    }

    /** Who made the video. YouTube's own music channels are called "Artist - Topic". */
    private String artist() {
        return offer.author.replaceFirst(" - Topic$", "");
    }

    /** What the list of downloads says about the quality. */
    private String quality() {
        return choice.picture != null ? choice.name : isMp3() ? choice.size + " kbit/s" : "";
    }

    /** What the download becomes, in one word: the size of the picture, "MP3", or "M4A". */
    public String kind() {
        return choice.picture != null ? choice.name : isMp3() ? "MP3" : "M4A";
    }

    /** True when the sound becomes an MP3. */
    private boolean isMp3() {
        return choice.picture == null && choice.size > 0;
    }

    public Step step() {
        return step;
    }

    /** True while there is still something to do. */
    public boolean isRunning() {
        return step == Step.WAITING || step == Step.LOADING || step == Step.NO_INTERNET || step == Step.MAKING;
    }

    /** The bytes that are on the phone already. */
    public long loaded() {
        return loaded.get();
    }

    /** How much of the whole work is done, from 0 to 1. Making an MP3 takes longer than loading it. */
    public float part() {
        float loading = isMp3() ? 0.3f : 0.9f;
        return loading * loaded.get() / size + (1 - loading) * made;
    }

    /** What went wrong, in words for the user. */
    public String problem() {
        return problem;
    }

    /** The folder of the finished file, for example "Download/YouTube". */
    public String place() {
        return place;
    }

    /** The finished file, for other apps. */
    public Uri file() {
        return file;
    }

    /** The kind of the finished file, for example "audio/mpeg". */
    public String type() {
        return type;
    }

    /** Ends the work. What is there already is thrown away. */
    public synchronized void stop() {
        if (!isRunning()) return;
        stop = true;
        step = Step.STOPPED;
    }

    /** Goes on to the next step, unless the user has stopped the work. */
    private synchronized void go(Step next) {
        if (!stop) step = next;
    }

    /** Called often by all parts of the work: ends it when the user wants that. */
    private void check() throws Stopped {
        if (stop) throw new Stopped();
    }

    /** Does the whole work. Runs on its own thread. */
    @Override public void run() {
        List<File> files = new ArrayList<>();
        long began = System.currentTimeMillis();
        // YouTube's picture is loaded at the same time, so that the list of downloads shows it early.
        new Thread(picture, "picture").start();
        try {
            check();
            File folder = folder();
            if (new StatFs(folder.getPath()).getAvailableBytes() < 2 * size + SPARE_SPACE) throw new IOException("no space");
            go(Step.LOADING);
            load(folder, files);
            go(Step.MAKING);
            long there = System.currentTimeMillis();
            make(files);
            go(Step.DONE);
            Log.i(TAG, "saved " + name + " of " + videoId + " in " + place + ": loaded in " + (there - began) + " ms, made in " + (System.currentTimeMillis() - there) + " ms");
        } catch (Stopped e) {
            Log.i(TAG, "stopped saving " + name + " of " + videoId);
        } catch (Exception | OutOfMemoryError e) {
            Log.e(TAG, "could not save " + name + " of " + videoId, e);
            problem = problem(e);
            go(Step.FAILED);
        } finally {
            for (File part : files) part.delete();
        }
    }

    /** Says in plain words what went wrong. */
    private static String problem(Throwable e) {
        if ("no space".equals(e.getMessage())) return "There is not enough free space on the phone.";
        if (e instanceof Refused) return "YouTube did not give the file. Please try again.";
        if (!Utils.isNetworkConnected()) return "There is no internet.";
        return "The file could not be saved. Please try again.";
    }

    /** The folder for unfinished files. Android may empty it, so nothing stays behind for ever. */
    private static File folder() throws IOException {
        File folder = new File(Utils.getContext().getCacheDir(), FOLDER);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("no folder " + folder);
        return folder;
    }

    /** Throws away what an earlier, killed download left behind. Only call it when nothing is being saved. */
    public static void tidyUp(Context context) {
        File[] old = new File(context.getCacheDir(), FOLDER).listFiles();
        if (old != null) for (File part : old) part.delete();
    }

    /** Loads the picture and the sound into files of their own. */
    private void load(File folder, List<File> files) throws IOException, InterruptedException {
        PieceLoader loader = new PieceLoader(offer.video.userAgent, new PieceLoader.Listener() {
            @Override public void loaded(int bytes) throws Stopped {
                check();
                loaded.addAndGet(bytes);
            }

            @Override public void internet(boolean there) {
                go(there ? Step.LOADING : Step.NO_INTERNET);
            }
        });
        for (Stream stream : streams) {
            File part = new File(folder, videoId + "." + stream.itag() + "." + System.nanoTime());
            files.add(part);
            loader.add(stream.url(), stream.contentLength(), part);
        }
        loader.run();
    }

    /**
     * Finds a name that Android accepts for the new file. When another app has deleted a file of the same name, Android can still
     * have it in its list, and then refuses the finished file. So the name is tried with an empty file first, and gets a number if need be.
     */
    private static String freeName(String name, String ending) {
        File folder = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "YouTube");
        if (!folder.isDirectory()) return name;
        for (int number = 0; number < 20; number++) {
            String next = number == 0 ? name : name + " (" + number + ")";
            File file = new File(folder, next + ending);
            try {
                if (file.createNewFile()) {
                    file.delete();
                    return next;
                }
            } catch (IOException | SecurityException refused) {
                Log.i(TAG, "Android does not take the name with number " + number);
            }
        }
        return name;
    }

    /** Makes the finished file in the phone's Download folder. */
    private void make(List<File> files) throws Exception {
        boolean webm = choice.picture != null && SaveOffer.isWebm(choice.picture);
        String ending = choice.picture != null ? webm ? ".webm" : ".mp4" : isMp3() ? ".mp3" : ".m4a";
        type = choice.picture != null ? webm ? "video/webm" : "video/mp4" : isMp3() ? "audio/mpeg" : "audio/mp4";
        OutputFile out = OutputFile.create(null, freeName(OfflineVideoExporter.getFileName(title), ending), ending, type);
        try {
            if (choice.picture != null) {
                join(files, out, webm);
            } else {
                writeSound(files.get(0), out);
            }
            check();
            place = out.finish();
            file = out.uri();
            AudioTagWriter.Artwork cover = artwork();
            SavedFiles.remember(Utils.getContext(), file, title, artist(), quality(), videoId, cover == null ? null : cover.data());
        } catch (Exception | OutOfMemoryError e) {
            out.delete();
            throw e;
        }
    }

    /** Puts the picture and the sound into one file, without changing them. An MP4 also gets the title, the channel and YouTube's picture, so that the phone's own apps show them. */
    private void join(List<File> files, OutputFile out, boolean webm) throws IOException {
        FileDescriptor to = out.descriptor().getFileDescriptor();
        NewFile.Listener listener = bytes -> {
            check();
            made = Math.min(1, bytes / (float) size);
        };
        try {
            AudioTagWriter.Artwork cover = webm ? null : artwork();
            if (webm) WebmJoiner.join(files.get(0), files.get(1), to, listener);
            else Mp4Joiner.join(files.get(0), files.get(1), to, title, artist(), cover == null ? null : cover.data(), listener);
        } catch (Unusual | RuntimeException e) {
            Log.w(TAG, "Android has to make the file of " + videoId, e);
            NewFile.empty(to);
            joinSlowly(files, out, webm);
            if (!webm) writeTags(out);
        }
    }

    /** Lets Android put the picture and the sound into one file. It knows every kind of file, but takes much longer. */
    private void joinSlowly(List<File> files, OutputFile out, boolean webm) throws IOException {
        List<FileSource> sources = new ArrayList<>();
        List<MediaExtractor> readers = new ArrayList<>();
        List<MediaFormat> kinds = new ArrayList<>();
        try {
            for (File part : files) {
                FileSource source = new FileSource(part);
                sources.add(source);
                MediaExtractor reader = new MediaExtractor();
                readers.add(reader);
                reader.setDataSource(source);
                if (reader.getTrackCount() == 0) throw new IOException("nothing to play in " + part.getName());
                reader.selectTrack(0);
                kinds.add(reader.getTrackFormat(0));
            }
            int kind = webm ? MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM : MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4;
            OfflineVideoExporter.mux(readers, kinds, out.descriptor(), kind, () -> {
                check();
                long read = 0;
                for (FileSource source : sources) read += source.getReadEnd();
                made = Math.min(1, read / (float) size);
            });
        } finally {
            for (MediaExtractor reader : readers) reader.release();
            for (FileSource source : sources) source.close();
        }
    }

    /** Puts the title, the channel and YouTube's picture into a finished video, so that the phone's own apps show them. */
    private void writeTags(OutputFile out) {
        AudioTagWriter.Artwork cover = artwork();
        try {
            FileTags.writeFilm(out.descriptor().getFileDescriptor(), title, artist(), cover == null ? null : cover.data());
        } catch (IOException | RuntimeException e) {
            // The video plays without them too.
            Log.w(TAG, "no title in the file of " + videoId, e);
        }
    }

    /** Writes only the sound, with title, artist and cover: as it is, or as an MP3. */
    private void writeSound(File from, OutputFile out) throws IOException {
        AudioTagWriter.Artwork cover = artwork();
        String artist = artist();
        FileSource source = new FileSource(from);
        try {
            OutputStream to = new BufferedOutputStream(new FileOutputStream(out.descriptor().getFileDescriptor()), 1 << 16);
            if (isMp3()) {
                to.write(Mp3Writer.names(title, artist, cover == null ? null : cover.data(), cover == null ? null : cover.mimeType()));
                Mp3.make(from, source, to, choice.size, part -> {
                    check();
                    made = part;
                });
            } else {
                AudioTagWriter.writeMp4(source, to, new AudioTagWriter.Tags(title, artist, null, cover, null), this::check);
            }
            to.flush();
        } finally {
            source.close();
        }
    }
}
