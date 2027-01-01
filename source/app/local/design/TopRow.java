package app.local.design;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.Log;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.List;

import app.morphe.extension.youtube.patches.DisableAutoFeedRefreshPatch.TabsBar;

/**
 * The row at the top of Home: "+", the tabs, "More", and one highlight that slides from tab to tab: soft glass
 * in the dark theme, a red line under the word in the white one.
 * It lies over YouTube's own row. That row still does the work (it knows which tab is open and how far
 * the finger has moved the page), this one only looks at it, so the highlight always moves with the page.
 * On channel pages it hides itself and YouTube's row is seen as before.
 */
public final class TopRow extends HorizontalScrollView implements ViewTreeObserver.OnPreDrawListener {
    /** The row goes away with the finger, comes back on the way up, and never stays half hidden. */
    private static final int SCROLLS_AWAY = 1 | 4 | 16;
    /** Sizes of the picture, in dp: the room for "+" and at the end, the room beside a word, and the highlight. */
    private static final float PLUS = 38f, END = 9f, BESIDE = 11f, BESIDE_LEAST = 7f, HIGH = 41f, WIDER = 16.5f;

    /** Where the app keeps how a row at the top scrolls, and true when that place was not found. */
    private static Field scrollFlags;
    private static boolean staysPut;
    /** The row with our tabs that came to the screen last. */
    private static WeakReference<TopRow> newest = new WeakReference<>(null);

    private final View container, row, line;
    private final TabsBar tabs;
    private final Words words;
    private final float density;
    /** YouTube's first tab and their number when this row was made the last time. */
    private Object known;
    private int count = -1;
    private boolean ours;
    private int tab = -1, flagsBefore, lineBefore, startBefore, endBefore;
    private float moved;
    private int bright, dim;
    private boolean dark = true;
    /** The page "More" while it is open, how far the highlight has moved to its word, and true while a page opened from it is in front. */
    private MorePage more;
    private float toMore;
    private ValueAnimator sliding;
    private boolean comesBack;

    /** Called each time YouTube gives the rows at the top their look. Lays our row over YouTube's, once. */
    public static void attach(View container) {
        try {
            View row = findRow(container);
            if (row == null) return;
            ViewGroup parent = (ViewGroup) row.getParent();
            for (int i = 0; i < parent.getChildCount(); i++) if (parent.getChildAt(i) instanceof TopRow) return;
            parent.addView(new TopRow(container, row), new FrameLayout.LayoutParams(-1, -1));
        } catch (Throwable t) {
            // Without our row YouTube's row is seen, the tabs work the same.
            Log.e(Setup.TAG, "could not put up the row at the top", t);
        }
    }

    /**
     * Called when Back is pressed and there is no page to go back to. From another tab it opens the tab
     * "Home" first and says so, on "Home" it says no and the app closes as usual.
     */
    public static boolean goHome() {
        try {
            TopRow top = newest.get();
            if (top == null || !top.ours || !top.isShown()) return false;
            if (top.more != null) {
                top.closeMore(true);
                return true;
            }
            if (top.tabs.patch_getSelectedTab() < 1) return false;
            return ((View) top.tabs.patch_getTabs().get(0)).performClick();
        } catch (Throwable t) {
            Log.e(Setup.TAG, "could not go back to the first tab", t);
            return false;
        }
    }

    /**
     * Called before the app puts back the tabs a page had when another page came over it. When the app is
     * opened by a link, Home is still loading at that moment: "no tabs" was noted, and the real ones came
     * later, behind the other page. Says yes when that is so, and the tabs then stay.
     */
    public static boolean cameLater(List<?> noted, View row) {
        try {
            if (!noted.isEmpty() || !(row instanceof TabsBar)) return false;
            List<?> now = ((TabsBar) row).patch_getTabs();
            return !now.isEmpty() && TopTabs.isOurs(title(now.get(0)));
        } catch (Throwable t) {
            Log.e(Setup.TAG, "could not look at the tabs", t);
            return false;
        }
    }

    /** Finds YouTube's row of tabs inside a view. */
    private static View findRow(View view) {
        if (view instanceof TabsBar) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = findRow(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /** Makes the empty row. It stays hidden until YouTube's row holds our tabs. */
    private TopRow(View container, View row) {
        super(row.getContext());
        this.container = container;
        this.row = row;
        tabs = (TabsBar) row;
        density = getResources().getDisplayMetrics().density;
        int id = getResources().getIdentifier("tabs_bar_bottom_separator", "id", getContext().getPackageName());
        line = container.findViewById(id);
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVisibility(GONE);
        words = new Words(getContext());
        addView(words, new LayoutParams(-2, -1));
    }

    /** Starts looking at YouTube's row. */
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (ours) newest = new WeakReference<>(this);
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    /** Stops looking when the screen is closed. */
    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    /** Runs before every picture the screen shows: takes over new tabs and moves the highlight. */
    @Override
    public boolean onPreDraw() {
        try {
            List<?> list = tabs.patch_getTabs();
            Object first = list.isEmpty() ? null : list.get(0);
            if (first != known || list.size() != count) {
                known = first;
                count = list.size();
                boolean before = ours;
                ours = count > 1 && TopTabs.isOurs(title(first));
                if (ours || before) {
                    show(list);
                    if (!ours) closeMore(false);
                    else if (comesBack) openMore(false);
                    comesBack = comesBack && !ours;
                    // The row has changed: measure it first, then draw.
                    return false;
                }
            }
            if (!ours) return true;
            stayMoving();
            if (more != null) placeMore();
            int now = tabs.patch_getIndicatorTab();
            float offset = tabs.patch_getIndicatorOffset();
            if (now != tab || offset != moved) {
                tab = now;
                moved = offset;
                follow();
            }
        } catch (Throwable t) {
            Log.e(Setup.TAG, "the row at the top failed", t);
        }
        return true;
    }

    /** Opens the page "More" below the row, over the list of Home. */
    private void openMore(boolean slowly) {
        if (more != null) return;
        View bar = bar();
        ViewGroup screen = (ViewGroup) bar.getParent();
        more = new MorePage(getContext(), dark, () -> comesBack = true);
        screen.addView(more, new ViewGroup.LayoutParams(-1, -1));
        placeMore();
        if (slowly) {
            more.setAlpha(0f);
            more.animate().alpha(1f).setDuration(160).start();
        }
        slide(1f, slowly);
    }

    /** Closes the page "More", and the highlight goes back to the open tab. */
    private void closeMore(boolean slowly) {
        if (more == null) return;
        MorePage page = more;
        more = null;
        if (slowly) page.animate().alpha(0f).setDuration(140).withEndAction(() -> remove(page)).start();
        else post(() -> remove(page));
        if (!slowly) page.setVisibility(INVISIBLE);
        slide(0f, slowly);
    }

    /** Takes a closed page off the screen. */
    private static void remove(View page) {
        if (page.getParent() != null) ((ViewGroup) page.getParent()).removeView(page);
    }

    /** The whole bar at the top with the logo: the last view on the way up before the one that fills the screen. */
    private View bar() {
        View view = container;
        int high = getRootView().getHeight() * 6 / 10;
        while (view.getParent() instanceof View && ((View) view.getParent()).getHeight() < high) view = (View) view.getParent();
        return view;
    }

    /** Called when a button of the bar at the bottom is tapped: "Home" closes the page "More". */
    public static void tapped(Object button) {
        TopRow top = newest.get();
        if (top != null && "HOME".equals(String.valueOf(button))) top.closeMore(true);
    }

    /** Keeps the page right below the bar at the top. */
    private void placeMore() {
        View bar = bar();
        float y = bar.getBottom() + bar.getTranslationY();
        if (more.getTranslationY() != y) more.setTranslationY(y);
    }

    /** Moves the highlight between the open tab and "More". */
    private void slide(float goal, boolean slowly) {
        if (sliding != null) sliding.cancel();
        if (!slowly) {
            toMore = goal;
            follow();
            return;
        }
        sliding = ValueAnimator.ofFloat(toMore, goal).setDuration(240);
        sliding.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        sliding.addUpdateListener(now -> {
            toMore = (float) now.getAnimatedValue();
            follow();
        });
        sliding.start();
    }

    /** Shows our row with the titles of YouTube's tabs, or gives YouTube's row its place back. */
    private void show(List<?> list) {
        setVisibility(ours ? VISIBLE : GONE);
        row.setAlpha(ours ? 0f : 1f);
        row.setImportantForAccessibility(ours ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        // YouTube keeps free room at both sides. Ours needs the whole width, its words keep their own distance.
        View parent = (View) getParent();
        ViewGroup.MarginLayoutParams place = (ViewGroup.MarginLayoutParams) parent.getLayoutParams();
        if (ours) {
            startBefore = Math.max(startBefore, place.getMarginStart());
            endBefore = Math.max(endBefore, place.getMarginEnd());
        }
        place.setMarginStart(ours ? 0 : startBefore);
        place.setMarginEnd(ours ? 0 : endBefore);
        parent.setLayoutParams(place);
        if (line != null) {
            if (ours && line.getVisibility() != INVISIBLE) lineBefore = line.getVisibility();
            line.setVisibility(ours ? INVISIBLE : lineBefore);
        }
        if (ours) {
            newest = new WeakReference<>(this);
            words.fill(list);
            tab = -1;
        } else {
            letScroll(flagsBefore);
        }
    }

    /** YouTube sets these back whenever another page comes to the front, so they are looked at before every picture. */
    private void stayMoving() {
        if (row.getAlpha() != 0f) row.setAlpha(0f);
        int flags = letScroll(SCROLLS_AWAY);
        if (flags != SCROLLS_AWAY) flagsBefore = flags;
    }

    /** Says if the whole row goes away when the page is scrolled. Gives what was set before. */
    private int letScroll(int wanted) {
        if (staysPut) return wanted;
        try {
            ViewGroup.LayoutParams place = container.getLayoutParams();
            if (scrollFlags == null) scrollFlags = place.getClass().getField("a");
            int before = scrollFlags.getInt(place);
            if (before != wanted) {
                scrollFlags.setInt(place, wanted);
                container.requestLayout();
            }
            return before;
        } catch (ReflectiveOperationException e) {
            // The row then simply stays at the top.
            staysPut = true;
            return wanted;
        }
    }

    /** The text on one of YouTube's tabs. */
    private static CharSequence title(Object view) {
        TextView text = text(view);
        return text == null ? null : text.getText();
    }

    /** The first text inside one of YouTube's tabs. */
    private static TextView text(Object view) {
        if (view instanceof TextView) return (TextView) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            TextView found = text(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /** Takes the colours of YouTube's tabs, so both themes look right. */
    private void takeColours(Object view) {
        TextView text = text(view);
        ColorStateList colours = text == null ? null : text.getTextColors();
        dark = colours == null || Color.luminance(colours.getDefaultColor()) > 0.35f;
        bright = dark ? 0xFFF1F1F1 : 0xFF0F0F0F;
        // In white mode all words are black, and only the red line tells which tab is open.
        dim = dark ? 0xFFA6A6A6 : bright;
        words.setDark(dark);
    }

    /** Measures the words first, so that the whole row fits on a narrow phone as well. */
    @Override
    protected void onMeasure(int width, int height) {
        words.fit(MeasureSpec.getSize(width));
        super.onMeasure(width, height);
    }

    /** Places the highlight for the first time when the sizes are known. */
    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (ours) follow();
    }

    /** Moves the highlight to where the page is now and keeps it in view when there are more tabs than room. */
    private void follow() {
        words.place();
        int over = words.getWidth() - getWidth();
        if (over > 0) scrollTo(Math.max(0, Math.min(over, Math.round(words.middle() - getWidth() / 2f))), 0);
    }

    /** The words with the highlight behind them. */
    private final class Words extends LinearLayout {
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix size = new Matrix();
        private LinearGradient light;
        private float left, right;
        private int beside;

        /** Makes the empty line of words. */
        Words(Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setWillNotDraw(false);
            setPaddingRelative(0, 0, Math.round(END * density), 0);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(0.8f * density);
            line.setColor(0xFFE8323C);
        }

        /** Sets the colours of the highlight for the dark or the white theme: soft glass with a red light at its upper left. */
        void setDark(boolean dark) {
            body.setColor(dark ? 0x24FFFFFF : 0x10000000);
            edge.setColor(dark ? 0x17FFFFFF : 0x14000000);
            int red = dark ? 0xFF2850 : 0xFF0033;
            light = new LinearGradient(0.1f, -0.1f, 0.55f, 0.95f, new int[]{0x34000000 | red, 0x18000000 | red, red}, new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP);
            glow.setShader(light);
        }

        /** Puts up "+", one word for each of YouTube's tabs, and "More". */
        void fill(List<?> list) {
            takeColours(list.get(0));
            removeAllViews();
            View plus = new Plus(getContext());
            plus.setOnClickListener(v -> TopSheets.choose(getContext()));
            addView(plus, new LayoutParams(Math.round(PLUS * density), -1));
            for (Object view : list) word(TopTabs.shown(title(view))).setOnClickListener(v -> {
                // The tab that is open below "More" needs no second tap: that would load it again.
                boolean same = more != null && view == tabs.patch_getTabs().get(Math.max(0, tabs.patch_getSelectedTab()));
                closeMore(true);
                if (!same) ((View) view).performClick();
            });
            TextView end = word("More");
            end.setOnClickListener(v -> openMore(true));
            if (Updates.ready(getContext()) != null) {
                // A small red dot: a newer version of the app is ready.
                SpannableString marked = new SpannableString("More •");
                marked.setSpan(new ForegroundColorSpan(0xFFFF0033), 5, 6, 0);
                end.setText(marked);
            }
        }

        /** Adds one word. */
        private TextView word(String text) {
            TextView word = new TextView(getContext());
            word.setText(text);
            word.setTextSize(14f);
            word.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            word.setTextColor(dim);
            word.setSingleLine();
            word.setGravity(Gravity.CENTER);
            addView(word, new LayoutParams(-2, -1));
            return word;
        }

        /** Chooses the room between the words: as in the picture, a little less when that makes all of them fit on a narrow phone. */
        void fit(int width) {
            int count = getChildCount() - 1;
            if (count < 1 || width <= 0) return;
            float text = 0;
            for (int i = 1; i <= count; i++) {
                TextView word = (TextView) getChildAt(i);
                text += word.getPaint().measureText(word.getText().toString());
            }
            float room = (width - (PLUS + END) * density - text) / (2 * count);
            int pixels = Math.round(room < BESIDE_LEAST * density ? BESIDE * density : Math.min(BESIDE * density, room));
            if (pixels == beside && getChildAt(count).getPaddingLeft() == pixels) return;
            beside = pixels;
            for (int i = 1; i <= count; i++) getChildAt(i).setPadding(pixels, 0, pixels, 0);
        }

        /** Works out where the highlight is, between two words while a page is moving, and which word is bright. */
        void place() {
            int now = tab + 1, last = getChildCount() - 2;
            if (now < 1 || now > last) return;
            View from = getChildAt(now);
            boolean turned = row.getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int other = moved > 0 ? now + (turned ? -1 : 1) : now;
            View to = getChildAt(other < 1 || other > last ? now : other);
            float wider = Math.min(WIDER * density, 2 * beside - 4 * density) - beside;
            left = from.getLeft() + (to.getLeft() - from.getLeft()) * moved - wider;
            right = from.getRight() + (to.getRight() - from.getRight()) * moved + wider;
            View open = moved < 0.5f ? from : to;
            if (toMore > 0f) {
                View end = getChildAt(last + 1);
                left += (end.getLeft() - wider - left) * toMore;
                right += (end.getRight() + wider - right) * toMore;
                if (toMore > 0.5f) open = end;
            }
            for (int i = 1; i <= last + 1; i++) {
                TextView word = (TextView) getChildAt(i);
                int colour = word == open ? bright : dim;
                if (word.getCurrentTextColor() != colour) word.setTextColor(colour);
                if (word.isSelected() != (word == open)) word.setSelected(word == open);
            }
            invalidate();
        }

        /** The middle of the highlight. */
        float middle() {
            return (left + right) / 2f;
        }

        /** Draws the highlight behind the words: the glass, the red light on it, and its thin edge. */
        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (right <= left || light == null) return;
            if (!dark) {
                // As wide as the word, a little below it.
                float side = Math.min(WIDER * density, 2 * beside - 4 * density), y = getHeight() / 2f + 11f * density, thick = 1.8f * density;
                canvas.drawRoundRect(left + side, y, right - side, y + thick, thick / 2f, thick / 2f, line);
                return;
            }
            float high = HIGH * density, top = (getHeight() - high) / 2f, half = edge.getStrokeWidth() / 2f, round = high / 2f;
            canvas.save();
            canvas.translate(left, top);
            size.setScale(right - left, high);
            light.setLocalMatrix(size);
            canvas.drawRoundRect(0, 0, right - left, high, round, round, body);
            canvas.drawRoundRect(0, 0, right - left, high, round, round, glow);
            canvas.drawRoundRect(half, half, right - left - half, high - half, round, round, edge);
            canvas.restore();
        }
    }

    /** The "+" in front of the tabs. */
    private final class Plus extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        /** Makes the sign with its name for the screen reader. */
        Plus(Context context) {
            super(context);
            setContentDescription("Choose the tabs");
            paint.setStrokeWidth(1.7f * density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(bright);
        }

        /** Draws the two lines, a little right of the edge of the screen like in the picture. */
        @Override
        protected void onDraw(Canvas canvas) {
            float x = 21f * density, y = getHeight() / 2f, half = 6f * density;
            canvas.drawLine(x - half, y, x + half, y, paint);
            canvas.drawLine(x, y - half, x, y + half, paint);
        }
    }
}
