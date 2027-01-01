package app.morphe.extension.shared.ui.glass.liquid;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;

import java.util.WeakHashMap;

import app.local.design.BarChoice;
import app.morphe.extension.shared.ui.glass.GlassStyle;

/**
 * The bottom bar as glass: clear glass that shows the page behind it, or frosted glass, as the user
 * has chosen (see BarChoice). Both are drawn by LightGlass, and both are dark enough (or light enough)
 * that the icons stay easy to see over any picture. The highlight of the open tab is one soft, flat
 * shape that slides.
 */
public final class BarLook {
    /** How strongly the page behind the bar is blurred. */
    private static final float BLUR_DP = 16f;
    /** How much of the bar is the theme's colour: 0 is clear glass, 1 is no glass at all. */
    private static final float COLOUR = 0.70f;
    /** The same where the page behind is as bright (or as dark) as the icons. */
    private static final float COLOUR_OVER_ALIKE = 0.84f;
    /** The strength of the colour that the app's sliders give when nobody has moved them. Moving them makes the glass clearer or denser. */
    private static final float USUAL_TINT = 0.20f * (0.65f + 0.45f * 20f / 50f);
    /** The highlight: white over the dark bar, black over the white bar. */
    private static final int HIGHLIGHT_DARK = 0x2EFFFFFF, HIGHLIGHT_LIGHT = 0x17000000;

    /** The glass of every bar there is: the one at the bottom, and the small ones in the settings. */
    private static final WeakHashMap<LiquidGlassCapsule, LightGlass> GLASS = new WeakHashMap<>();
    private static final int[] PLACE = new int[2];
    private static final Paint PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF HIGHLIGHT = new RectF();
    private static boolean highlightShown;
    /** The room between the edge of the bar and the highlight, as it was drawn last. */
    private static float room;

    private BarLook() {}

    /** True when the bottom bar is glass at all. Used for its touches: the finger can drag the highlight. */
    public static boolean isGlass() {
        return !GlassStyle.isOff();
    }

    /** True when this piece of glass is drawn here: always for the bar with the tabs, the others only in the "Liquid" style. */
    static boolean draws(LiquidGlassPlace place) {
        return place.kind().tabs ? isGlass() : LiquidGlass.isActive();
    }

    /**
     * Called before every new picture of the app. True while the bar is pushed out of the screen, as it is when the
     * page is scrolled down: then the glass forgets the page behind it, so that it is not drawn for nothing.
     */
    static boolean isAway(LiquidGlassCapsule bar, View view) {
        if (!bar.place.kind().tabs) return false;
        view.getLocationInWindow(PLACE);
        if (PLACE[1] + bar.capsule.top < view.getRootView().getHeight()) return false;
        if (bar.showsBackdrop) bar.backdrop.clear();
        return true;
    }

    /**
     * Called when the glass has to be drawn. Takes the highlight out, which is drawn flat afterwards, and draws the
     * bar's glass. False when the app's own glass has to be drawn: for other places, for older Android versions, and
     * where no page can be seen behind the bar.
     */
    static boolean before(LiquidGlassCapsule bar, LiquidGlassEngine.Params look, float density, Canvas canvas) {
        highlightShown = false;
        if (!bar.place.kind().tabs) return false;
        if (look.indicator != null) {
            HIGHLIGHT.set(look.indicator);
            room = HIGHLIGHT.top - bar.capsule.top;
            look.indicator = null;
            highlightShown = true;
        }
        if (Build.VERSION.SDK_INT >= 33 && bar.showsBackdrop && canvas.isHardwareAccelerated()) {
            LightGlass glass = GLASS.get(bar);
            if (glass == null) GLASS.put(bar, glass = new LightGlass());
            glass.draw(canvas, bar, look, density, BarChoice.isFrosted(), look.tintAlpha / USUAL_TINT);
            return true;
        }
        look.frostPx = BLUR_DP * density;
        look.tintAlpha = Math.max(look.tintAlpha, COLOUR);
        look.contrastTint = Math.max(look.contrastTint, COLOUR_OVER_ALIKE);
        // Frosted glass does not bend the picture and has no coloured edges.
        look.shiftPx = 0f;
        look.dispPx = 0f;
        return false;
    }

    /** Called right after the glass is drawn: puts the highlight on it, under the icons. */
    static void after(Canvas canvas, LiquidGlassEngine.Params look) {
        if (!highlightShown) return;
        PAINT.setColor(look.isDark ? HIGHLIGHT_DARK : HIGHLIGHT_LIGHT);
        canvas.drawRoundRect(HIGHLIGHT, look.indRadius, look.indRadius, PAINT);
    }

    /**
     * Draws the highlight while the finger holds and drags it: the same flat shape, only it follows the finger.
     * When the finger lets go, the resting highlight takes over at the same place, so nothing is left to draw here.
     */
    static void drag(LiquidGlassTabLens lens, Canvas canvas) {
        if (!lens.dragging) {
            lens.lift = 0f;
            return;
        }
        RectF bar = lens.glass.capsule;
        HIGHLIGHT.set(lens.lensLeft, bar.top + room, lens.lensRight, bar.bottom - room);
        float radius = HIGHLIGHT.height() / 2f;
        PAINT.setColor(lens.glass.isDark ? HIGHLIGHT_DARK : HIGHLIGHT_LIGHT);
        canvas.drawRoundRect(HIGHLIGHT, radius, radius, PAINT);
    }
}
