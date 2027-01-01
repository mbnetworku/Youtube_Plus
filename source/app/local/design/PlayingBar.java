package app.local.design;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The song that is open, in a small frosted bar below the list of downloads. A tap shows it big, and it can be stopped here. */
final class PlayingBar extends LinearLayout {
    private final Screen screen;
    private final ImageView picture, play;
    private final TextView title, channel;
    private final ProgressLine line;
    private SavedFile shown;
    private Boolean playing;

    /** Makes the bar. It is only seen when there is a song. */
    PlayingBar(Screen screen) {
        super(screen);
        this.screen = screen;
        setOrientation(VERTICAL);
        setVisibility(GONE);
        GradientDrawable glass = screen.round(screen.dark ? 0xF2262626 : 0xF5FFFFFF, 20);
        glass.setStroke(screen.dp(1), screen.ink & 0xFFFFFF | 0x1F000000);
        setBackground(screen.press(glass, 20));
        setElevation(screen.dp(8));
        setPadding(screen.dp(10), screen.dp(8), screen.dp(4), 0);
        LinearLayout row = new LinearLayout(screen);
        row.setGravity(Gravity.CENTER_VERTICAL);
        picture = new ImageView(screen);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setBackgroundColor(screen.soft);
        Screen.cutCorners(picture, 10);
        row.addView(picture, new LayoutParams(screen.dp(64), screen.dp(40)));
        LinearLayout words = new LinearLayout(screen);
        words.setOrientation(VERTICAL);
        words.addView(title = Screen.lines(screen.text("", 14, screen.ink, true), 1));
        words.addView(channel = Screen.lines(screen.text("", 12, screen.grey, false), 1));
        LayoutParams beside = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        beside.setMarginStart(screen.dp(12));
        row.addView(words, beside);
        play = screen.button("yt_fill_experimental_pause_black_24", screen.ink, "Pause", () -> {
            if (Playback.now() != null) Playback.now().toggle();
            look();
        });
        row.addView(play, new LayoutParams(screen.dp(48), screen.dp(48)));
        row.addView(screen.button("yt_outline_experimental_x_black_24", screen.ink, "Stop", () -> {
            Playback.close();
            look();
        }), new LayoutParams(screen.dp(48), screen.dp(48)));
        addView(row);
        line = new ProgressLine(screen);
        LayoutParams below = new LayoutParams(LayoutParams.MATCH_PARENT, screen.dp(3));
        below.setMargins(screen.dp(4), screen.dp(6), screen.dp(10), screen.dp(7));
        addView(line, below);
        setOnClickListener(view -> screen.startActivity(SavedPlayer.look(screen, shown.uri)));
    }

    /** Brings the bar up to date. The page calls it a few times in a second. */
    void look() {
        Playback now = Playback.now();
        boolean there = now != null && now.isSound();
        setVisibility(there ? VISIBLE : GONE);
        if (!there) return;
        float part = now.position() / (float) Math.max(1, now.length());
        if (now.file() != shown) {
            shown = now.file();
            title.setText(shown.title);
            channel.setText(shown.channel);
            channel.setVisibility(shown.channel.isEmpty() ? GONE : VISIBLE);
            Pictures.show(picture, shown);
            line.start(part);
        }
        if (playing == null || playing != now.isWanted()) {
            playing = now.isWanted();
            play.setImageDrawable(Screen.icon(screen, playing ? "yt_fill_experimental_pause_black_24" : "yt_fill_experimental_play_black_24", screen.ink));
            play.setContentDescription(playing ? "Pause" : "Play");
        }
        line.fill(part);
    }
}
