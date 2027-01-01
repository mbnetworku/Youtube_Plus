package app.local.design;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.google.protobuf.MessageLite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.morphe.extension.shared.innertube.GuideResponseOuterClass;
import app.morphe.extension.shared.patches.SaveJob;
import app.morphe.extension.shared.patches.SaveOffer;
import app.morphe.extension.youtube.patches.CommandRouterPatch;

/**
 * The page "Downloads": what is being downloaded right now with how far it is, and everything that is saved on the
 * phone. Files can be played, shared, renamed, deleted, and get another picture. It works without internet and without an account.
 */
public final class DownloadsPage extends Screen {
    private static final int LOOK_EVERY_MS = 300, SUM_EVERY = 5;
    private static final int ALL = 0, VIDEOS = 1;
    private static final String BACK = "yt_outline_experimental_arrow_left_black_24";
    /** What opens a page is short. Longer commands of YouTube are something else. */
    private static final int BIGGEST_COMMAND = 4000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable look = this::look;
    /** The lines of the list: a heading is a String, a download is a SaveJob, a saved file is a SavedFile, and the last one may be the list of hidden files. */
    private final List<Object> lines = new ArrayList<>();
    private final Lines adapter = new Lines();
    /** Null until the phone has given the list. */
    private List<SavedFile> files;
    /** Files that the user took out of this list. They are still on the phone. */
    private final List<SavedFile> hidden = new ArrayList<>();
    /** The keys of the chosen files, or null when the user is not choosing. */
    private Set<String> chosen;
    private int shown = ALL, looks;
    private LinearLayout head;
    private TextView name, sum;
    private ImageView back, choose, all, delete;
    private ListView list;
    private View nothing;
    private PlayingBar playing;
    /** What the running downloads looked like when the list was filled. */
    private String jobsBefore = "";

    /** Opens the page. */
    static void open(Context from) {
        from.startActivity(intent(from));
    }

    /** What Android needs to open the page, for a button or a notification. */
    static Intent intent(Context context) {
        // YouTube must not take it for the user leaving the app, or its video would jump into a small window.
        return new Intent(context, DownloadsPage.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
    }

    /**
     * Called for everything that is tapped in YouTube's own pages. YouTube has a page "Downloads" too, which needs an
     * account and a membership. While the app saves files itself, this page here is opened instead.
     */
    public static boolean onCommand(CommandRouterPatch.CommandRouter router, MessageLite command) {
        try {
            if (command == null || command.getSerializedSize() > BIGGEST_COMMAND) return false;
            if (!GuideResponseOuterClass.NavigationEndpoint.parseFrom(command.toByteArray()).hasDownloadsEndpoint()) return false;
            Activity page = CommandRouterPatch.getActivity(router);
            if (page == null || !"EXPORT".equals(page.getSharedPreferences("morphe_prefs", MODE_PRIVATE).getString("morphe_download_mode", ""))) return false;
            open(page);
            return true;
        } catch (Throwable t) {
            // YouTube then does what it always did.
            Log.w(Setup.TAG, "could not look at a command", t);
            return false;
        }
    }

    /** Builds the page. The files come a moment later. */
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(back = button(BACK, ink, "Back", this::goBack), new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(name = text("Downloads", 20, ink, true));
        names.addView(sum = lines(text("", 13, grey, false), 1));
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(0, -2, 1);
        beside.setMargins(dp(8), dp(6), dp(8), dp(6));
        top.addView(names, beside);
        top.addView(choose = button("yt_outline_experimental_check_circle_black_24", ink, "Select files", () -> choose(null)), new LinearLayout.LayoutParams(dp(48), dp(48)));
        top.addView(all = button("yt_outline_experimental_check_done_black_24", ink, "Select all", this::chooseAll), new LinearLayout.LayoutParams(dp(48), dp(48)));
        top.addView(delete = button("yt_outline_experimental_trash_can_black_24", ink, "Delete the chosen files", this::deleteChosen), new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(-1, -2);
        first.setMargins(dp(4), 0, dp(4), 0);
        head.addView(top, first);
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(-1, dp(44));
        second.setMargins(dp(16), dp(6), dp(16), dp(8));
        head.addView(new SlideSwitch(this, shown, number -> {
            shown = number;
            fill();
            list.setSelection(0);
        }, "All", "Videos", "Music"), second);
        page.addView(head);

        FrameLayout rest = new FrameLayout(this);
        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setVerticalScrollBarEnabled(false);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, place, id) -> {
            Object line = lines.get(place);
            if (line == hidden) FileSheets.showAgain(this, new ArrayList<>(hidden));
            else if (line instanceof SavedFile && chosen != null) choose((SavedFile) line);
            else if (line instanceof SavedFile) startActivity(SavedPlayer.intent(this, ((SavedFile) line).uri));
        });
        list.setOnItemLongClickListener((parent, view, place, id) -> {
            if (!(lines.get(place) instanceof SavedFile)) return false;
            choose((SavedFile) lines.get(place));
            return true;
        });
        rest.addView(list);
        nothing = nothing();
        nothing.setVisibility(View.GONE);
        rest.addView(nothing);
        playing = new PlayingBar(this);
        playing.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            // The last file must not stay hidden behind the bar.
            if (b - t != oldB - oldT) view.post(this::makeRoom);
        });
        rest.addView(playing, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        page.addView(rest, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(page);
        showHead();
    }

    /** Begins choosing, or chooses this file, or takes it out again. */
    private void choose(SavedFile file) {
        if (chosen == null) chosen = new HashSet<>();
        if (file != null && !chosen.remove(file.key)) chosen.add(file.key);
        showHead();
        adapter.notifyDataSetChanged();
    }

    /** Chooses every file of the list that is seen, or none when all were chosen. */
    private void chooseAll() {
        Set<String> keys = new HashSet<>();
        for (Object line : lines) if (line instanceof SavedFile) keys.add(((SavedFile) line).key);
        if (chosen.containsAll(keys)) chosen.removeAll(keys);
        else chosen.addAll(keys);
        showHead();
        adapter.notifyDataSetChanged();
    }

    /** Asks from where the chosen files are deleted. */
    private void deleteChosen() {
        List<SavedFile> wanted = new ArrayList<>();
        for (SavedFile file : files) if (chosen.contains(file.key)) wanted.add(file);
        if (!wanted.isEmpty()) FileSheets.delete(this, wanted);
    }

    /** Ends the choosing first, then leaves the page. */
    private void goBack() {
        if (chosen == null) {
            finish();
            return;
        }
        chosen = null;
        showHead();
        adapter.notifyDataSetChanged();
    }

    /** The phone's own way back does the same. */
    @Override public void onBackPressed() {
        goBack();
    }

    /** The top line: the name of the page, or how many files are chosen and what can be done with them. */
    private void showHead() {
        boolean choosing = chosen != null, some = choosing && !chosen.isEmpty();
        back.setImageDrawable(icon(this, choosing ? "yt_outline_experimental_x_black_24" : BACK, ink));
        back.setContentDescription(choosing ? "Stop choosing" : "Back");
        name.setText(!choosing ? "Downloads" : some ? chosen.size() + " selected" : "Select files");
        choose.setVisibility(!choosing && files != null && !files.isEmpty() ? View.VISIBLE : View.GONE);
        all.setVisibility(choosing ? View.VISIBLE : View.GONE);
        delete.setVisibility(choosing ? View.VISIBLE : View.GONE);
        delete.setEnabled(some);
        delete.setAlpha(some ? 1 : 0.35f);
    }

    /** What is seen when no file is saved yet. */
    private View nothing() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setPadding(dp(40), 0, dp(40), dp(72));
        ImageView sign = new ImageView(this);
        sign.setImageDrawable(icon(this, "yt_outline_experimental_download_black_24", ink));
        sign.setPadding(dp(26), dp(26), dp(26), dp(26));
        sign.setBackground(round(soft, 100));
        page.addView(sign, new LinearLayout.LayoutParams(dp(88), dp(88)));
        TextView title = text("Nothing is saved yet", 18, ink, true);
        title.setPadding(0, dp(20), 0, dp(6));
        title.setGravity(Gravity.CENTER);
        page.addView(title);
        TextView words = text("Open a video and tap Download. You can take it as a video or as an MP3, and you need no account.", 14, grey, false);
        words.setGravity(Gravity.CENTER);
        page.addView(words);
        return page;
    }

    /** The top stays below the camera, and the last file can be pulled up over the navigation bar. */
    @Override void keepClear(int left, int top, int right, int bottom) {
        head.setPadding(left, top + dp(4), right, 0);
        list.setPadding(left, 0, right, 0);
        FrameLayout.LayoutParams bar = (FrameLayout.LayoutParams) playing.getLayoutParams();
        bar.setMargins(left + dp(12), 0, right + dp(12), bottom + dp(12));
        playing.setLayoutParams(bar);
        makeRoom();
    }

    /** Leaves so much free room below the last file that nothing covers it. */
    private void makeRoom() {
        int below = ((FrameLayout.LayoutParams) playing.getLayoutParams()).bottomMargin + dp(8);
        if (playing.getVisibility() == View.VISIBLE) below += playing.getHeight();
        if (list.getPaddingBottom() != below) list.setPadding(list.getPaddingLeft(), 0, list.getPaddingRight(), below);
    }

    /** Each time the page comes to the front: reads the files again and follows the downloads. */
    @Override protected void onResume() {
        super.onResume();
        load();
        main.post(look);
    }

    /** Stops following when the page is not seen. */
    @Override protected void onPause() {
        main.removeCallbacks(look);
        super.onPause();
    }

    /** A file was changed or deleted in a sheet. */
    @Override void changed(SavedFile file) {
        chosen = null;
        load();
    }

    /** Reads in the background which files there are. */
    private void load() {
        Context context = getApplicationContext();
        new Thread(() -> {
            List<SavedFile> found = SavedFiles.all(context);
            main.post(() -> {
                if (isDestroyed()) return;
                files = new ArrayList<>();
                hidden.clear();
                Set<String> there = new HashSet<>();
                for (SavedFile file : found) (file.hidden ? hidden : files).add(file);
                for (SavedFile file : files) there.add(file.key);
                if (chosen != null) chosen.retainAll(there);
                showHead();
                showSum();
                fill();
            });
        }, "saved files").start();
    }

    /** Writes how many files there are, how big they are together, and how much room the phone has now. */
    private void showSum() {
        if (files == null) return;
        long all = 0;
        for (SavedFile file : files) all += file.size;
        String count = files.size() == 1 ? "1 file" : files.size() + " files";
        String words = (files.isEmpty() ? "" : count + " · " + SaveOffer.megabytes(all) + " · ") + SaveOffer.megabytes(SavedFiles.free(this)) + " free";
        if (!words.contentEquals(sum.getText())) sum.setText(words);
    }

    /** A few times in a second: moves the lines of the downloads on, and reads the files again when one is ready. */
    private void look() {
        // A download takes room all the time, and gives it back when it is stopped.
        if (++looks % SUM_EVERY == 0) showSum();
        String now = jobs();
        if (!now.equals(jobsBefore)) {
            fill();
            load();
        }
        for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i) instanceof JobCard) ((JobCard) list.getChildAt(i)).look();
        int before = playing.getVisibility();
        playing.look();
        if (playing.getVisibility() != before) makeRoom();
        main.postDelayed(look, LOOK_EVERY_MS);
    }

    /** Which downloads are going on or did not work, as one text. When it changes, the list has to change. */
    private static String jobs() {
        StringBuilder all = new StringBuilder();
        for (SaveJob job : DownloadService.running()) all.append(System.identityHashCode(job)).append(' ');
        for (SaveJob job : DownloadService.failed()) all.append(System.identityHashCode(job)).append("! ");
        return all.toString();
    }

    /** Fills the list: first the downloads, then the files of the chosen kind. */
    private void fill() {
        jobsBefore = jobs();
        lines.clear();
        addAll("Downloading now", DownloadService.running());
        addAll("Did not work", DownloadService.failed());
        List<SavedFile> wanted = new ArrayList<>();
        if (files != null) for (SavedFile file : files) if (shown == ALL || file.isSound() != (shown == VIDEOS)) wanted.add(file);
        // Without downloads above them the files need no heading.
        if (lines.isEmpty()) lines.addAll(wanted);
        else addAll("Saved on this phone", wanted);
        nothing.setVisibility(files != null && lines.isEmpty() ? View.VISIBLE : View.GONE);
        if (shown == ALL && !hidden.isEmpty()) lines.add(hidden);
        adapter.notifyDataSetChanged();
    }

    /** Adds some lines below a heading. No lines, no heading. */
    private void addAll(String heading, List<?> some) {
        if (some.isEmpty()) return;
        lines.add(heading);
        lines.addAll(some);
    }

    /** Gives the list its lines. */
    private final class Lines extends BaseAdapter {
        /** How many lines there are. */
        @Override public int getCount() {
            return lines.size();
        }

        /** One line. */
        @Override public Object getItem(int place) {
            return lines.get(place);
        }

        /** The number of a line. Nothing here needs more. */
        @Override public long getItemId(int place) {
            return place;
        }

        /** There are four looks: heading, download, file, hidden files. */
        @Override public int getViewTypeCount() {
            return 4;
        }

        /** Which of the four a line has. */
        @Override public int getItemViewType(int place) {
            Object line = lines.get(place);
            return line instanceof String ? 0 : line instanceof SaveJob ? 1 : line == hidden ? 3 : 2;
        }

        /** Only files and the last line react to a tap on the whole line. */
        @Override public boolean isEnabled(int place) {
            return lines.get(place) instanceof SavedFile || lines.get(place) == hidden;
        }

        /** Shows a line, in a view that is no longer needed if there is one. */
        @Override public View getView(int place, View old, ViewGroup parent) {
            Object line = lines.get(place);
            if (line instanceof String) {
                TextView heading = old != null ? (TextView) old : text("", 15, ink, true);
                heading.setText((String) line);
                heading.setPadding(dp(16), dp(10), dp(16), dp(6));
                return heading;
            }
            if (line instanceof SaveJob) {
                SaveJob job = (SaveJob) line;
                JobCard card = old != null ? (JobCard) old : new JobCard(DownloadsPage.this);
                card.show(job, () -> DownloadSheet.open(DownloadsPage.this, job.videoId, null), () -> {
                    DownloadService.forget(job);
                    fill();
                });
                return card;
            }
            if (line == hidden) {
                TextView again = old != null ? (TextView) old : text("", 14, grey, false);
                again.setText((hidden.size() == 1 ? "1 file is" : hidden.size() + " files are") + " only on the phone · Show again");
                again.setGravity(Gravity.CENTER);
                again.setPadding(dp(16), dp(18), dp(16), dp(18));
                again.setBackground(press(null, 0));
                return again;
            }
            SavedFile file = (SavedFile) line;
            FileRow row = old != null ? (FileRow) old : new FileRow(DownloadsPage.this);
            if (chosen != null) row.choose(file, chosen.contains(file.key));
            else row.show(file, () -> FileSheets.more(DownloadsPage.this, file));
            return row;
        }
    }
}
