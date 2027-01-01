package app.local.design;

import android.app.Activity;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Turns the red progress line on the Shorts screen white. */
final class ShortsLine {
    /** Screens that are already being watched. */
    private static final WeakHashMap<Activity, Boolean> watched = new WeakHashMap<>();

    private ShortsLine() {
    }

    /**
     * Looks for the line whenever the layout of the screen changes. That is far less often
     * than every frame, so scrolling is not slowed down.
     */
    static void attach(final Activity activity) {
        if (activity == null || watched.put(activity, true) != null) return;
        final int id = activity.getResources().getIdentifier("reel_time_bar", "id", activity.getPackageName());
        if (id == 0) return;
        final View root = activity.getWindow().getDecorView();
        final WeakReference<?>[] done = {null};
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (done[0] != null && ((View) done[0].get()) != null && ((View) done[0].get()).isAttachedToWindow()) return;
            View line = root.findViewById(id);
            if (line == null) return;
            makeWhite(line);
            done[0] = new WeakReference<>(line);
        });
    }

    /**
     * Draws the line through a filter that copies its red channel into green and blue: red
     * becomes white, and the grey part stays grey.
     */
    private static void makeWhite(View line) {
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(new float[] {
                1, 0, 0, 0, 0,
                1, 0, 0, 0, 0,
                1, 0, 0, 0, 0,
                0, 0, 0, 1, 0}));
        line.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
    }
}
