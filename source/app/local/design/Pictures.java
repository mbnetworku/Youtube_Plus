package app.local.design;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** The pictures of saved files: loads them in the background, keeps the last ones, and makes new ones small enough for a file. */
final class Pictures {
    /** The width of a picture in the list, and the longest side of a picture that is put into a file. */
    private static final int LIST = 480, IN_FILE = 1280;
    private static final int QUALITY = 88;

    /** The pictures that were shown last, up to 32 MB. */
    private static final LruCache<String, Bitmap> KEPT = new LruCache<String, Bitmap>(32 << 20) {
        /** How much memory one picture takes. */
        @Override protected int sizeOf(String name, Bitmap picture) {
            return picture.getByteCount();
        }
    };
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Pictures() {
    }

    /** Shows the picture of a saved file, as soon as it is there. Until then, and when there is none, the view shows only its background. */
    static void show(ImageView view, SavedFile file) {
        String name = file.key + " " + (file.picture == null ? file.size : file.picture.getName() + file.picture.lastModified());
        Context context = view.getContext().getApplicationContext();
        show(view, name, () -> load(context, file, LIST));
    }

    /** Gives the picture of a file as big as it is there, up to this width. Null when it has none. The answer comes on the main thread. */
    static void get(Context context, SavedFile file, int width, Consumer<Bitmap> then) {
        WORKERS.execute(() -> {
            Bitmap made = null;
            try {
                made = load(context, file, width);
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                // For example a song without a cover.
            }
            Bitmap picture = made;
            MAIN.post(() -> then.accept(picture));
        });
    }

    /** The same for a picture that is in memory already, as of a download that is going on. */
    static void show(ImageView view, String name, byte[] picture) {
        show(view, name, () -> small(picture, LIST));
    }

    /** What makes a picture. Runs in the background. */
    private interface Maker {
        Bitmap make() throws IOException;
    }

    /** Takes the picture from memory, or lets it be made. A view that shows something else meanwhile is left alone. */
    private static void show(ImageView view, String name, Maker maker) {
        if (name.equals(view.getTag()) && view.getDrawable() != null) return;
        view.setTag(name);
        Bitmap known = KEPT.get(name);
        view.setImageBitmap(known);
        if (known != null) return;
        WORKERS.execute(() -> {
            // The list may have moved on already.
            if (!name.equals(view.getTag())) return;
            Bitmap made = null;
            try {
                made = maker.make();
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                // For example a song without a cover.
            }
            if (made == null) return;
            Bitmap picture = made;
            KEPT.put(name, picture);
            MAIN.post(() -> {
                if (!name.equals(view.getTag())) return;
                view.setImageBitmap(picture);
                view.setAlpha(0f);
                view.animate().alpha(1).setDuration(160);
            });
        });
    }

    /** The picture of a file: the one that the app keeps, or what Android makes of the file. */
    private static Bitmap load(Context context, SavedFile file, int width) throws IOException {
        if (file.picture != null) {
            Bitmap kept = small(Files.readAllBytes(file.picture.toPath()), width);
            if (kept != null) return kept;
        }
        return context.getContentResolver().loadThumbnail(file.uri, new Size(width, width * 9 / 16), null);
    }

    /** Opens a picture not much bigger than this width, so that it takes little memory. */
    private static Bitmap small(byte[] picture, int width) {
        BitmapFactory.Options how = new BitmapFactory.Options();
        how.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(picture, 0, picture.length, how);
        how.inJustDecodeBounds = false;
        for (how.inSampleSize = 1; how.outWidth / (how.inSampleSize * 2) >= width; ) how.inSampleSize *= 2;
        return BitmapFactory.decodeByteArray(picture, 0, picture.length, how);
    }

    /** Opens a picture that the user chose, turned the right way, and makes it ready for a file. */
    static byte[] forFile(Context context, Uri picture) throws IOException {
        Bitmap opened = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), picture), (decoder, info, source) -> {
            Size size = info.getSize();
            float fit = Math.min(1, IN_FILE / (float) Math.max(size.getWidth(), size.getHeight()));
            decoder.setTargetSize(Math.max(1, Math.round(size.getWidth() * fit)), Math.max(1, Math.round(size.getHeight() * fit)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        return forFile(opened);
    }

    /** Packs a picture for a file (JPEG). */
    static byte[] forFile(Bitmap picture) {
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        picture.compress(Bitmap.CompressFormat.JPEG, QUALITY, packed);
        return packed.toByteArray();
    }

    /** The same picture very soft, to stand behind other things like frosted glass. It is small, the screen makes it big. */
    static Bitmap frosted(Bitmap picture) {
        int wide = 64, high = Math.max(1, 64 * picture.getHeight() / picture.getWidth()), all = wide * high;
        Bitmap small = Bitmap.createScaledBitmap(picture, wide, high, true).copy(Bitmap.Config.ARGB_8888, true);
        int[] from = new int[all], to = new int[all];
        small.getPixels(from, 0, wide, 0, 0, wide, high);
        for (int round = 0; round < 3; round++) {
            soften(from, to, wide, high, 1, wide);
            soften(to, from, high, wide, wide, 1);
        }
        small.setPixels(from, 0, wide, 0, 0, wide, high);
        return small;
    }

    /** Mixes every point with the four at each side of it. "step" leads to the next point of a line, "jump" to the next line. */
    private static void soften(int[] from, int[] to, int length, int count, int step, int jump) {
        for (int line = 0; line < count; line++) {
            for (int i = 0; i < length; i++) {
                int red = 0, green = 0, blue = 0;
                for (int near = -4; near <= 4; near++) {
                    int point = from[line * jump + Math.max(0, Math.min(length - 1, i + near)) * step];
                    red += point >> 16 & 0xff;
                    green += point >> 8 & 0xff;
                    blue += point & 0xff;
                }
                to[line * jump + i * step] = 0xff000000 | red / 9 << 16 | green / 9 << 8 | blue / 9;
            }
        }
    }
}
