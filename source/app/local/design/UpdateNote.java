package app.local.design;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.CustomDialog;
import app.morphe.extension.shared.ui.SheetBottomDialog;
import app.morphe.extension.youtube.shared.ShortsPlayerState;

/**
 * The small message that a newer version is ready, with "Later" and "Update". It comes once for each version and
 * never over a playing video. After "Later" the line on the page "More" still leads to the newer version.
 */
final class UpdateNote {
    /** In our own file: the version of which the user was told last. */
    private static final String TOLD = "update_told";
    private static final int WAIT_MS = 4000, AGAIN_MS = 5000, MOST_TRIES = 120, MOST_LINES = 4;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable LOOK = UpdateNote::look;
    private static int tries;

    private UpdateNote() {
    }

    /** Called when a screen of the app opens, and when a newer version was found. Shows the message a moment later if there is something to say. */
    static void soon(Context context) {
        if (!isNews(context)) return;
        tries = 0;
        MAIN.removeCallbacks(LOOK);
        MAIN.postDelayed(LOOK, WAIT_MS);
    }

    /** True when there is a newer version and the user does not know of it yet. */
    private static boolean isNews(Context context) {
        String version = Updates.ready(context);
        return version != null && !version.equals(own(context).getString(TOLD, null));
    }

    /** Shows the message when the app is in front and no video, Short or other window is open. Otherwise it waits for a better moment. */
    private static void look() {
        Activity activity = Utils.getActivity();
        boolean free = activity != null && !activity.isFinishing() && activity.hasWindowFocus() && !KeepPlaying.isVideoPage() && !ShortsPlayerState.isOpen();
        if (free) show(activity);
        else if (++tries < MOST_TRIES) MAIN.postDelayed(LOOK, AGAIN_MS);
    }

    /** Builds and opens the message. */
    private static void show(Activity activity) {
        try {
            if (!isNews(activity)) return;
            float one = activity.getResources().getDisplayMetrics().density;
            LinearLayout sheet = SheetBottomDialog.createMainLayout(activity);
            sheet.addView(SheetBottomDialog.createTitle(activity, "Update ready · " + Updates.ready(activity)));
            LinearLayout body = new LinearLayout(activity);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(Math.round(14 * one), 0, Math.round(14 * one), Math.round(14 * one));
            sheet.addView(body, new LinearLayout.LayoutParams(-1, -2));
            SheetBottomDialog.SlideDialog window = SheetBottomDialog.createSlideDialog(activity, sheet);
            TextView news = CustomDialog.createSecondaryText(activity, Updates.news(activity), 14);
            news.setGravity(Gravity.CENTER);
            news.setMaxLines(MOST_LINES);
            news.setEllipsize(TextUtils.TruncateAt.END);
            news.setPadding(0, 0, 0, Math.round(10 * one));
            body.addView(news, new LinearLayout.LayoutParams(-1, -2));
            body.addView(CustomDialog.createButtonRow(activity, CustomDialog.createButton(activity, "Later", window::dismiss),
                    CustomDialog.createAccentButton(activity, "Update", () -> {
                        window.dismiss();
                        Updates.open(activity);
                    })));
            window.show();
            own(activity).edit().putString(TOLD, Updates.ready(activity)).apply();
        } catch (Throwable t) {
            Log.e(Setup.TAG, "could not show that an update is ready", t);
        }
    }

    /** Our own small settings file. */
    private static SharedPreferences own(Context context) {
        return context.getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
    }
}
