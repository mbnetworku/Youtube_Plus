package app.morphe.extension.shared.patches;
import android.media.MediaDataSource; import java.io.File; import java.io.IOException; import java.util.List;
/** Only for the compiler: the app's own code that asks YouTube for the files of a video. Not put into the app. */
public final class ExportVideoDownloader {
    static AudioTagWriter.Artwork getArtwork(Video v) { return null; }
    enum Codec { AAC, AV1, H264, OPUS, VP9 }
    static final class Quality { public int quality() { return 0; } public int fps() { return 0; } public boolean hdr() { return false; } public String label() { return null; } }
    static final class Track { public String id() { return null; } public String name() { return null; } public boolean original() { return false; } }
    static final class Stream { public int bitrate() { return 0; } public Codec codec() { return null; } public long contentLength() { return 0; } public int itag() { return 0; } public Quality quality() { return null; } public String trackId() { return null; } public String url() { return null; } }
    static final class Video { final String author, title, videoId, userAgent; final List<Stream> audioStreams, videoStreams; final List<Track> tracks;
        private Video(String s) { author = title = videoId = userAgent = s; audioStreams = videoStreams = null; tracks = null; }
        public static Video fetch(String id) throws IOException, NoStreamsException { return null; } }
    static final class NoStreamsException extends Exception { }
    static final class FileSource extends MediaDataSource { public FileSource(File f) throws IOException { } public long getReadEnd() { return 0; } public long getSize() { return 0; } public int readAt(long p, byte[] b, int o, int n) { return 0; } public void close() throws IOException { } }
}
