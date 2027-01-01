package app.morphe.extension.shared.patches;
import android.media.MediaExtractor; import android.media.MediaFormat; import android.net.Uri; import android.os.ParcelFileDescriptor; import java.io.IOException; import java.util.List;
/** Only for the compiler: the app's own code that writes files into the Download folder. Not put into the app. */
public final class OfflineVideoExporter {
    public interface SampleListener { void onSample() throws IOException; }
    static String getFileName(String title) { return null; }
    public static void mux(List<MediaExtractor> readers, List<MediaFormat> formats, ParcelFileDescriptor file, int kind, SampleListener listener) throws IOException { }
    static final class OutputFile { public static OutputFile create(String folder, String name, String ending, String type) throws IOException { return null; } public ParcelFileDescriptor descriptor() { return null; } public Uri uri() { return null; } public String finish() throws IOException { return null; } public void delete() { } }
}
