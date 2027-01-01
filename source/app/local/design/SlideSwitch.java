package app.local.design;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

import app.morphe.extension.shared.theme.ThemeUtils;

/** Two or more names side by side in a round track, like "Video | MP3". One highlight slides to the chosen one in a single movement. */
final class SlideSwitch extends LinearLayout {
    private static final int SLIDE_MS = 240;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int gap;
    private int chosen;
    /** Where the highlight is: 0 on the first name, 1 on the second, and so on. */
    private float at;
    private ValueAnimator slide;

    /** Makes the switch. "listener" hears the number of the name that is chosen, the first one is 0. */
    SlideSwitch(Context context, int chosen, IntConsumer listener, String... names) {
        super(context);
        gap = Screen.dp(context, 4);
        setPadding(gap, gap, gap, gap);
        setWillNotDraw(false);
        for (int i = 0; i < names.length; i++) {
            int number = i;
            TextView name = new TextView(context);
            name.setText(names[i]);
            name.setTextSize(15);
            name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            name.setGravity(Gravity.CENTER);
            name.setSingleLine();
            name.setOnClickListener(view -> {
                if (number == this.chosen) return;
                slideTo(number);
                listener.accept(number);
            });
            addView(name, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        }
        mark(chosen);
        moveTo(chosen);
    }

    /** Notes the chosen name, also for people who let the phone read the screen to them. */
    private void mark(int number) {
        chosen = number;
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).setSelected(i == number);
    }

    /** Lets the highlight slide to a name. */
    private void slideTo(int number) {
        mark(number);
        if (slide != null) slide.cancel();
        slide = ValueAnimator.ofFloat(at, number).setDuration(SLIDE_MS);
        slide.setInterpolator(new PathInterpolator(0.2f, 0, 0, 1));
        slide.addUpdateListener(step -> moveTo((Float) step.getAnimatedValue()));
        slide.start();
    }

    /** Puts the highlight to a place between the names. The letters take the colour that fits to what is behind them. */
    private void moveTo(float place) {
        at = place;
        ArgbEvaluator mix = new ArgbEvaluator();
        int on = ThemeUtils.getOkButtonTextColor(), off = ThemeUtils.getDialogTextColor();
        for (int i = 0; i < getChildCount(); i++) ((TextView) getChildAt(i)).setTextColor((Integer) mix.evaluate(Math.min(1, Math.abs(place - i)), on, off));
        invalidate();
    }

    /** Draws the track and the highlight behind the names. */
    @Override protected void onDraw(Canvas canvas) {
        float round = getHeight() / 2f;
        paint.setColor(ThemeUtils.getDialogTextColor());
        paint.setAlpha(24);
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), round, round, paint);
        // In languages that are written from the right the first name is on the right side.
        int before = Math.min((int) at, getChildCount() - 1);
        View name = getChildAt(before), next = getChildAt(Math.min(before + 1, getChildCount() - 1));
        float left = name.getLeft() + (at - before) * (next.getLeft() - name.getLeft());
        paint.setColor(ThemeUtils.getOkButtonBackgroundColor());
        canvas.drawRoundRect(left, gap, left + name.getWidth(), getHeight() - gap, round, round, paint);
    }
}
