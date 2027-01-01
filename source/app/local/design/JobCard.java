package app.local.design;

import android.graphics.Color;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.patches.SaveJob;

/** One download that is going on, or that did not work: its picture with the size or "MP3", its title, how far it is, and a button to stop it. */
final class JobCard extends FrameLayout {
    private final Screen screen;
    private final LinearLayout card;
    private final ImageView picture, end;
    private final TextView title, words, again, kind;
    private final ProgressLine line;
    private SaveJob job;

    /** Makes an empty card. */
    JobCard(Screen screen) {
        super(screen);
        this.screen = screen;
        setPadding(screen.dp(12), screen.dp(4), screen.dp(12), screen.dp(8));
        card = new LinearLayout(screen);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(screen.dp(12), screen.dp(12), screen.dp(4), screen.dp(14));
        card.setBackground(screen.round(screen.soft, 18));
        addView(card);

        LinearLayout top = new LinearLayout(screen);
        top.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout frame = new FrameLayout(screen);
        frame.setBackgroundColor(screen.ink & 0xFFFFFF | 0x18000000);
        Screen.cutCorners(frame, 10);
        picture = new ImageView(screen);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(picture);
        kind = screen.text("", 11, Color.WHITE, true);
        kind.setBackground(screen.round(0xB3000000, 6));
        kind.setPadding(screen.dp(5), screen.dp(1), screen.dp(5), screen.dp(1));
        LayoutParams corner = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        corner.setMargins(0, 0, screen.dp(5), screen.dp(5));
        frame.addView(kind, corner);
        top.addView(frame, new LinearLayout.LayoutParams(screen.dp(104), screen.dp(58)));
        LinearLayout texts = new LinearLayout(screen);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(title = Screen.lines(screen.text("", 14, screen.ink, true), 2));
        texts.addView(words = screen.text("", 13, screen.grey, false));
        words.setPadding(0, screen.dp(3), 0, 0);
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        beside.setMarginStart(screen.dp(12));
        top.addView(texts, beside);
        end = screen.button("yt_outline_experimental_x_black_24", screen.ink, "Stop", () -> {
        });
        top.addView(end, new LinearLayout.LayoutParams(screen.dp(48), screen.dp(48)));
        card.addView(top);

        line = new ProgressLine(screen);
        LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(-1, screen.dp(5));
        below.setMargins(0, screen.dp(12), screen.dp(8), 0);
        card.addView(line, below);
        again = screen.text("Try again", 14, screen.paper, true);
        again.setBackground(screen.press(screen.round(screen.ink, 100), 100));
        again.setPadding(screen.dp(18), screen.dp(9), screen.dp(18), screen.dp(9));
        LinearLayout.LayoutParams button = new LinearLayout.LayoutParams(-2, -2);
        button.topMargin = screen.dp(10);
        card.addView(again, button);
    }

    /** Shows this download in the card. */
    void show(SaveJob job, Runnable tryAgain, Runnable takeAway) {
        boolean other = this.job != job;
        this.job = job;
        title.setText(job.title);
        kind.setText(job.kind());
        again.setOnClickListener(view -> tryAgain.run());
        end.setOnClickListener(view -> {
            if (job.isRunning()) job.stop();
            takeAway.run();
        });
        if (other) line.start(job.part());
        look();
    }

    /** Brings the card up to date. The page calls it a few times in a second. */
    void look() {
        if (job == null) return;
        boolean bad = job.step() == SaveJob.Step.FAILED;
        words.setText(bad ? job.problem() : DownloadService.shortWords(job));
        line.setVisibility(bad ? GONE : VISIBLE);
        again.setVisibility(bad ? VISIBLE : GONE);
        end.setContentDescription(bad ? "Take it out of the list" : "Stop");
        line.fill(job.part());
        byte[] there = job.picture();
        if (there != null) Pictures.show(picture, "job " + job.videoId, there);
        else if (picture.getTag() != null && !("job " + job.videoId).equals(picture.getTag())) {
            picture.setTag(null);
            picture.setImageDrawable(null);
        }
    }
}
