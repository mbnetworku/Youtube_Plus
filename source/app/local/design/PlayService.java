package app.local.design;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * Lets a saved song go on when the app is closed or the screen is off. Android wants a notification for that: it shows
 * the song with its cover, and has buttons for pause, next and previous. Videos do not need it, they pause.
 */
public final class PlayService extends Service {
    private static final String CHANNEL = "local_design_player";
    private static final String BEFORE = "before", TOGGLE = "toggle", NEXT = "next", CLOSE = "close";
    private static final int NUMBER = 0x10CA2;

    private static PlayService running;
    /** True while Android knows that this must not be stopped. */
    private boolean inFront;

    /** Called after every change of the player: shows it, or ends the service when there is no song any more. */
    static void refresh(Context context) {
        Playback now = Playback.now();
        if (running != null) running.show();
        else if (now != null && now.isSound() && now.isWanted()) {
            try {
                context.startForegroundService(new Intent(context, PlayService.class));
            } catch (RuntimeException e) {
                // The song still plays, Android may only stop it in the background.
                Log.w(Setup.TAG, "no service for the song", e);
            }
        }
    }

    /** Called by Android at the start, and when a button of the notification is tapped. */
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        running = this;
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL, "Playing songs", NotificationManager.IMPORTANCE_LOW));
        // Android wants to see the notification after every start, whatever happens next.
        startForeground(NUMBER, notification(Playback.now()), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        inFront = true;
        String wish = intent == null ? null : intent.getAction();
        Playback now = Playback.now();
        if (CLOSE.equals(wish)) Playback.close();
        else if (now != null && TOGGLE.equals(wish)) now.toggle();
        else if (now != null && NEXT.equals(wish)) now.step(1);
        else if (now != null && BEFORE.equals(wish)) now.step(-1);
        show();
        return START_NOT_STICKY;
    }

    /** Brings the notification up to date. While the song waits, the user can wipe it away. */
    private void show() {
        Playback now = Playback.now();
        NotificationManager notifications = getSystemService(NotificationManager.class);
        if (now == null || !now.isSound()) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            notifications.cancel(NUMBER);
            inFront = false;
            // A song that is started now gets a new service.
            running = null;
            stopSelf();
            return;
        }
        try {
            if (now.isWanted()) {
                startForeground(NUMBER, notification(now), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                inFront = true;
                return;
            }
        } catch (RuntimeException e) {
            Log.w(Setup.TAG, "the song plays without protection", e);
        }
        if (inFront) stopForeground(STOP_FOREGROUND_DETACH);
        inFront = false;
        notifications.notify(NUMBER, notification(now));
    }

    /** The notification with the song and its buttons. */
    private Notification notification(Playback now) {
        Notification.Builder builder = new Notification.Builder(this, CHANNEL).setSmallIcon(picture("yt_outline_music_black_24", android.R.drawable.ic_media_play))
                .setShowWhen(false).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if (now == null) return builder.build();
        SavedFile file = now.file();
        PendingIntent page = PendingIntent.getActivity(this, 0, SavedPlayer.look(this, file.uri), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return builder.setContentTitle(file.title).setContentText(file.channel).setLargeIcon(now.cover()).setContentIntent(page).setDeleteIntent(wish(CLOSE))
                .addAction(button("yt_fill_experimental_skip_previous_black_24", android.R.drawable.ic_media_previous, "Previous", BEFORE))
                .addAction(now.isWanted() ? button("yt_fill_experimental_pause_black_24", android.R.drawable.ic_media_pause, "Pause", TOGGLE)
                        : button("yt_fill_experimental_play_black_24", android.R.drawable.ic_media_play, "Play", TOGGLE))
                .addAction(button("yt_fill_experimental_skip_next_black_24", android.R.drawable.ic_media_next, "Next", NEXT))
                .setStyle(new Notification.MediaStyle().setMediaSession(now.token()).setShowActionsInCompactView(0, 1, 2))
                .setOngoing(now.isWanted()).build();
    }

    /** One of the app's own icons, or Android's when the app does not have it. */
    private Icon picture(String name, int other) {
        int number = getResources().getIdentifier(name, "drawable", getPackageName());
        return Icon.createWithResource(this, number == 0 ? other : number);
    }

    /** One button of the notification. */
    private Notification.Action button(String icon, int other, String name, String wish) {
        return new Notification.Action.Builder(picture(icon, other), name, wish(wish)).build();
    }

    /** What Android sends back to this service when a button is tapped. */
    private PendingIntent wish(String wish) {
        return PendingIntent.getForegroundService(this, 0, new Intent(this, PlayService.class).setAction(wish), PendingIntent.FLAG_IMMUTABLE);
    }

    /** The user has wiped the app away: a playing song goes on, a waiting one is over. */
    @Override public void onTaskRemoved(Intent root) {
        Playback now = Playback.now();
        if (now != null && !now.isWanted()) Playback.close();
    }

    /** Android or the app has ended the service. */
    @Override public void onDestroy() {
        if (running == this) running = null;
        super.onDestroy();
    }

    /** Nobody talks to this service directly. */
    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
