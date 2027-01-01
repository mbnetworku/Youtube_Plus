package app.local.design;

import android.graphics.Color;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** One saved file in the list: its picture with the length, its title, the channel, the facts, and the button for more. */
final class FileRow extends LinearLayout {
    private static final int RED = 0xFFFF0033;

    private final Screen screen;
    private final ImageView picture, more, sign;
    private final TextView time, title, channel, facts;

    /** Makes an empty row. The list uses the same rows again and again. */
    FileRow(Screen screen) {
        super(screen);
        this.screen = screen;
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(screen.dp(16), screen.dp(8), screen.dp(4), screen.dp(8));
        setBackground(screen.press(null, 0));
        FrameLayout frame = new FrameLayout(screen);
        frame.setBackgroundColor(screen.soft);
        Screen.cutCorners(frame, 12);
        // Seen when a file has no picture of its own.
        sign = new ImageView(screen);
        sign.setScaleType(ImageView.ScaleType.CENTER);
        frame.addView(sign, match());
        picture = new ImageView(screen);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(picture, match());
        time = screen.text("", 12, Color.WHITE, true);
        time.setBackground(screen.round(0xB3000000, 6));
        time.setPadding(screen.dp(5), screen.dp(1), screen.dp(5), screen.dp(1));
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        corner.setMargins(0, 0, screen.dp(6), screen.dp(6));
        frame.addView(time, corner);
        addView(frame, new LayoutParams(screen.dp(148), screen.dp(83)));
        LinearLayout words = new LinearLayout(screen);
        words.setOrientation(VERTICAL);
        words.addView(title = Screen.lines(screen.text("", 15, screen.ink, true), 2));
        words.addView(channel = Screen.lines(screen.text("", 13, screen.grey, false), 1));
        words.addView(facts = Screen.lines(screen.text("", 13, screen.grey, false), 2));
        channel.setPadding(0, screen.dp(3), 0, 0);
        LayoutParams beside = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        beside.setMarginStart(screen.dp(12));
        addView(words, beside);
        more = screen.button("yt_outline_experimental_overflow_vertical_black_24", screen.ink, "More", () -> {
        });
        addView(more, new LayoutParams(screen.dp(44), screen.dp(48)));
    }

    /** Fills the whole picture frame. */
    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /** Shows this file with a circle for choosing it. The list itself hears the tap. */
    void choose(SavedFile file, boolean chosen) {
        show(file, null);
        more.setImageDrawable(Screen.icon(screen, chosen ? "yt_fill_experimental_check_circle_black_24" : "yt_outline_experimental_circle_black_24", chosen ? RED : screen.grey));
        more.setOnClickListener(null);
        more.setClickable(false);
        setBackground(screen.press(chosen ? screen.round(screen.soft, 0) : null, 0));
        setContentDescription((chosen ? "Chosen, " : "Not chosen, ") + getContentDescription());
    }

    /** Shows this file in the row. */
    void show(SavedFile file, Runnable openMore) {
        more.setImageDrawable(Screen.icon(screen, "yt_outline_experimental_overflow_vertical_black_24", screen.ink));
        setBackground(screen.press(null, 0));
        sign.setImageDrawable(Screen.icon(screen, file.isSound() ? "yt_outline_music_black_24" : "yt_outline_experimental_video_black_24", screen.grey));
        Pictures.show(picture, file);
        time.setText(SavedFile.time(file.length));
        time.setVisibility(file.length > 0 ? VISIBLE : GONE);
        title.setText(file.title);
        channel.setText(file.channel);
        channel.setVisibility(file.channel.isEmpty() ? GONE : VISIBLE);
        long now = System.currentTimeMillis();
        CharSequence when = now - file.date < DateUtils.MINUTE_IN_MILLIS ? "Just now" : DateUtils.getRelativeTimeSpanString(file.date, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_ALL);
        facts.setText(file.shortFacts() + " · " + when);
        if (openMore != null) more.setOnClickListener(view -> openMore.run());
        setContentDescription(file.title + ", " + file.channel + ", " + facts.getText());
    }
}
