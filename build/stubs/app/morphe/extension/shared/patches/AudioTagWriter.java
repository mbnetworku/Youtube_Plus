package app.morphe.extension.shared.patches;
import android.media.MediaDataSource; import java.io.IOException; import java.io.OutputStream;
/** Only for the compiler: the app's own code that puts title, artist and cover into a sound file. Not put into the app. */
final class AudioTagWriter {
    interface ProgressListener { void onProgress() throws IOException; }
    static final class Artwork { public Artwork(byte[] data, String type, int width, int height) { } public byte[] data() { return null; } public String mimeType() { return null; } }
    static final class Tags { public Tags(String title, String artist, String album, Artwork cover, ExportLyricsTags lyrics) { } }
    public static void writeMp4(MediaDataSource from, OutputStream to, Tags tags, ProgressListener listener) throws IOException { }
}
