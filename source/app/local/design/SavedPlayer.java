package app.local.design;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Space;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Plays a saved video or song inside the app, without internet. A video fills the screen and its buttons go away by
 * themselves. A song shows its cover and goes on when this page is closed. The page is dark in both themes, like a cinema.
 */
public final class SavedPlayer extends Screen implements Playback.Watcher, TextureView.SurfaceTextureListener {
    private static final String FILE = "file", ONLY_LOOK = "only_look";
    private static final String PLAY = "yt_fill_experimental_play_black_24", PAUSE = "yt_fill_experimental_pause_black_24";
    private static final int TICK_MS = 250, HIDE_AFTER_MS = 3000, FADE_MS = 180, JUMP_MS = 10000;
    private static final int RED = 0xFFFF0033;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick, hide = () -> showControls(false);
    private Playback playback;
    private SavedFile shown;
    private boolean sound, dragging, told;
    /** For a video: where its pictures go. The app keeps them, so that the picture is still there after a visit to another app. */
    private SurfaceTexture texture;
    private Surface surface;
    private Fit frame;
    private ImageView behind, cover, play, before, next;
    private View shade;
    private FrameLayout controls;
    private LinearLayout page;
    /** What has to stay away from the top of the phone, and from the bottom. */
    private View above, foot;
    private TextView title, channel, time, all, jumped;
    private SeekBar bar;
    private int left, top, right, bottom;

    /** What Android needs to play this file, for a button or a notification. */
    static Intent intent(Context context, Uri file) {
        return new Intent(context, SavedPlayer.class).putExtra(FILE, file.toString())
                // YouTube must not take it for the user leaving the app, or its video would jump into a small window.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
    }

    /** The same for a file that is open already: shows it, but does not start it when it waits. */
    static Intent look(Context context, Uri file) {
        return intent(context, file).putExtra(ONLY_LOOK, true);
    }

    /** Looks for the file, and for the others of the same kind, which are the ones before and after it. */
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        paper = Color.BLACK;
        ink = Color.WHITE;
        grey = 0xFFC4C4C4;
        root.setBackgroundColor(paper);
        showSigns(false);
        Context context = getApplicationContext();
        String wanted = SavedFiles.key(Uri.parse(getIntent().getStringExtra(FILE)));
        // After Android has closed the page it comes back without making noise by itself.
        boolean start = saved == null && !getIntent().getBooleanExtra(ONLY_LOOK, false);
        new Thread(() -> {
            List<SavedFile> files = SavedFiles.all(context), same = new ArrayList<>();
            SavedFile found = null;
            for (SavedFile file : files) if (file.key.equals(wanted)) found = file;
            for (SavedFile file : files) if (found != null && file.isSound() == found.isSound() && (!file.hidden || file == found)) same.add(file);
            int place = same.indexOf(found);
            main.post(() -> {
                if (isDestroyed()) return;
                if (place < 0) FileSheets.tell(this, "This file is no longer on the phone.").setOnDismissListener(closed -> finish());
                else open(same, place, start);
            });
        }, "player").start();
    }

    /** Builds the page and opens the file. */
    private void open(List<SavedFile> files, int place, boolean start) {
        sound = files.get(place).isSound();
        controls = new FrameLayout(this);
        if (sound) buildSong();
        else buildFilm();
        keepClear(left, top, right, bottom);
        Playback.watch(this);
        playback = Playback.open(this, files, place, start);
        if (surface != null) playback.showOn(surface);
        playbackChanged();
        showControls(true);
        main.post(tick);
    }

    /** A video: the film over the whole screen, and above it a shade with the buttons. */
    private void buildFilm() {
        TextureView film = new TextureView(this);
        film.setSurfaceTextureListener(this);
        frame = new Fit(film);
        root.addView(frame);
        shade = new View(this);
        shade.setBackgroundColor(0x80000000);
        root.addView(shade);
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(title = lines(text("", 16, ink, true), 1));
        names.addView(channel = lines(text("", 13, grey, false), 1));
        controls.addView(above = head(names), new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        controls.addView(keys(Color.WHITE, 0x59000000), new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        LinearLayout below = new LinearLayout(this);
        below.setOrientation(LinearLayout.VERTICAL);
        LinearLayout times = times();
        times.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        times.addView(button("yt_outline_experimental_rotate_landscape_black_24", ink, "Turn the picture", this::turn), new LinearLayout.LayoutParams(dp(48), dp(48)));
        below.addView(times);
        below.addView(bar());
        controls.addView(foot = below, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        root.addView(controls);
        jumped = text("", 16, ink, true);
        jumped.setBackground(round(0x99000000, 100));
        jumped.setPadding(dp(18), dp(10), dp(18), dp(10));
        jumped.setAlpha(0);
        root.addView(jumped, new FrameLayout.LayoutParams(-2, -2));
        listenToFingers();
    }

    /** A song: its cover, soft and big behind everything and sharp in the middle, and the buttons below it. */
    private void buildSong() {
        behind = new ImageView(this);
        behind.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(behind);
        shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x59000000, 0x80000000, 0xC7000000}));
        root.addView(shade);
        LinearLayout whole = new LinearLayout(this);
        whole.setOrientation(LinearLayout.VERTICAL);
        whole.addView(head(new Space(this)));
        page = new LinearLayout(this);
        page.setGravity(Gravity.CENTER_VERTICAL);
        cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackgroundColor(0x24FFFFFF);
        cutCorners(cover, 20);
        frame = new Fit(cover);
        frame.setPadding(dp(24), dp(12), dp(24), dp(12));
        page.addView(frame);
        LinearLayout below = new LinearLayout(this);
        below.setOrientation(LinearLayout.VERTICAL);
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(24), dp(8), dp(24), dp(10));
        names.addView(title = lines(text("", 21, ink, true), 2));
        names.addView(channel = lines(text("", 15, grey, false), 1));
        channel.setPadding(0, dp(4), 0, 0);
        below.addView(names);
        below.addView(bar());
        LinearLayout times = times();
        times.addView(new View(this), 1, new LinearLayout.LayoutParams(0, 1, 1));
        times.setPadding(dp(24), 0, dp(24), dp(14));
        below.addView(times);
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(-2, -2);
        middle.gravity = Gravity.CENTER_HORIZONTAL;
        middle.bottomMargin = dp(36);
        below.addView(keys(Color.BLACK, Color.WHITE), middle);
        page.addView(foot = below);
        whole.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));
        controls.addView(above = whole);
        root.addView(controls);
        arrange();
    }

    /** A song on an upright phone has the cover above the buttons, on a lying one beside them. */
    private void arrange() {
        boolean lying = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        page.setOrientation(lying ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        frame.setLayoutParams(lying ? new LinearLayout.LayoutParams(0, -1, 1) : new LinearLayout.LayoutParams(-1, 0, 1));
        foot.setLayoutParams(lying ? new LinearLayout.LayoutParams(0, -2, 1) : new LinearLayout.LayoutParams(-1, -2));
    }

    /** The line at the top: back, the names, and the button for more. */
    private LinearLayout head(View middle) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(button("yt_outline_experimental_arrow_left_black_24", ink, "Back", this::finish), new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout.LayoutParams between = new LinearLayout.LayoutParams(0, -2, 1);
        between.setMargins(dp(8), 0, dp(8), 0);
        head.addView(middle, between);
        head.addView(button("yt_outline_experimental_overflow_vertical_black_24", ink, "More", () -> FileSheets.more(this, playback.file())), new LinearLayout.LayoutParams(dp(48), dp(48)));
        return head;
    }

    /** The five buttons: the one before, ten seconds back, play, ten seconds on, the next one. */
    private LinearLayout keys(int sign, int fill) {
        LinearLayout keys = new LinearLayout(this);
        keys.setGravity(Gravity.CENTER);
        keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        before = key(keys, "yt_fill_experimental_skip_previous_black_24", "Previous", () -> playback.step(-1));
        key(keys, "yt_outline_experimental_skip10_back_black_24", "Ten seconds back", () -> jump(-JUMP_MS));
        play = button(PAUSE, sign, "Pause", () -> playback.toggle());
        // A bigger sign than on the other buttons.
        play.setScaleType(ImageView.ScaleType.FIT_CENTER);
        play.setPadding(dp(20), dp(20), dp(20), dp(20));
        play.setBackground(press(round(fill, 100), 100));
        LinearLayout.LayoutParams big = new LinearLayout.LayoutParams(dp(72), dp(72));
        big.setMargins(dp(12), 0, dp(12), 0);
        keys.addView(play, big);
        key(keys, "yt_outline_experimental_skip10_forward_black_24", "Ten seconds on", () -> jump(JUMP_MS));
        next = key(keys, "yt_fill_experimental_skip_next_black_24", "Next", () -> playback.step(1));
        return keys;
    }

    /** Adds one of the smaller buttons. */
    private ImageView key(LinearLayout keys, String icon, String says, Runnable action) {
        ImageView key = button(icon, ink, says, () -> {
            action.run();
            showControls(true);
        });
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(dp(52), dp(52));
        place.setMargins(dp(3), 0, dp(3), 0);
        keys.addView(key, place);
        return key;
    }

    /** The place and the length, as numbers. */
    private LinearLayout times() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setPadding(dp(16), 0, dp(4), 0);
        row.addView(time = text("0:00", 13, ink, true));
        row.addView(all = text("", 13, grey, false));
        return row;
    }

    /** The red line that can be pulled. */
    private SeekBar bar() {
        bar = new SeekBar(this);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LayerDrawable line = new LayerDrawable(new Drawable[]{round(0x52FFFFFF, 4), new ClipDrawable(round(RED, 4), Gravity.START, ClipDrawable.HORIZONTAL)});
        line.setId(0, android.R.id.background);
        line.setId(1, android.R.id.progress);
        bar.setProgressDrawable(line);
        bar.setMinHeight(dp(4));
        bar.setMaxHeight(dp(4));
        GradientDrawable knob = round(RED, 100);
        knob.setSize(dp(16), dp(16));
        bar.setThumb(knob);
        bar.setSplitTrack(false);
        bar.setPadding(dp(20), dp(12), dp(20), dp(12));
        bar.setThumbOffset(dp(8));
        bar.setContentDescription("Place in the file");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            /** The finger moves the line: a video shows the nearest picture at once. */
            @Override public void onProgressChanged(SeekBar bar, int place, boolean byHand) {
                if (!byHand) return;
                time.setText(SavedFile.time(place));
                if (!dragging || !sound) playback.seek(place, !dragging);
            }

            /** The finger is on the line. */
            @Override public void onStartTrackingTouch(SeekBar bar) {
                dragging = true;
                main.removeCallbacks(hide);
            }

            /** The finger is gone: now exactly to this place. */
            @Override public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                playback.seek(bar.getProgress(), true);
                showControls(true);
            }
        });
        return bar;
    }

    /** For a video: one tap shows or hides the buttons, two taps at a side jump ten seconds. */
    private void listenToFingers() {
        GestureDetector fingers = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            /** Without this nothing else is heard. */
            @Override public boolean onDown(MotionEvent touch) {
                return true;
            }

            /** One tap. */
            @Override public boolean onSingleTapConfirmed(MotionEvent touch) {
                showControls(controls.getVisibility() != View.VISIBLE || controls.getAlpha() < 0.5f);
                return true;
            }

            /** Two taps: left goes back, right goes on, in the middle it pauses. */
            @Override public boolean onDoubleTap(MotionEvent touch) {
                float part = touch.getX() / root.getWidth();
                if (part > 0.35f && part < 0.65f) playback.toggle();
                else tellJump(part > 0.5f);
                return true;
            }
        });
        root.setOnTouchListener((view, touch) -> fingers.onTouchEvent(touch));
    }

    /** Jumps after two taps, and says so for a moment at that side of the video. */
    private void tellJump(boolean on) {
        jump(on ? JUMP_MS : -JUMP_MS);
        jumped.setText(on ? "+10 s" : "−10 s");
        FrameLayout.LayoutParams place = (FrameLayout.LayoutParams) jumped.getLayoutParams();
        place.gravity = Gravity.CENTER_VERTICAL | (on ? Gravity.RIGHT : Gravity.LEFT);
        place.setMargins(root.getWidth() / 8, 0, root.getWidth() / 8, 0);
        jumped.setLayoutParams(place);
        jumped.animate().cancel();
        jumped.setAlpha(1);
        jumped.animate().alpha(0).setStartDelay(450).setDuration(FADE_MS);
    }

    /** Goes some seconds back or on. */
    private void jump(int by) {
        playback.seek(playback.position() + by, true);
        tick();
    }

    /** Turns the page to lying or upright, also when the phone does not turn by itself. */
    private void turn() {
        boolean lying = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        setRequestedOrientation(lying ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        showControls(true);
    }

    /** Shows or hides the buttons of a video, and with them the bars of the phone. While it plays they go by themselves. */
    private void showControls(boolean show) {
        if (sound || playback == null) return;
        main.removeCallbacks(hide);
        for (View view : new View[]{shade, controls}) {
            view.animate().cancel();
            if (show) view.setVisibility(View.VISIBLE);
            view.animate().alpha(show ? 1 : 0).setStartDelay(0).setDuration(FADE_MS).withEndAction(show ? null : () -> view.setVisibility(View.GONE));
        }
        showBars(show);
        // Somebody who lets the phone read the screen needs the time to find the buttons.
        boolean reader = getSystemService(AccessibilityManager.class).isTouchExplorationEnabled();
        if (show && playback.isWanted() && !dragging && !reader) main.postDelayed(hide, HIDE_AFTER_MS);
    }

    /** Something has changed in the player: another file, play, pause, the end. */
    @Override public void playbackChanged() {
        if (playback == null || isFinishing()) return;
        if (Playback.now() != playback) {
            // It was ended in the notification, or the file was deleted.
            finish();
            return;
        }
        if (playback.file() != shown) show(playback.file());
        boolean playing = playback.isWanted();
        play.setImageDrawable(icon(this, playing ? PAUSE : PLAY, sound ? Color.BLACK : Color.WHITE));
        play.setContentDescription(playing ? "Pause" : "Play");
        next.setAlpha(playback.hasNext() ? 1 : 0.35f);
        next.setEnabled(playback.hasNext());
        root.setKeepScreenOn(playing && !sound);
        if (!sound && playback.shape() > 0) frame.shape(playback.shape());
        if (!playing || controls.getVisibility() == View.VISIBLE) showControls(true);
        if (playback.isBroken() && !told) {
            told = true;
            FileSheets.tell(this, playback.isGone() ? "This file is no longer on the phone. To take it out of the list, tap the three dots, then \"Delete from the phone\"."
                    : "The phone cannot play this file here. You can try another app: tap the three dots, then \"Open in another app\".");
        }
        tick();
    }

    /** Shows the names and the picture of a file. */
    private void show(SavedFile file) {
        shown = file;
        told = false;
        title.setText(file.title);
        channel.setText(file.channel);
        channel.setVisibility(file.channel.isEmpty() ? View.GONE : View.VISIBLE);
        if (!sound) return;
        Pictures.get(this, file, 1280, picture -> {
            if (shown != file || isDestroyed()) return;
            cover.setImageBitmap(picture);
            behind.setImageBitmap(picture == null ? null : Pictures.frosted(picture));
            frame.shape(picture == null ? 16 / 9f : picture.getWidth() / (float) picture.getHeight());
        });
    }

    /** A few times in a second: moves the red line on. */
    private void tick() {
        main.removeCallbacks(tick);
        if (playback == null || Playback.now() != playback) return;
        main.postDelayed(tick, TICK_MS);
        if (dragging) return;
        int length = playback.length(), place = Math.min(playback.position(), length);
        bar.setMax(length);
        bar.setKeyProgressIncrement(JUMP_MS);
        bar.setProgress(place);
        time.setText(SavedFile.time(place));
        all.setText(sound ? SavedFile.time(length) : "  /  " + SavedFile.time(length));
    }

    /** The buttons stay away from the edges that Android uses. A film and the soft cover go to all edges. */
    @Override void keepClear(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        if (above == null) return;
        above.setPadding(left + dp(4), top + dp(4), right + dp(4), sound ? bottom : 0);
        // The big buttons of a film stay exactly in its middle.
        if (!sound) foot.setPadding(left, 0, right, bottom + dp(10));
    }

    /** The page was turned. */
    @Override public void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        if (sound && page != null) arrange();
    }

    /** A file was changed in a sheet. The player shows it by itself, only a deleted one ends the page. */
    @Override void changed(SavedFile file) {
        if (file == null) finish();
    }

    /** Another file is wanted, from a notification, while this page is open. */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        recreate();
    }

    /** Back to the page: the red line moves again. */
    @Override protected void onStart() {
        super.onStart();
        if (playback != null) {
            tick();
            showControls(true);
        }
    }

    /** The page is no longer seen: a video waits, a song goes on. */
    @Override protected void onStop() {
        main.removeCallbacks(tick);
        main.removeCallbacks(hide);
        if (!sound && playback != null && Playback.now() == playback && !isChangingConfigurations()) playback.pause();
        super.onStop();
    }

    /** The page is over: a video is over too. */
    @Override protected void onDestroy() {
        Playback.unwatch(this);
        if (!sound && playback != null && Playback.now() == playback) {
            playback.showOn(null);
            if (isFinishing()) Playback.close();
        }
        if (surface != null) surface.release();
        if (texture != null) texture.release();
        super.onDestroy();
    }

    /** The place for the pictures of the video is there. After a visit to another app the old place is put back. */
    @Override public void onSurfaceTextureAvailable(SurfaceTexture there, int width, int height) {
        if (texture != null) {
            ((TextureView) frame.getChildAt(0)).setSurfaceTexture(texture);
            return;
        }
        texture = there;
        surface = new Surface(there);
        if (playback != null) playback.showOn(surface);
    }

    /** Android wants to throw the place away. The page keeps it until it is over itself. */
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture gone) {
        return gone != texture;
    }

    /** The size of the place has changed. The film is always as sharp as it is. */
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture there, int width, int height) {
    }

    /** A new picture of the film is shown. */
    @Override public void onSurfaceTextureUpdated(SurfaceTexture there) {
    }

    /** Gives the one thing in it the biggest place in the middle that has its shape. */
    private static final class Fit extends FrameLayout {
        private float shape = 16 / 9f;

        /** Takes the film or the cover. */
        Fit(View inside) {
            super(inside.getContext());
            addView(inside);
        }

        /** Changes the shape, which is the width divided by the height. */
        void shape(float shape) {
            if (this.shape == shape) return;
            this.shape = shape;
            requestLayout();
        }

        /** Measures how big it can be. */
        @Override protected void onMeasure(int wide, int high) {
            setMeasuredDimension(MeasureSpec.getSize(wide), MeasureSpec.getSize(high));
            int room = getMeasuredWidth() - getPaddingLeft() - getPaddingRight(), tall = getMeasuredHeight() - getPaddingTop() - getPaddingBottom();
            int width = Math.max(0, Math.min(room, Math.round(tall * shape))), height = Math.round(width / shape);
            getChildAt(0).measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }

        /** Puts it into the middle. */
        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            View inside = getChildAt(0);
            int x = (right - left - inside.getMeasuredWidth()) / 2, y = (bottom - top - inside.getMeasuredHeight()) / 2;
            inside.layout(x, y, x + inside.getMeasuredWidth(), y + inside.getMeasuredHeight());
        }
    }
}
