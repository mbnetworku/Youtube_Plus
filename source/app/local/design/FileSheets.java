package app.local.design;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.morphe.extension.shared.patches.SaveOffer;
import app.morphe.extension.shared.theme.ThemeUtils;
import app.morphe.extension.shared.ui.CustomDialog;
import app.morphe.extension.shared.ui.SheetBottomDialog;

/** The glass sheets for one saved file: what it is, and everything that can be done with it. */
final class FileSheets {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** From how many moments of a video a new picture can be chosen. */
    private static final int MOMENTS = 8;
    private static final int LONGEST_NAME = 100;
    /** Changes are made one after the other, in the background. */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    /** A change to a file. Gives back the file as it is then, or null when it is gone. */
    private interface Change {
        SavedFile make() throws SavedFiles.Problem;
    }

    private FileSheets() {
    }

    /** Opens one of the sheets. */
    private static SheetBottomDialog.SlideDialog open(Screen screen, LinearLayout sheet) {
        SheetBottomDialog.SlideDialog window = SheetBottomDialog.createSlideDialog(screen, sheet);
        window.show();
        return window;
    }

    /** What the three dots open: the facts about a file, and what can be done with it. */
    static void more(Screen screen, SavedFile file) {
        LinearLayout sheet = SheetBottomDialog.createMainLayout(screen);
        sheet.addView(facts(screen, file));
        LinearLayout list = new LinearLayout(screen);
        list.setOrientation(LinearLayout.VERTICAL);
        SheetBottomDialog.SlideDialog[] window = new SheetBottomDialog.SlideDialog[1];
        boolean playing = screen instanceof SavedPlayer;
        if (!playing) add(list, window, "yt_outline_experimental_play_black_24", "Play", () -> screen.startActivity(SavedPlayer.intent(screen, file.uri)));
        add(list, window, "yt_outline_experimental_share_black_24", "Share", () -> SavedFiles.share(screen, file));
        add(list, window, "yt_outline_experimental_pencil_black_24", "Rename", () -> rename(screen, file));
        add(list, window, "yt_outline_experimental_image_black_24", "Change the picture", () -> picture(screen, file));
        add(list, window, "yt_outline_experimental_arrow_up_right_black_24", "Open in another app", () -> {
            if (!SavedFiles.openElsewhere(screen, file)) tell(screen, "The phone has no other app for this file.");
        });
        if (!file.videoId.isEmpty()) add(list, window, "yt_outline_experimental_link_black_24", "Watch on YouTube", () -> watch(screen, file));
        add(list, window, "yt_outline_experimental_trash_can_black_24", "Delete", () -> delete(screen, Collections.singletonList(file)));
        SheetBottomDialog.addScrollableContent(sheet, list);
        window[0] = open(screen, sheet);
    }

    /** Adds one line that closes the sheet and then does something. */
    private static void add(LinearLayout list, SheetBottomDialog.SlideDialog[] window, String icon, String name, Runnable action) {
        Context context = list.getContext();
        list.addView(SheetBottomDialog.createActionRow(context, Screen.icon(context, icon, ThemeUtils.getDialogTextColor()), name, null, () -> {
            window[0].dismiss();
            action.run();
        }));
    }

    /** The same with a second, smaller line below the name that explains it. */
    private static void choice(Screen screen, LinearLayout list, SheetBottomDialog.SlideDialog[] window, String icon, String name, String detail, Runnable action) {
        LinearLayout row = new LinearLayout(screen);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(screen.dp(14), screen.dp(10), screen.dp(14), screen.dp(10));
        android.util.TypedValue press = new android.util.TypedValue();
        screen.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, press, true);
        row.setBackgroundResource(press.resourceId);
        ImageView picture = new ImageView(screen);
        picture.setImageDrawable(Screen.icon(screen, icon, ThemeUtils.getDialogTextColor()));
        row.addView(picture, new LinearLayout.LayoutParams(screen.dp(24), screen.dp(24)));
        LinearLayout words = new LinearLayout(screen);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(screen.text(name, 16, ThemeUtils.getDialogTextColor(), false));
        words.addView(screen.text(detail, 13, ThemeUtils.getDialogSecondaryTextColor(), false));
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(0, -2, 1);
        beside.setMarginStart(screen.dp(18));
        row.addView(words, beside);
        row.setContentDescription(name);
        row.setOnClickListener(view -> {
            window[0].dismiss();
            action.run();
        });
        list.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /** The head of the sheet: the picture, the title, and all facts about the file. */
    private static View facts(Screen screen, SavedFile file) {
        LinearLayout head = new LinearLayout(screen);
        head.setPadding(screen.dp(14), screen.dp(4), screen.dp(14), screen.dp(12));
        ImageView picture = new ImageView(screen);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setBackgroundColor(ThemeUtils.getDialogTextColor() & 0xFFFFFF | 0x18000000);
        Screen.cutCorners(picture, 12);
        Pictures.show(picture, file);
        head.addView(picture, new LinearLayout.LayoutParams(screen.dp(128), screen.dp(72)));
        LinearLayout words = new LinearLayout(screen);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(Screen.lines(screen.text(file.title, 15, ThemeUtils.getDialogTextColor(), true), 3));
        String when = DateUtils.formatDateTime(screen, file.date, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_ABBREV_MONTH);
        StringBuilder facts = new StringBuilder();
        if (!file.channel.isEmpty()) facts.append(file.channel).append('\n');
        if (file.length > 0) facts.append(SavedFile.time(file.length)).append(" · ");
        facts.append(file.facts()).append("\nSaved ").append(when);
        TextView below = screen.text(facts, 13, ThemeUtils.getDialogSecondaryTextColor(), false);
        below.setPadding(0, screen.dp(4), 0, 0);
        below.setLineSpacing(screen.dp(2), 1);
        words.addView(below);
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(0, -2, 1);
        beside.setMarginStart(screen.dp(14));
        head.addView(words, beside);
        return head;
    }

    /** Opens the page of the video in YouTube itself. */
    private static void watch(Screen screen, SavedFile file) {
        screen.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + file.videoId)).setPackage(screen.getPackageName()));
    }

    /** Starts a small sheet with a title. */
    private static LinearLayout small(Screen screen, String title) {
        LinearLayout sheet = SheetBottomDialog.createMainLayout(screen);
        sheet.addView(SheetBottomDialog.createTitle(screen, title));
        return sheet;
    }

    /** Adds something to a small sheet, with the same space at both sides. */
    private static void put(Screen screen, LinearLayout sheet, View view, int above, int below) {
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, -2);
        place.setMargins(screen.dp(14), screen.dp(above), screen.dp(14), screen.dp(below));
        sheet.addView(view, place);
    }

    /** Adds a text in the middle of a small sheet. */
    private static TextView say(Screen screen, LinearLayout sheet, CharSequence words) {
        TextView text = CustomDialog.createSecondaryText(screen, words, 15);
        text.setGravity(Gravity.CENTER);
        put(screen, sheet, text, 2, 12);
        return text;
    }

    /** Tells the user that something did not work, in a sheet that stays until it is closed. */
    static SheetBottomDialog.SlideDialog tell(Screen screen, String words) {
        LinearLayout sheet = small(screen, "That did not work");
        say(screen, sheet, words);
        SheetBottomDialog.SlideDialog[] window = new SheetBottomDialog.SlideDialog[1];
        put(screen, sheet, CustomDialog.createButtonRow(screen, CustomDialog.createAccentButton(screen, "Close", () -> window[0].dismiss())), 0, 14);
        return window[0] = open(screen, sheet);
    }

    /** Changes a file in the background and shows the result. If it is playing, it waits meanwhile and goes on at its place. */
    private static void change(Screen screen, SavedFile file, Change change) {
        Playback.letGo(file);
        WORKER.execute(() -> {
            SavedFile made;
            String words = null;
            try {
                made = change.make();
            } catch (SavedFiles.Problem e) {
                words = e.getMessage();
                made = SavedFiles.find(screen.getApplicationContext(), file.key);
            }
            SavedFile now = made;
            String problem = words;
            MAIN.post(() -> {
                Playback.takeBack(file, now);
                if (screen.isDestroyed()) return;
                screen.changed(now);
                if (problem != null && !screen.isFinishing()) tell(screen, problem);
            });
        });
    }

    /** Asks from where one or more files are deleted: only out of this app, or from the phone too. */
    static void delete(Screen screen, List<SavedFile> files) {
        boolean one = files.size() == 1;
        long size = 0;
        for (SavedFile file : files) size += file.size;
        LinearLayout sheet = small(screen, one ? "Delete this file?" : "Delete " + files.size() + " files?");
        say(screen, sheet, one ? files.get(0).title + "\n" + files.get(0).facts() : SaveOffer.megabytes(size) + " together");
        LinearLayout list = new LinearLayout(screen);
        list.setOrientation(LinearLayout.VERTICAL);
        SheetBottomDialog.SlideDialog[] window = new SheetBottomDialog.SlideDialog[1];
        choice(screen, list, window, "yt_outline_experimental_eye_slash_black_24", "Only from YouTube Plus", one ? "The file stays on the phone" : "The files stay on the phone", () -> remove(screen, files, false));
        choice(screen, list, window, "yt_outline_experimental_trash_can_black_24", "From the phone too", "Frees " + SaveOffer.megabytes(size) + ". It cannot be undone.", () -> remove(screen, files, true));
        sheet.addView(list);
        put(screen, sheet, CustomDialog.createButtonRow(screen, CustomDialog.createButton(screen, one ? "Keep it" : "Keep them", () -> window[0].dismiss())), 8, 14);
        window[0] = open(screen, sheet);
    }

    /** Removes files one after the other in the background, then shows the list as it is. What did not work is told once. */
    private static void remove(Screen screen, List<SavedFile> files, boolean fromPhone) {
        Context context = screen.getApplicationContext();
        for (SavedFile file : files) Playback.letGo(file);
        WORKER.execute(() -> {
            List<SavedFile> stayed = new ArrayList<>();
            String words = null;
            for (SavedFile file : files) {
                try {
                    if (fromPhone) SavedFiles.delete(context, file);
                    else SavedFiles.hide(context, file, true);
                } catch (SavedFiles.Problem e) {
                    stayed.add(file);
                    words = e.getMessage();
                }
            }
            String problem = stayed.size() > 1 ? stayed.size() + " files could not be deleted. You can delete them in the phone's own Files app." : words;
            MAIN.post(() -> {
                for (SavedFile file : files) Playback.takeBack(file, stayed.contains(file) ? file : null);
                if (screen.isDestroyed()) return;
                screen.changed(files.size() == 1 && !stayed.isEmpty() ? stayed.get(0) : null);
                if (problem != null && !screen.isFinishing()) tell(screen, problem);
            });
        });
    }

    /** Puts all hidden files back into the app's list. */
    static void showAgain(Screen screen, List<SavedFile> files) {
        Context context = screen.getApplicationContext();
        WORKER.execute(() -> {
            try {
                for (SavedFile file : files) SavedFiles.hide(context, file, false);
            } catch (SavedFiles.Problem e) {
                Log.w(Setup.TAG, "a file stays hidden", e);
            }
            MAIN.post(() -> {
                if (!screen.isDestroyed()) screen.changed(null);
            });
        });
    }

    /** Lets the user write another name. */
    private static void rename(Screen screen, SavedFile file) {
        LinearLayout sheet = small(screen, "Rename");
        EditText name = CustomDialog.createEditText(screen);
        name.setText(file.title);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(LONGEST_NAME)});
        name.setImeOptions(EditorInfo.IME_ACTION_DONE);
        name.selectAll();
        name.setPadding(screen.dp(14), screen.dp(12), screen.dp(14), screen.dp(12));
        name.setBackground(screen.round(ThemeUtils.getDialogTextColor() & 0xFFFFFF | 0x14000000, 14));
        put(screen, sheet, name, 2, 14);
        SheetBottomDialog.SlideDialog[] window = new SheetBottomDialog.SlideDialog[1];
        Runnable save = () -> {
            String wanted = name.getText().toString().trim();
            if (wanted.isEmpty()) return;
            window[0].dismiss();
            if (!wanted.equals(file.title)) change(screen, file, () -> SavedFiles.rename(screen.getApplicationContext(), file, wanted));
        };
        name.setOnEditorActionListener((view, action, event) -> {
            save.run();
            return true;
        });
        put(screen, sheet, CustomDialog.createButtonRow(screen, CustomDialog.createButton(screen, "Cancel", () -> window[0].dismiss()), CustomDialog.createAccentButton(screen, "Save", save)), 0, 14);
        window[0] = SheetBottomDialog.createSlideDialog(screen, sheet);
        window[0].getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        window[0].show();
        name.requestFocus();
    }

    /** Lets the user choose another picture: a moment of the video, a picture of the phone, or YouTube's picture again. */
    private static void picture(Screen screen, SavedFile file) {
        LinearLayout sheet = small(screen, "Change the picture");
        LinearLayout list = new LinearLayout(screen);
        list.setOrientation(LinearLayout.VERTICAL);
        SheetBottomDialog.SlideDialog[] window = new SheetBottomDialog.SlideDialog[1];
        if (!file.isSound()) {
            TextView hint = CustomDialog.createSecondaryText(screen, "Take a moment of the video:", 14);
            put(screen, list, hint, 0, 8);
            HorizontalScrollView row = new HorizontalScrollView(screen);
            row.setHorizontalScrollBarEnabled(false);
            LinearLayout moments = new LinearLayout(screen);
            moments.setPadding(screen.dp(14), 0, screen.dp(4), 0);
            row.addView(moments);
            list.addView(row, new LinearLayout.LayoutParams(-1, screen.dp(92)));
            fill(screen, file, moments, window);
        }
        add(list, window, "yt_outline_experimental_image_black_24", "Choose a picture from the phone", () -> screen.choosePicture(file));
        if (file.ownPicture && file.hasFirstPicture) {
            add(list, window, "yt_outline_experimental_play_black_24", "YouTube's picture again", () -> change(screen, file, () -> SavedFiles.changePicture(screen.getApplicationContext(), file, null)));
        }
        SheetBottomDialog.addScrollableContent(sheet, list);
        window[0] = open(screen, sheet);
    }

    /** Shows some moments of the video side by side. They come one after the other, a tap takes one. */
    private static void fill(Screen screen, SavedFile file, LinearLayout row, SheetBottomDialog.SlideDialog[] window) {
        ImageView[] views = new ImageView[MOMENTS];
        for (int i = 0; i < MOMENTS; i++) {
            ImageView view = views[i] = new ImageView(screen);
            view.setScaleType(ImageView.ScaleType.CENTER_CROP);
            view.setBackgroundColor(ThemeUtils.getDialogTextColor() & 0xFFFFFF | 0x18000000);
            Screen.cutCorners(view, 10);
            long moment = moment(file, i);
            view.setContentDescription("Picture at " + SavedFile.time(moment / 1000));
            view.setOnClickListener(tapped -> {
                window[0].dismiss();
                change(screen, file, () -> takeMoment(screen.getApplicationContext(), file, moment));
            });
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(screen.dp(144), screen.dp(81));
            place.setMarginEnd(screen.dp(10));
            row.addView(view, place);
        }
        new Thread(() -> {
            MediaMetadataRetriever film = new MediaMetadataRetriever();
            try {
                film.setDataSource(screen.getApplicationContext(), file.uri);
                for (int i = 0; i < MOMENTS && !screen.isDestroyed(); i++) {
                    Bitmap picture = film.getScaledFrameAtTime(moment(file, i), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 432, 432);
                    ImageView view = views[i];
                    MAIN.post(() -> view.setImageBitmap(picture));
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                Log.w(Setup.TAG, "no moments of " + file.name, e);
            } finally {
                SavedFiles.close(film);
            }
        }, "moments").start();
    }

    /** The place of one of the moments, in millionths of a second. They are spread over the whole video. */
    private static long moment(SavedFile file, int number) {
        return file.length * 1000 * (2 * number + 1) / (2 * MOMENTS);
    }

    /** Makes a moment of the video its picture. */
    private static SavedFile takeMoment(Context context, SavedFile file, long moment) throws SavedFiles.Problem {
        MediaMetadataRetriever film = new MediaMetadataRetriever();
        Bitmap picture = null;
        Throwable reason = null;
        try {
            film.setDataSource(context, file.uri);
            picture = film.getScaledFrameAtTime(moment, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 1280, 1280);
        } catch (RuntimeException | OutOfMemoryError e) {
            reason = e;
        } finally {
            SavedFiles.close(film);
        }
        if (picture == null) throw new SavedFiles.Problem("This moment gives no picture. Please take another one.", reason);
        return SavedFiles.changePicture(context, file, Pictures.forFile(picture));
    }

    /** Makes a picture of the phone the picture of a file. "key" finds the file, because Android may have closed our page while the user was choosing. */
    static void takePicture(Screen screen, String key, Uri picture) {
        Context context = screen.getApplicationContext();
        WORKER.execute(() -> {
            SavedFile file = SavedFiles.find(context, key);
            if (file != null) MAIN.post(() -> change(screen, file, () -> {
                byte[] ready;
                try {
                    ready = Pictures.forFile(context, picture);
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    throw new SavedFiles.Problem("This picture could not be opened. Please take another one.", e);
                }
                return SavedFiles.changePicture(context, file, ready);
            }));
        });
    }
}
