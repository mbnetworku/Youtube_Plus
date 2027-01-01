package app.morphe.extension.shared.patches;

import android.net.Uri;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.TreeMap;

import app.morphe.extension.shared.patches.ExportVideoDownloader.Codec;
import app.morphe.extension.shared.patches.ExportVideoDownloader.Stream;
import app.morphe.extension.shared.patches.ExportVideoDownloader.Track;
import app.morphe.extension.shared.patches.ExportVideoDownloader.Video;
import app.morphe.extension.shared.requests.Requester;

/**
 * What can be saved of one video: the picture sizes and the kinds of sound. The app's own code asks
 * YouTube for them, with or without an account. This class only makes a short list of them that everyone understands.
 */
public final class SaveOffer {
    /** Sound with more than two channels, made for home cinemas (YouTube's numbers for it). Phones and MP3 files have two. */
    private static final List<Integer> CINEMA_SOUND = Arrays.asList(256, 258, 325, 328, 338, 773);
    /** The two strengths of an MP3, in kilobits per second. YouTube's own sound has about 130, so more than 192 would only make the file bigger. */
    private static final int STRONG = 192, SMALL = 128;
    /** The name is not worth a long wait. */
    private static final int NAME_TIMEOUT_MS = 5000;

    /** One line to choose from. */
    public static final class Choice {
        /** What the user reads, for example "720p" and "MP4 · 80 MB". */
        public final String name, detail;
        /** Finds the same choice again for the next video: the height of the picture or the strength of the sound. */
        public final int size;
        /** The picture to save, or null when only the sound is wanted. */
        final Stream picture;

        /** Keeps one line. */
        private Choice(String name, String detail, int size, Stream picture) {
            this.name = name;
            this.detail = detail;
            this.size = size;
            this.picture = picture;
        }
    }

    final Video video;
    /** The name of the video. */
    public final String title;
    /** The channel the video is from, or an empty text. */
    final String author;
    /** Picture sizes, the biggest first. */
    public final List<Choice> videos = new ArrayList<>();
    /** MP3 in two strengths, and YouTube's own sound as it is. */
    public final List<Choice> sounds = new ArrayList<>();
    /** The languages of the sound, the original one first. Empty when there is only one. */
    public final List<String> languages = new ArrayList<>();

    /** Asks YouTube. Takes a few seconds, so never call it on the main thread. Returns null when YouTube gives nothing for this video. */
    public static SaveOffer ask(String videoId) throws IOException {
        try {
            return new SaveOffer(Video.fetch(videoId));
        } catch (ExportVideoDownloader.NoStreamsException e) {
            return null;
        }
    }

    /** Makes the lists from what YouTube gave. */
    private SaveOffer(Video video) {
        this.video = video;
        String name = video.title, channel = video.author == null ? "" : video.author;
        if (name == null || name.isEmpty() || name.equals(video.videoId)) {
            JSONObject names = names(video.videoId);
            name = names.optString("title", video.videoId);
            channel = names.optString("author_name", channel);
        }
        title = name;
        author = channel;
        for (Track track : video.tracks) languages.add(track.name());
        addVideos();
        addSounds();
    }

    /** Some of YouTube's answers come without the video's name. Then its open page for other websites tells the name and the channel. Empty when that does not work either. */
    private static JSONObject names(String videoId) {
        HttpURLConnection connection = null;
        try {
            connection = Requester.openConnection("https://www.youtube.com/oembed?format=json&url="
                    + Uri.encode("https://www.youtube.com/watch?v=" + videoId));
            connection.setConnectTimeout(NAME_TIMEOUT_MS);
            connection.setReadTimeout(NAME_TIMEOUT_MS);
            try (Scanner text = new Scanner(connection.getInputStream(), "UTF-8").useDelimiter("\\A")) {
                return new JSONObject(text.next());
            }
        } catch (IOException | JSONException | RuntimeException e) {
            return new JSONObject();
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** One line for each height of the picture. */
    private void addVideos() {
        Map<Integer, Stream> best = new TreeMap<>(Collections.reverseOrder());
        for (Stream stream : video.videoStreams) {
            int height = stream.quality().quality();
            Stream other = best.get(height);
            if (other == null || rank(stream) < rank(other)) best.put(height, stream);
        }
        for (Map.Entry<Integer, Stream> line : best.entrySet()) {
            Stream picture = line.getValue(), sound = soundFor(picture, 0);
            if (sound == null) continue;
            String kind = isWebm(picture) ? "WebM" : "MP4";
            videos.add(new Choice(picture.quality().label(), kind + " · " + megabytes(picture.contentLength() + sound.contentLength()), line.getKey(), picture));
        }
    }

    /** Which of two pictures with the same height is better (the lower number): normal colours before HDR, then the kind that most players can show, then more frames. */
    private static int rank(Stream stream) {
        int kind = stream.codec() == Codec.H264 ? 0 : stream.codec() == Codec.VP9 ? 1 : 2;
        return (stream.quality().hdr() ? 1000 : 0) + kind * 100 - Math.min(99, stream.quality().fps());
    }

    /** Two MP3 files and, without any change, the sound as YouTube has it. */
    private void addSounds() {
        Stream source = sourceForMp3(0), same = sound(Codec.AAC, 0);
        if (source != null && source.bitrate() > 0) {
            double seconds = seconds(source);
            sounds.add(new Choice("MP3, best sound", STRONG + " kbit/s · " + megabytes(Math.round(seconds * STRONG * 125)), STRONG, null));
            sounds.add(new Choice("MP3, small file", SMALL + " kbit/s · " + megabytes(Math.round(seconds * SMALL * 125)), SMALL, null));
        }
        if (same != null) sounds.add(new Choice("Original sound", "M4A · " + megabytes(same.contentLength()), 0, null));
    }

    /** How long a sound is. YouTube writes it into the web address; without it the size gives a good guess. */
    private static double seconds(Stream sound) {
        try {
            return Double.parseDouble(Uri.parse(sound.url()).getQueryParameter("dur"));
        } catch (RuntimeException e) {
            return sound.contentLength() * 8.0 / sound.bitrate();
        }
    }

    /** True when a picture needs a WebM file. All others fit into an MP4, which more players know. */
    static boolean isWebm(Stream picture) {
        return picture.codec() == Codec.VP9;
    }

    /** The sound that fits into the same file as a picture. */
    Stream soundFor(Stream picture, int language) {
        return sound(isWebm(picture) ? Codec.OPUS : Codec.AAC, language);
    }

    /** The sound an MP3 is made from. Opus keeps the high notes that YouTube's other kind leaves out. */
    Stream sourceForMp3(int language) {
        Stream opus = sound(Codec.OPUS, language);
        return opus != null ? opus : sound(Codec.AAC, language);
    }

    /** The best sound of one kind and language. YouTube's list begins with the best. */
    Stream sound(Codec kind, int language) {
        String track = video.tracks.isEmpty() ? null : video.tracks.get(language).id();
        Stream spare = null;
        for (Stream stream : video.audioStreams) {
            if (stream.codec() != kind || track != null && !track.equals(stream.trackId())) continue;
            if (!CINEMA_SOUND.contains(stream.itag())) return stream;
            if (spare == null) spare = stream;
        }
        return spare;
    }

    /** A size that people can read, for example "80 MB" or "1.5 GB". */
    public static String megabytes(long bytes) {
        double size = bytes / 1000000.0;
        if (size >= 1000) return String.format(Locale.US, "%.1f GB", size / 1000);
        return size >= 10 ? Math.round(size) + " MB" : String.format(Locale.US, "%.1f MB", size);
    }
}
