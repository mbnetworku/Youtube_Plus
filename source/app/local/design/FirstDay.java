package app.local.design;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Makes the very first start look and work like every later one. YouTube tells the app with two
 * blocks of switches which look and which functions to use. They arrive about a minute after the
 * first start and only count from the second start on: until then the app has an older look and does
 * not ask for the pass that videos need after their first minute (see KeepPlaying). So the app
 * brings a pair of these blocks along. YouTube's own blocks replace them as soon as they arrive.
 * The blocks may grow old: YouTube accepted them in a test with a date more than a year back.
 */
public final class FirstDay {
    /** YouTube's settings file, and the names of the two blocks in it. */
    private static final String FILE = "youtube", NAME = "com.google.android.libraries.youtube.innertube.";
    private static final String[] BLOCKS = {"cold_config_group", "hot_config_group"};
    /** The app's own mark that the blocks are there. */
    private static final String ARRIVED = "morphe_settings_initialized";
    /** YouTube's small file with the chosen theme. This is what it holds after the first start: the theme of the phone. */
    private static final String THEME = "commonui/shared/theme_proto.pb", LIKE_THE_PHONE = "APPEARANCE_SYSTEM";
    /** YouTube's notification channel for the player. */
    private static final String CHANNEL = "generic_notifications";

    private FirstDay() {
    }

    /**
     * Puts our blocks in when there are none yet. Must run before any of YouTube's own code: it reads
     * the first block at once, in the background. With one block old and one new, its pages fail.
     */
    static void prepare(Context context) {
        try {
            SharedPreferences youtube = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            if (youtube.contains(NAME + BLOCKS[0])) return;
            SharedPreferences.Editor edit = youtube.edit();
            for (String block : BLOCKS) edit.putString(NAME + block, read(context, "first_day/" + block));
            edit.commit();
            context.getSharedPreferences("morphe_prefs", Context.MODE_PRIVATE).edit().putBoolean(ARRIVED, true).commit();
            Log.i(Setup.TAG, "first start with our own switches");
            hideThemeHint(context);
        } catch (IOException e) {
            // Without the blocks the first start is as YouTube made it: older look, second way of fetching videos.
            Log.e(Setup.TAG, "could not put the first switches in", e);
        }
    }

    /**
     * YouTube shows a hint "Dark theme is on to match your device theme" on the first start. Marks it as
     * already shown. The theme stays the one of the phone, and can be chosen in YouTube's settings as before.
     */
    private static void hideThemeHint(Context context) throws IOException {
        File file = new File(context.getFilesDir(), THEME);
        if (file.exists() || !file.getParentFile().mkdirs()) return;
        try (FileOutputStream out = new FileOutputStream(file)) {
            // Two marks (number 1 and 2, both "yes") and the theme (number 4, a text), in YouTube's short format.
            out.write(new byte[]{8, 1, 16, 1, 34, (byte) LIKE_THE_PHONE.length()});
            out.write(LIKE_THE_PHONE.getBytes(StandardCharsets.US_ASCII));
        }
    }

    /**
     * Makes the notification channel that the player needs, if it is missing. YouTube makes it too (and
     * then gives it its own name), but only some seconds after the start: when a video was opened before
     * that on the first day, Android closed the app.
     */
    static void makeChannel(Context context) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, "YouTube", NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    /**
     * True when this entry in the phone's list of apps is already on. At every start the app switches
     * the entry with the chosen icon on. The first time this changed nothing for the user, but Android
     * closed and restarted the app for it, some seconds after its very first start.
     */
    public static boolean isOn(PackageManager manager, ComponentName entry) {
        int state = manager.getComponentEnabledSetting(entry);
        if (state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
            return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        }
        try {
            return manager.getActivityInfo(entry, PackageManager.MATCH_DISABLED_COMPONENTS).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Reads one of the files that are packed into the app as text. */
    private static String read(Context context, String name) throws IOException {
        try (InputStream in = context.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[16384];
            for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
            return out.toString("US-ASCII");
        }
    }
}
