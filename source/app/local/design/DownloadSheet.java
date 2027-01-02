package app.local.design;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.patches.SaveJob;
import app.morphe.extension.shared.patches.SaveOffer;
import app.morphe.extension.shared.theme.ThemeUtils;
import app.morphe.extension.shared.ui.ChoiceGroup;
import app.morphe.extension.shared.ui.CustomDialog;
import app.morphe.extension.shared.ui.SheetBottomDialog;

/**
 * The glass sheet that opens when Download is tapped. First it lets the user choose: video or MP3, and the size.
 * Then it shows how far the download is, and at the end it opens the file. It needs no account.
 */
public final class DownloadSheet {
    /** Our own small settings: what was chosen last time. */
    private static final String SOUND_SIDE = "download_mp3", HEIGHT = "download_height", STRENGTH = "download_strength", ASKED = "asked_notifications";
    private static final int USUAL_HEIGHT = 720, USUAL_STRENGTH = 192;
    private static final int LOOK_EVERY_MS = 250;

    private final Activity activity;
    private final String videoId;
    private final SharedPreferences own;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final TextView title;
    /** Everything below the title. Each step of the download fills it anew. */
    private final LinearLayout body;
    private final SheetBottomDialog.SlideDialog window;
    private boolean opened;
    private SaveOffer offer;
    private LinearLayout lines;
    private SizeChips sizes;
    private boolean soundSide;
    private int language;

    /**
     * Called by the app for every tap on Download: under a video, in Shorts, and in the menu of a video.
     * "shown" gets the window, so that the app can close it when the video becomes a small window.
     */
    public static void open(String videoId, Consumer<SheetBottomDialog.SlideDialog> shown) {
        new Handler(Looper.getMainLooper()).post(() -> open(Utils.getActivity(), videoId, shown));
    }

    /** The same on any screen of the app. */
    static void open(Activity activity, String videoId, Consumer<SheetBottomDialog.SlideDialog> shown) {
        try {
            DownloadSheet sheet = new DownloadSheet(activity, videoId);
            sheet.window.show();
            sheet.opened = true;
            if (shown != null) shown.accept(sheet.window);
        } catch (Throwable t) {
            Log.e(Setup.TAG, "could not open the download sheet", t);
        }
    }

    /** Builds the sheet. A download of the same video that is still going on, or whose file is still there, is shown at once. */
    private DownloadSheet(Activity activity, String videoId) {
        this.activity = activity;
        this.videoId = videoId;
        own = activity.getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
        LinearLayout sheet = SheetBottomDialog.createMainLayout(activity);
        title = SheetBottomDialog.createTitle(activity, "Download");
        title.setTextSize(15);
        title.setSingleLine();
        title.setPadding(dp(18), title.getPaddingTop(), dp(18), title.getPaddingBottom());
        title.setEllipsize(TextUtils.TruncateAt.END);
        sheet.addView(title);
        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), 0, dp(14), dp(14));
        sheet.addView(body, new LinearLayout.LayoutParams(-1, -2));
        window = SheetBottomDialog.createSlideDialog(activity, sheet);
        SaveJob job = DownloadService.job(videoId);
        boolean there = job != null && job.step() == SaveJob.Step.DONE && SavedFiles.find(activity, job.file()) != null;
        if (there || job != null && job.isRunning()) follow(job);
        else ask();
    }

    /** True when the user has closed the sheet. */
    private boolean isGone() {
        return opened && !window.isShowing();
    }

    /** Turns a size in dp into pixels. */
    private int dp(float size) {
        return Math.round(size * activity.getResources().getDisplayMetrics().density);
    }

    /** Adds a line of grey text in the middle of the sheet. */
    private TextView addText(CharSequence text, float size, int space) {
        TextView line = CustomDialog.createSecondaryText(activity, text, size);
        line.setGravity(Gravity.CENTER);
        line.setPadding(0, dp(space), 0, dp(space));
        body.addView(line, new LinearLayout.LayoutParams(-1, -2));
        return line;
    }

    /** Adds one or two buttons at the bottom of the sheet. The last one is the important one. */
    private void addButtons(Button... buttons) {
        body.addView(CustomDialog.createButtonRow(activity, buttons));
    }

    /** Asks YouTube what can be saved. That takes a few seconds, so a circle turns until then. */
    private void ask() {
        body.removeAllViews();
        ProgressBar circle = new ProgressBar(activity);
        circle.setIndeterminateTintList(ColorStateList.valueOf(ThemeUtils.getDialogTextColor()));
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(dp(36), dp(36));
        place.gravity = Gravity.CENTER_HORIZONTAL;
        place.topMargin = dp(8);
        body.addView(circle, place);
        addText("Looking for the sizes", 14, 16);
        new Thread(() -> {
            SaveOffer answer = null;
            try {
                answer = SaveOffer.ask(videoId);
            } catch (Throwable t) {
                Log.e(Setup.TAG, "could not ask for the sizes of " + videoId, t);
            }
            SaveOffer given = answer;
            main.post(() -> {
                if (isGone()) return;
                offer = given;
                if (given == null) showProblem(Utils.isNetworkConnected() ? "The sizes did not come. Try again in a moment. Live videos and films cannot be saved." : "There is no internet.");
                else choose();
            });
        }, "download sizes").start();
    }

    /** Says what went wrong, with a button to try again. */
    private void showProblem(String words) {
        body.removeAllViews();
        addText(words, 15, 12);
        addButtons(CustomDialog.createButton(activity, "Close", window::dismiss), CustomDialog.createAccentButton(activity, "Try again", this::ask));
    }

    /** Shows the switch between video and MP3, the list of sizes, and the button. */
    private void choose() {
        body.removeAllViews();
        title.setText(offer.title);
        soundSide = offer.videos.isEmpty() || own.getBoolean(SOUND_SIDE, false) && !offer.sounds.isEmpty();
        if (!offer.videos.isEmpty() && !offer.sounds.isEmpty()) {
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, dp(38));
            place.bottomMargin = dp(6);
            body.addView(new SlideSwitch(activity, soundSide ? 1 : 0, number -> {
                soundSide = number == 1;
                fillLines();
            }, "Video", "MP3"), place);
        }
        lines = new LinearLayout(activity);
        lines.setOrientation(LinearLayout.VERTICAL);
        SheetBottomDialog.addScrollableContent(body, lines);
        fillLines();
        addButtons(CustomDialog.createAccentButton(activity, "Download", this::start));
        addText("Only save what you are allowed to keep.", 11, 4);
    }

    /** Fills the list with the sizes of the video or of the MP3, and with the languages when there are several. */
    private void fillLines() {
        lines.removeAllViews();
        List<SaveOffer.Choice> choices = soundSide ? offer.sounds : offer.videos;
        sizes = new SizeChips(activity, choices, lastTime(choices));
        lines.addView(sizes);
        if (offer.languages.size() < 2) return;
        // One small line. The whole list of languages only comes after a tap on it.
        TextView line = CustomDialog.createSecondaryText(activity, "Sound: " + offer.languages.get(language) + "  ›", 13);
        line.setGravity(Gravity.CENTER);
        line.setPadding(0, dp(12), 0, dp(6));
        line.setOnClickListener(view -> chooseLanguage());
        lines.addView(line);
    }

    /** Shows the languages of the sound in place of the sizes. After a tap on one the sizes come back. */
    private void chooseLanguage() {
        SaveOffer.Choice size = sizes.chosen();
        lines.removeAllViews();
        ChoiceGroup<Integer> languages = ChoiceGroup.list(activity, number -> {
            language = number;
            fillLines();
            sizes.choose(size);
        });
        List<Integer> numbers = new ArrayList<>();
        for (int i = 0; i < offer.languages.size(); i++) numbers.add(i);
        languages.setOptions(numbers, number -> offer.languages.get(number));
        languages.setChecked(language);
        lines.addView(languages.getView());
    }

    /** The size that was taken last time, or the next smaller one when this video does not have it. */
    private SaveOffer.Choice lastTime(List<SaveOffer.Choice> choices) {
        int wanted = soundSide ? own.getInt(STRENGTH, USUAL_STRENGTH) : own.getInt(HEIGHT, USUAL_HEIGHT);
        for (SaveOffer.Choice choice : choices) if (choice.size <= wanted) return choice;
        return choices.get(choices.size() - 1);
    }

    /** The Download button: remembers the choice and starts. */
    private void start() {
        SaveOffer.Choice choice = sizes.chosen();
        if (choice == null) return;
        own.edit().putBoolean(SOUND_SIDE, soundSide).putInt(soundSide ? STRENGTH : HEIGHT, choice.size).apply();
        askForNotifications();
        SaveJob job = new SaveJob(offer, choice, language);
        DownloadService.add(activity, job);
        follow(job);
    }

    /** Newer Androids only show how far a download is when the user allows notifications. Asks for that once. */
    private void askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || own.getBoolean(ASKED, false)) return;
        if (activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        own.edit().putBoolean(ASKED, true).apply();
        activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
    }

    /** Shows how far a download is, and its end. */
    private void follow(SaveJob job) {
        body.removeAllViews();
        title.setText(job.title);
        TextView words = addText("", 13, 4);
        ProgressLine line = new ProgressLine(activity);
        body.addView(line, new LinearLayout.LayoutParams(-1, dp(6)));
        // "Hide" only closes this window. The download goes on, and the notification shows how far it is.
        boolean told = activity.getSystemService(NotificationManager.class).areNotificationsEnabled();
        View hint = addText(told ? "Hide this and watch on. You see the progress in the notifications." : "Hide this and watch on. You see the progress on the page Downloads.", 11, 6);
        addButtons(CustomDialog.createButton(activity, "Stop", job::stop), CustomDialog.createAccentButton(activity, "Hide", window::dismiss));
        new Runnable() {
            /** Looks at the download four times a second while the sheet is open. */
            @Override public void run() {
                if (isGone() || hint.getParent() == null) return;
                if (!job.isRunning()) {
                    end(job);
                    return;
                }
                words.setText(DownloadService.words(job));
                line.fill(job.part());
                main.postDelayed(this, LOOK_EVERY_MS);
            }
        }.run();
    }

    /** The end of a download: the file can be opened, or the user sees what went wrong. After "Stop" the sizes come back. */
    private void end(SaveJob job) {
        if (job.step() == SaveJob.Step.FAILED) {
            showProblem(job.problem());
            return;
        }
        if (job.step() == SaveJob.Step.STOPPED) {
            if (offer == null) ask();
            else choose();
            return;
        }
        body.removeAllViews();
        addText("Saved in " + job.place() + " · " + job.name, 15, 12);
        addButtons(CustomDialog.createButton(activity, "Other size", this::ask), CustomDialog.createAccentButton(activity, "Play", () -> {
            window.dismiss();
            activity.startActivity(SavedPlayer.intent(activity, job.file()));
        }));
        addLinkToAll();
    }

    /** A line that leads to the page with all downloads. It is not needed when the sheet stands on that page. */
    private void addLinkToAll() {
        if (activity instanceof DownloadsPage) return;
        addText("All downloads", 14, 12).setOnClickListener(view -> {
            window.dismiss();
            DownloadsPage.open(activity);
        });
    }
}
