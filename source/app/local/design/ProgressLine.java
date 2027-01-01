package app.local.design;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import app.morphe.extension.shared.theme.ThemeUtils;

/** A line with round ends that fills from the left, in the red of YouTube's time bar. It grows smoothly. */
final class ProgressLine extends View {
    private static final int RED = 0xFFFF0033;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float part;
    private float shown;

    /** Makes an empty line. */
    ProgressLine(Context context) {
        super(context);
    }

    /** Shows this part at once, without growing to it. */
    void start(float part) {
        shown = part;
        fill(part);
    }

    /** Fills the line up to this part, from 0 to 1. */
    void fill(float part) {
        this.part = Math.max(0, Math.min(1, part));
        invalidate();
    }

    /** Draws the line, a little nearer to the wanted length each time. */
    @Override protected void onDraw(Canvas canvas) {
        boolean near = Math.abs(part - shown) < 0.002f;
        shown = near ? part : shown + (part - shown) * 0.15f;
        float round = getHeight() / 2f;
        paint.setColor(ThemeUtils.getDialogTextColor());
        paint.setAlpha(36);
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), round, round, paint);
        paint.setColor(RED);
        if (shown > 0) canvas.drawRoundRect(0, 0, Math.max(getHeight(), getWidth() * shown), getHeight(), round, round, paint);
        if (!near) postInvalidateOnAnimation();
    }
}
