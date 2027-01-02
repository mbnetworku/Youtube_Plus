package app.local.design;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.morphe.extension.shared.patches.SaveJob;
import app.morphe.extension.shared.patches.SaveOffer;

/**
 * Lets downloads go on when the app is closed or the screen is off. Android only allows that with a
 * notification, so this also shows there how far they are, and later that a file is ready.
 */
public final class DownloadService extends Service {
    private static final String CHANNEL = "local_design_downloads";
    /** The wish that comes from the "Stop" button of the notification. */
    private static final String STOP = "stop";
    private static final int BUSY = 0x10CA1;
    private static final int LOOK_EVERY_MS = 1000;
    /** Android lets such a service run for six hours a day. */
    private static final long LONGEST_MS = 6 * 3600 * 1000;

    /** Everything that was saved since the app was opened, by video. Like all of this class only used on the main thread. */
    private static final Map<String, SaveJob> JOBS = new LinkedHashMap<>();
    /** Those whose end the user has been told of. */
    private static final Set<SaveJob> TOLD = new HashSet<>();
    /** Two at the same time, the others wait. */
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(2);

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable look = this::look;
    private PowerManager.WakeLock awake;

    /** What is being saved, or was saved, of this video. Null when nothing was. */
    static SaveJob job(String videoId) {
        return JOBS.get(videoId);
    }

    /** Starts to save something. */
    static void add(Context context, SaveJob job) {
        if (running().isEmpty()) SaveJob.tidyUp(context);
        JOBS.put(job.videoId, job);
        WORKERS.execute(job);
        try {
            context.startForegroundService(new Intent(context, DownloadService.class));
        } catch (RuntimeException e) {
            // The download still works, Android may only pause it in the background.
            Log.w(Setup.TAG, "no service for the download", e);
        }
    }

    /** Everything that is not finished yet. */
    static List<SaveJob> running() {
        List<SaveJob> busy = new ArrayList<>();
        for (SaveJob job : JOBS.values()) if (job.isRunning()) busy.add(job);
        return busy;
    }

    /** Everything that did not work, until the user takes it out of the list. */
    static List<SaveJob> failed() {
        List<SaveJob> bad = new ArrayList<>();
        for (SaveJob job : JOBS.values()) if (job.step() == SaveJob.Step.FAILED) bad.add(job);
        return bad;
    }

    /** Takes a download that did not work out of the list. */
    static void forget(SaveJob job) {
        JOBS.remove(job.videoId, job);
    }

    /** Says in a few words how far a download is, for the notification and the sheet. */
    static String words(SaveJob job) {
        switch (job.step()) {
            case LOADING:
                return "Downloading · " + shortWords(job);
            case NO_INTERNET:
                return shortWords(job) + " · It goes on when the internet is back";
            default:
                return shortWords(job);
        }
    }

    /** The same for the page, where "Downloading now" stands above it already. */
    static String shortWords(SaveJob job) {
        String part = Math.round(job.part() * 100) + " %";
        String bytes = SaveOffer.megabytes(job.loaded()) + " of " + SaveOffer.megabytes(job.size);
        switch (job.step()) {
            case WAITING:
                return "Waiting for the other downloads";
            case NO_INTERNET:
                return "No internet · " + bytes;
            case MAKING:
                return "Making the file · " + part;
            default:
                return part + " · " + bytes;
        }
    }

    /** Called by Android when a download starts, and when "Stop" is tapped in the notification. */
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && STOP.equals(intent.getAction())) for (SaveJob job : running()) job.stop();
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        startForeground(BUSY, busy(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        if (awake == null) {
            awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LocalDesign:download");
            awake.acquire(LONGEST_MS);
        }
        main.removeCallbacks(look);
        main.post(look);
        return START_NOT_STICKY;
    }

    /** Once a second: tells of finished files, shows how far the others are, and ends the service when nothing is left. */
    private void look() {
        for (SaveJob job : JOBS.values()) if (!job.isRunning() && TOLD.add(job)) tell(job);
        if (running().isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }
        getSystemService(NotificationManager.class).notify(BUSY, busy());
        main.postDelayed(look, LOOK_EVERY_MS);
    }

    /** The notification while something is being saved, with a line that grows and a button to stop. */
    private Notification busy() {
        List<SaveJob> jobs = running();
        float all = 0;
        for (SaveJob job : jobs) all += job.part() / jobs.size();
        Intent stop = new Intent(this, DownloadService.class).setAction(STOP);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(Math.round(all * 100) + " % · " + (jobs.size() == 1 ? jobs.get(0).title : jobs.size() + " downloads"))
                .setContentText(jobs.size() == 1 ? words(jobs.get(0)) : "Tap to see them")
                .setProgress(1000, Math.round(all * 1000), false)
                .setContentIntent(PendingIntent.getActivity(this, 0, DownloadsPage.intent(this), PendingIntent.FLAG_IMMUTABLE))
                .addAction(new Notification.Action.Builder(null, "Stop", PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE)).build())
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return builder.build();
    }

    /** Says that a file is ready, where a tap plays it, or that it could not be saved. */
    private void tell(SaveJob job) {
        boolean done = job.step() == SaveJob.Step.DONE;
        if (!done && job.step() != SaveJob.Step.FAILED) return;
        int number = job.videoId.hashCode();
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(done ? android.R.drawable.stat_sys_download_done : android.R.drawable.stat_notify_error)
                .setContentTitle(job.title)
                .setContentText(done ? "Saved in " + job.place() : job.problem())
                .setAutoCancel(true);
        // A tap plays the file, or shows on the Downloads page what went wrong.
        builder.setContentIntent(PendingIntent.getActivity(this, number, done ? SavedPlayer.intent(this, job.file()) : DownloadsPage.intent(this), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        getSystemService(NotificationManager.class).notify(number, builder.build());
    }

    /** Called by newer Androids when the six hours are over. */
    public void onTimeout(int id, int kind) {
        for (SaveJob job : running()) job.stop();
        look();
    }

    /** Lets the phone sleep again. */
    @Override public void onDestroy() {
        main.removeCallbacks(look);
        if (awake != null && awake.isHeld()) awake.release();
        super.onDestroy();
    }

    /** Nobody talks to this service directly. */
    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
