package app.morphe.extension.shared.ui.glass.liquid;

import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.Map;

/**
 * Makes changing a tab one single movement of the glass highlight in the bottom bar.
 *
 * Without it the highlight starts to move when the app is already loading the new page, so the loading stops it
 * half way, and after a drag a second highlight runs after the glass lens. Here the highlight goes to the tab as
 * soon as the finger touches it, and the page changes when the highlight has arrived.
 */
public final class TabSlide {
    /** The page changes at the latest this long after the finger is lifted, even if the bar is not drawn. */
    private static final long LONGEST_WAIT_MS = 300;
    /** The highlight goes back if the app has not changed the page after this time. */
    private static final long GIVE_UP_MS = 1500;
    /** The highlight has arrived when both its ends are this close to the tab, as a part of its width. */
    private static final float ARRIVED = 0.12f;

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static final Runnable OPEN = TabSlide::open;
    private static final Runnable GIVE_UP = TabSlide::giveUp;
    /** The tab that the app itself shows as the chosen one. */
    private static WeakReference<View> chosen = new WeakReference<>(null);
    /** The tab the highlight goes to before the app has changed the page, or null. */
    private static View next;
    /** True from lifting the finger until the page is told to change. */
    private static boolean waiting;
    /** The glass lens that was let go last. The page waits until it is gone. */
    private static LiquidGlassTabLens dropped;
    private static float aimLeft;
    private static float aimRight;

    private TabSlide() {}

    /** The colour of a button's grey touch effect: invisible with liquid glass, because the moving glass shows the touch. */
    public static int touchColor(int color) {
        return LiquidGlass.isActive() ? 0 : color;
    }

    /** The finger touches the bar: send the highlight to the tab under it at once. */
    static void press(LiquidGlassTabLens lens, View bar) {
        // A very quick second tap: first finish the page change of the first one.
        if (waiting) {
            HANDLER.removeCallbacks(OPEN);
            open();
        }
        HANDLER.removeCallbacks(GIVE_UP);
        View tab = tabUnderFinger(lens, bar);
        next = isPage(tab) ? tab : null;
    }

    /**
     * The finger is lifted after a short tap. The app does not get this tap; the page is changed by us when the
     * highlight has arrived. A tap on the tab that is already open, on "+", and a long press stay with the app.
     */
    static MotionEvent tap(LiquidGlassTabLens lens, MotionEvent event) {
        boolean longPress = event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout();
        if (next == null || next == chosen.get() || !lens.pressed || longPress) {
            next = null;
            return event;
        }
        dropped = null;
        openSoon();
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        return cancel;
    }

    /** The glass lens is let go over a tab: that tab's page opens, or for a button like "+" its action starts. */
    static void drop(LiquidGlassTabLens lens, View tab) {
        dropped = lens;
        if (isPage(tab)) {
            next = tab;
            openSoon();
        } else {
            next = null;
            tab.post(tab::performClick);
        }
    }

    /** The glass lens is lifted: it grows out of the highlight, where the highlight is at this moment. */
    static void lift(LiquidGlassTabLens lens) {
        LiquidGlassBubble highlight = lens.glass.bubble;
        if (!highlight.placed) return;
        lens.lensLeft = highlight.left;
        lens.lensRight = highlight.right;
        lens.leftSpeed = highlight.leftSpeed;
        lens.rightSpeed = highlight.rightSpeed;
        lens.lensPlaced = true;
    }

    /** A touch ends in any way. The highlight takes over exactly where the lens is, and goes back if no page opens. */
    static void touchEnded(LiquidGlassTabLens lens) {
        if (lens.dragging && lens.lensPlaced) {
            LiquidGlassBubble highlight = lens.glass.bubble;
            highlight.left = lens.lensLeft;
            highlight.right = lens.lensRight;
            highlight.leftSpeed = lens.leftSpeed;
            highlight.rightSpeed = lens.rightSpeed;
            highlight.lastStep = SystemClock.uptimeMillis();
            highlight.placed = true;
        }
        if (!waiting) next = null;
    }

    /** Tells the bar over which tab the highlight belongs. The parameter is the tab the app has chosen. */
    static View target(View selected) {
        if (chosen.get() != selected) chosen = new WeakReference<>(selected);
        View tab = next;
        if (tab == null || selected == null) return selected;
        if (tab == selected) {
            if (!waiting) next = null;
            return selected;
        }
        return tab.getParent() == selected.getParent() && tab.isShown() ? tab : selected;
    }

    /** Remembers where the highlight has to go in this frame. */
    static void aim(RectF place) {
        aimLeft = place.left;
        aimRight = place.right;
    }

    /** Called after the highlight moved a step: changes the page as soon as the highlight has arrived. */
    static void moved(LiquidGlassBubble highlight) {
        if (!waiting) return;
        float near = (aimRight - aimLeft) * ARRIVED;
        boolean lensGone = dropped == null || dropped.lift <= 0f;
        if (lensGone && Math.abs(highlight.left - aimLeft) < near && Math.abs(highlight.right - aimRight) < near) {
            HANDLER.removeCallbacks(OPEN);
            HANDLER.post(OPEN);
        } else if (next != null) {
            redraw(next);
        }
    }

    /** Lets the page change when the highlight has arrived, or after the longest wait. */
    private static void openSoon() {
        waiting = true;
        HANDLER.removeCallbacks(GIVE_UP);
        HANDLER.removeCallbacks(OPEN);
        HANDLER.postDelayed(OPEN, LONGEST_WAIT_MS);
    }

    /** Changes the page now, the same way as a tap on the tab does. */
    private static void open() {
        View tab = next;
        if (!waiting || tab == null) return;
        waiting = false;
        dropped = null;
        HANDLER.postDelayed(GIVE_UP, GIVE_UP_MS);
        tab.performClick();
    }

    /** The app did not change the page: let the highlight go back to the tab that is open. */
    private static void giveUp() {
        View tab = next;
        if (waiting || tab == null) return;
        next = null;
        redraw(tab);
    }

    /** Draws the bar around this tab again in the next frame. */
    private static void redraw(View tab) {
        ViewParent row = tab.getParent();
        if (row != null && row.getParent() instanceof View) ((View) row.getParent()).postInvalidateOnAnimation();
    }

    /** Finds the button of the bar that is closest to the finger. */
    private static View tabUnderFinger(LiquidGlassTabLens lens, View bar) {
        ViewGroup buttons = LiquidGlassCapsule.getButtons(bar);
        View nearest = null;
        float best = Float.MAX_VALUE;
        for (int i = 0; buttons != null && i < buttons.getChildCount(); i++) {
            View button = buttons.getChildAt(i);
            if (button.getVisibility() != View.VISIBLE || button.getWidth() == 0) continue;
            float distance = Math.abs(lens.touchX - lens.glass.getButtonCenter(button, bar));
            if (distance < best) {
                best = distance;
                nearest = button;
            }
        }
        return nearest;
    }

    /** True for tabs that open a page, false for buttons that only do something, like "+" or settings. */
    private static boolean isPage(View tab) {
        try {
            Field field = Class.forName("app.morphe.extension.youtube.patches.YouTubeGlassNavigationBar").getDeclaredField("tabViews");
            field.setAccessible(true);
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) field.get(null)).entrySet()) {
                if (tab != null && ((WeakReference<?>) entry.getValue()).get() == tab) {
                    String name = entry.getKey().toString();
                    return !name.equals("CREATE") && !name.equals("SETTINGS") && !name.equals("SEARCH");
                }
            }
        } catch (Exception e) {
            android.util.Log.w("TabSlide", "Cannot tell what kind of tab this is", e);
        }
        return false;
    }
}
