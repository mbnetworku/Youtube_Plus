package app.local.design;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.util.List;

import app.morphe.extension.shared.patches.SaveJob;
import app.morphe.extension.shared.theme.ThemeUtils;
import app.morphe.extension.youtube.shared.NavigationBar;
import app.morphe.extension.youtube.shared.ShortsPlayerState;

/**
 * The download sign in YouTube's top bar, beside the search. It opens the Downloads page, also without internet.
 * While something is downloading, a red ring around it fills up. It is only seen on the main pages, never beside
 * a back arrow or over a Short, and it can be switched off below the tabs ("+").
 */
public final class DownloadIcon extends View implements ViewTreeObserver.OnPreDrawListener {
    private static final int RED = 0xFFFF0033;
    private static final int LOOK_EVERY_MS = 500;
    /** Our own setting: false when the user does not want the sign. */
    private static final String WANTED = "top_downloads";

    private static Boolean wanted;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable look = this::look;
    private Drawable sign;
    private int colour;
    /** How much of all downloads is done, from 0 to 1, or -1 when there are none. */
    private float part = -1;

    /** Makes the sign. */
    private DownloadIcon(Context context) {
        super(context);
        setContentDescription("Downloads");
        // The same light under the finger as the other buttons have.
        TypedValue light = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, light, true)) setBackgroundResource(light.resourceId);
        setOnClickListener(view -> DownloadsPage.open(context));
    }

    /** Called when YouTube has made its top bar. Puts the sign beside the other buttons, once. */
    public static void attach(ViewGroup layout) {
        try {
            int number = layout.getResources().getIdentifier("toolbar", "id", layout.getContext().getPackageName());
            ViewGroup bar = layout.findViewById(number);
            if (bar == null) return;
            for (int i = 0; i < bar.getChildCount(); i++) if (bar.getChildAt(i) instanceof DownloadIcon) return;
            DownloadIcon icon = new DownloadIcon(layout.getContext());
            bar.addView(icon, new ViewGroup.LayoutParams(Screen.dp(layout.getContext(), 44), Screen.dp(layout.getContext(), 48)));
            // The bar has made its own kind of place from it. Its field "a" says where the sign stands: at the end, beside the buttons.
            ViewGroup.LayoutParams place = icon.getLayoutParams();
            try {
                place.getClass().getField("a").setInt(place, Gravity.END | Gravity.CENTER_VERTICAL);
                icon.setLayoutParams(place);
            } catch (ReflectiveOperationException e) {
                bar.removeView(icon);
                Log.w(Setup.TAG, "no place for the download sign", e);
            }
        } catch (Throwable t) {
            // YouTube's bar works without it.
            Log.e(Setup.TAG, "could not show the download sign", t);
        }
    }

    /** True unless the user has switched the sign off. */
    static boolean isWanted(Context context) {
        if (wanted == null) wanted = own(context).getBoolean(WANTED, true);
        return wanted;
    }

    /** Switches the sign on or off. It is seen at once. */
    static void want(Context context, boolean show) {
        wanted = show;
        own(context).edit().putBoolean(WANTED, show).apply();
    }

    /** Our own small settings file. */
    private static SharedPreferences own(Context context) {
        return context.getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
    }

    /** From now on the sign looks before each picture whether it should be there. */
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
        look();
    }

    /** No longer. */
    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        removeCallbacks(look);
        super.onDetachedFromWindow();
    }

    /** Shows the sign only on the main pages. Beside a back arrow the title needs the room, and a Short stays free. */
    @Override public boolean onPreDraw() {
        boolean arrow = getParent() instanceof NavigationBar.AppCompatToolbarPatchInterface
                && ((NavigationBar.AppCompatToolbarPatchInterface) getParent()).patch_getNavigationIcon() != null;
        int now = isWanted(getContext()) && !arrow && !ShortsPlayerState.isOpen() ? VISIBLE : GONE;
        if (getVisibility() != now) setVisibility(now);
        // YouTube can change between white and dark while the bar stays.
        if (now == VISIBLE && colour != ThemeUtils.getAppForegroundColor()) invalidate();
        return true;
    }

    /** Twice in a second while something is downloading, and now and then otherwise: how far is it? */
    private void look() {
        removeCallbacks(look);
        List<SaveJob> jobs = DownloadService.running();
        float all = jobs.isEmpty() ? -1 : 0;
        for (SaveJob job : jobs) all += job.part() / jobs.size();
        if (all != part) {
            part = all;
            setContentDescription(part < 0 ? "Downloads" : "Downloads, " + Math.round(part * 100) + " percent");
            invalidate();
        }
        if (isAttachedToWindow()) postDelayed(look, jobs.isEmpty() ? 4 * LOOK_EVERY_MS : LOOK_EVERY_MS);
    }

    /** Draws the sign in the colour of the other buttons, and the ring while something is downloading. */
    @Override protected void onDraw(Canvas canvas) {
        int now = ThemeUtils.getAppForegroundColor();
        if (sign == null || colour != now) {
            colour = now;
            sign = Screen.icon(getContext(), "yt_outline_experimental_download_black_24", now);
        }
        int half = Screen.dp(getContext(), part < 0 ? 12 : 9), x = getWidth() / 2, y = getHeight() / 2;
        if (sign != null) {
            sign.setBounds(x - half, y - half, x + half, y + half);
            sign.draw(canvas);
        }
        if (part < 0) return;
        float round = Screen.dp(getContext(), 15);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Screen.dp(getContext(), 2.5f));
        paint.setColor(now & 0xFFFFFF | 0x33000000);
        canvas.drawCircle(x, y, round, paint);
        paint.setColor(RED);
        canvas.drawArc(x - round, y - round, x + round, y + round, -90, Math.max(4, 360 * part), false, paint);
    }
}
