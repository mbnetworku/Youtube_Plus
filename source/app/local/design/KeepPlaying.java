package app.local.design;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.patches.MediaSessionPatch;
import app.morphe.extension.shared.spoof.MicroGStreamSpoofingPatch;
import app.morphe.extension.youtube.patches.DisableAutoFeedRefreshPatch;
import app.morphe.extension.youtube.patches.LoadVideoPatch;
import app.morphe.extension.youtube.patches.VideoInformation;
import app.morphe.extension.youtube.shared.PlayerType;
import app.morphe.extension.youtube.shared.ShortsPlayerState;
import app.morphe.extension.youtube.shared.VideoState;

/**
 * Keeps videos playing. YouTube only sends the first minute of a video, unless the app shows a
 * pass, and MicroG hands this pass out. That is the fast way. The app has a second way of fetching
 * videos that needs no pass and starts them about a second later. The second way is needed when
 * - the app has no switches from YouTube yet: without them it does not ask for the pass (see FirstDay),
 * - MicroG is not installed, or has no pass to give,
 * - YouTube refuses the pass, or a video hangs without one.
 * The right way is chosen here at every start. When a video stops because of the pass, the app
 * changes the way by itself, without a question, and goes on with the same video.
 * A video that did not start, or stopped, because the internet was away goes on by itself when the internet is back.
 */
public final class KeepPlaying {
    /** The app's settings file, in it the two ways of fetching videos, and the mark that YouTube's settings have arrived. */
    private static final String SETTINGS = "morphe_prefs";
    private static final String WITH_PASS = "morphe_microg_stream_spoofing";
    private static final String WITHOUT_PASS = "morphe_spoof_video_streams";
    private static final String STARTED_BEFORE = "morphe_settings_initialized";
    /** In our own file: whether we chose the second way, and for which copy of MicroG the pass was refused. */
    private static final String CHOSEN_BY_US = "without_pass", REFUSED_FOR = "pass_refused_for";
    /** The part of MicroG that hands out the pass. */
    private static final String MICROG = "app.morphe.android.gms";
    private static final String PASS_SERVICE = "app.morphe.microg.local.potokens.service.START";
    /** How often the watch looks at the open video, and how long that may stand still while it should play. */
    private static final long LOOK_EVERY_MS = 3000, MAY_STAND_MS = 12000;
    /** A video that stands earlier than this has only just been opened: that is not about the pass. */
    private static final long FIRST_PART_MS = 20000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean watching, changing;
    private static long lastPlace, standsSince;
    /** How often the command to start is given to a waiting video. The first ones can come before it is loaded. */
    private static final int MAY_START = 5;
    /** The video that the watch saw last, since when (clock time), whether it was loaded again after an error, and the commands to start. */
    private static String lastVideo;
    private static long videoSince;
    private static boolean loadedAgain;
    private static int starts;

    private KeepPlaying() {
    }

    /** Chooses the way for this start. Called before the app reads its settings. A choice made by the user stays. */
    static void chooseWay(Context context) {
        SharedPreferences settings = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE);
        SharedPreferences own = context.getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
        boolean before = own.getBoolean(CHOSEN_BY_US, false);
        if (settings.contains(WITH_PASS) && !before) return;
        boolean without = !settings.getBoolean(STARTED_BEFORE, false) || !microGHasPass(context)
                || own.getLong(REFUSED_FOR, -1) == microGTime(context);
        if (without == before) return;
        SharedPreferences.Editor edit = settings.edit().putBoolean(WITHOUT_PASS, without);
        if (without) edit.putString(WITH_PASS, "DISABLED");
        else edit.remove(WITH_PASS);
        edit.commit();
        own.edit().putBoolean(CHOSEN_BY_US, without).commit();
        Log.i(Setup.TAG, "videos are fetched " + (without ? "without" : "with") + " the pass");
    }

    /** True when the installed MicroG can hand out the pass. */
    private static boolean microGHasPass(Context context) {
        return context.getPackageManager().resolveService(new Intent(PASS_SERVICE).setPackage(MICROG), 0) != null;
    }

    /** When MicroG was installed or updated last. After an update the pass gets a new chance. */
    private static long microGTime(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(MICROG, 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    /** Called when YouTube refused the pass. The open video has just stopped. */
    public static void passRefused() {
        change("YouTube refused the pass");
    }

    /** True while the page of a video is open, large or over the whole screen. */
    static boolean isVideoPage() {
        String player = PlayerType.getCurrent().name();
        return player.startsWith("WATCH_WHILE") && !player.contains("MINIMIZED");
    }

    /**
     * Asked before a muted preview on Home takes its next step. While a video page is open the answer
     * is no: the app has only one player, so the preview would take it away from the video, which then
     * stays black with an empty page. That happened when a video was opened just after the app's start.
     * On devices with a 32-bit system there are no previews at all: they make scrolling slow.
     */
    public static boolean previewAllowed() {
        boolean videoPage = isVideoPage();
        if (videoPage) Log.i(Setup.TAG, "no preview, a video page is open");
        return !videoPage && !Light.isOn() && DisableAutoFeedRefreshPatch.allowInlinePlayback();
    }

    /** Starts the watch over the open video. Called when one of the app's screens is created. */
    static void watch() {
        if (watching) return;
        watching = true;
        MAIN.postDelayed(KeepPlaying::look, LOOK_EVERY_MS);
    }

    /** The watch: a video that should play, stands still although the network works, and has no pass, needs the other way. */
    private static void look() {
        try {
            VideoState state = VideoState.getCurrent();
            long place = state == VideoState.PLAYING ? VideoInformation.getVideoTime() : -1;
            long now = SystemClock.elapsedRealtime();
            if (place != lastPlace || place < 0) {
                lastPlace = place;
                standsSince = now;
            }
            boolean stands = now - standsSince >= MAY_STAND_MS;
            if (stands && place >= FIRST_PART_MS && MicroGStreamSpoofingPatch.useMicroGSpoofing()
                    && MicroGStreamSpoofingPatch.currentToken == null && networkWorks()) {
                change("the video stands still without a pass");
            } else {
                goOn(state, stands);
            }
        } catch (Throwable t) {
            Log.e(Setup.TAG, "could not look at the video", t);
        }
        if (!changing) MAIN.postDelayed(KeepPlaying::look, LOOK_EVERY_MS);
    }

    /**
     * Lets the open video go on by itself. Without this the user had to press play, or open it again:
     * - YouTube loads a video again when the internet is back, but leaves it waiting: gives it the command to start.
     * - It shows an error, or stands still since the internet was away: loads it again, at the same place.
     * It is loaded again once, and once more each time the internet went and came back, so this cannot
     * go on and on with a video that does not exist any more.
     */
    private static void goOn(VideoState state, boolean stands) {
        String video = VideoInformation.getStartingOrPlayingVideoId();
        if (video == null || video.isEmpty()) return;
        if (!video.equals(lastVideo)) {
            lastVideo = video;
            // It may have been opened up to one look ago.
            videoSince = System.currentTimeMillis() - LOOK_EVERY_MS;
            loadedAgain = false;
            starts = 0;
        }
        boolean mayWork = state == VideoState.RECOVERABLE_ERROR, error = mayWork || state == VideoState.UNRECOVERABLE_ERROR;
        boolean wasAway = Internet.changedSince(videoSince);
        boolean waits = wasAway && state == VideoState.PAUSED && starts < MAY_START && neverStarted();
        boolean load = wasAway ? error || stands : mayWork && !loadedAgain;
        if (!waits && !load || !PlayerType.getCurrent().isMaximizedOrFullscreen() || !LoadVideoPatch.isAppShown() || !networkWorks()) return;
        if (waits) {
            Log.i(Setup.TAG, "the video waits since the internet was away, starting it");
            starts++;
            MediaSessionPatch.play();
            return;
        }
        Log.i(Setup.TAG, (error ? "the video shows an error" : "the video stands still") + ", loading it again");
        videoSince = System.currentTimeMillis();
        loadedAgain = true;
        starts = 0;
        LoadVideoPatch.initializeReloadVideo();
    }

    /** True when the open video has not played at all yet. When the user paused it, Android knows it as paused. */
    private static boolean neverStarted() {
        MediaController player = MediaSessionPatch.getController();
        PlaybackState state = player == null ? null : player.getPlaybackState();
        return state != null && state.getState() == PlaybackState.STATE_NONE;
    }

    /** True when Android has checked that the internet can be reached. */
    private static boolean networkWorks() {
        ConnectivityManager manager = Utils.getContext().getSystemService(ConnectivityManager.class);
        NetworkCapabilities network = manager.getNetworkCapabilities(manager.getActiveNetwork());
        return network != null && network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    /** Changes to the way without a pass, until MicroG is updated. Happens once for a copy of MicroG, so the app cannot start again and again. */
    private static void change(String why) {
        synchronized (KeepPlaying.class) {
            if (changing) return;
            changing = true;
        }
        MAIN.post(() -> {
            try {
                Context app = Utils.getContext();
                SharedPreferences own = app.getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
                long microG = microGTime(app);
                if (own.getLong(REFUSED_FOR, -1) == microG) return;
                Log.i(Setup.TAG, why + ", changing the way videos are fetched");
                own.edit().putLong(REFUSED_FOR, microG).commit();
                startAgainWhenInFront(app);
            } catch (Throwable t) {
                Log.e(Setup.TAG, "could not change the way videos are fetched", t);
            }
        });
    }

    /** The link of the open video at the place where it is, or null when no video is open. */
    private static String openVideo() {
        String id = VideoInformation.getVideoId();
        if (id == null || id.isEmpty()) return null;
        if (ShortsPlayerState.isOpen()) return "https://www.youtube.com/shorts/" + id;
        long seconds = VideoInformation.getVideoTime() / 1000;
        return "https://www.youtube.com/watch?v=" + id + (seconds > 2 ? "&t=" + seconds + "s" : "");
    }

    /** Starts the app again with the open video, for a change that only counts from the start. Can be called from every thread. */
    static void startAgainSoon(Context app) {
        MAIN.post(() -> startAgainWhenInFront(app));
    }

    /** Starts the app again now, or when the user comes back to it if it only plays in the background. */
    private static void startAgainWhenInFront(Context app) {
        String link = openVideo();
        ActivityManager.RunningAppProcessInfo me = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(me);
        if (me.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
            startAgain(app, link);
        } else {
            ((Application) app.getApplicationContext()).registerActivityLifecycleCallbacks(new Return(link));
        }
    }

    /** Starts the app again, with the video that was open. */
    private static void startAgain(Context app, String link) {
        Intent go = link != null
                ? new Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(app.getPackageName())
                : app.getPackageManager().getLaunchIntentForPackage(app.getPackageName());
        app.startActivity(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        System.exit(0);
    }

    /** Waits for the user to come back to the app. */
    private static final class Return implements Application.ActivityLifecycleCallbacks {
        private final String link;

        Return(String link) {
            this.link = link;
        }

        /** One of the app's screens is in front again: now the app may start again. */
        @Override public void onActivityResumed(Activity activity) {
            startAgain(activity.getApplicationContext(), link);
        }

        @Override public void onActivityCreated(Activity activity, Bundle state) { }
        @Override public void onActivityStarted(Activity activity) { }
        @Override public void onActivityPaused(Activity activity) { }
        @Override public void onActivityStopped(Activity activity) { }
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
        @Override public void onActivityDestroyed(Activity activity) { }
    }
}
