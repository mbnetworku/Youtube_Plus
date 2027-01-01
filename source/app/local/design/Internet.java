package app.local.design;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Looper;
import android.util.Log;

import app.morphe.extension.shared.Utils;

/**
 * Knows whether the internet is there, and when it last went away, came back, or moved between Wi-Fi
 * and mobile. Phones lose it for a few seconds all the time. When that happened while a video was
 * being fetched, the app gave up at once, and the video did not start even when the internet was back.
 * An object of this class stands for one video that is being fetched, and says when to ask again.
 */
public final class Internet {
    /** How long to wait for the internet. It must be less than 20 seconds: then the player gives up. */
    private static final long MAY_WAIT_MS = 15000;
    /** So shortly after the internet is back, asking can still fail. */
    private static final long JUST_BACK_MS = 3000;
    private static final long LOOK_EVERY_MS = 250;

    /** When the internet last went away, came back or moved (clock time). */
    private static volatile long changedAt;

    /** When this video was asked for first, and when the last try began (clock time). */
    private final long firstTry = System.currentTimeMillis();
    private long lastTry = firstTry;

    private Internet() {
    }

    /** Starts to note when the internet changes. Called once when the app starts. */
    static void listen(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        manager.registerDefaultNetworkCallback(new Changes(manager.getActiveNetwork()));
    }

    /** True when the internet went away, came back or moved after this moment (clock time). */
    public static boolean changedSince(long moment) {
        return changedAt > moment;
    }

    /** Called before a video is fetched. */
    public static Internet begin() {
        return new Internet();
    }

    /**
     * Called when the video could not be fetched. If the internet was away, this waits until it is
     * back and returns true: ask again. If nothing was wrong with it, asking again would not help.
     */
    public boolean again() {
        if (Utils.isNetworkConnected() && changedAt < lastTry - JUST_BACK_MS) return false;
        if (!waitUntil(firstTry + MAY_WAIT_MS)) return false;
        lastTry = System.currentTimeMillis();
        Log.i(Setup.TAG, "the internet was away, fetching the video again");
        return true;
    }

    /** True when the internet is there, or comes back within 15 seconds. Never waits on the main thread, the app would freeze. */
    public static boolean isThereSoon() {
        if (Utils.isNetworkConnected()) return true;
        return Looper.myLooper() != Looper.getMainLooper() && waitUntil(System.currentTimeMillis() + MAY_WAIT_MS);
    }

    /** Waits a moment, and then until the internet is there. False when that takes too long or the video is not wanted any more. */
    private static boolean waitUntil(long end) {
        try {
            do {
                if (System.currentTimeMillis() >= end) return false;
                Thread.sleep(LOOK_EVERY_MS);
            } while (!Utils.isNetworkConnected());
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Android tells this object each time the internet changes. */
    private static final class Changes extends ConnectivityManager.NetworkCallback {
        /** The connection that is in use, or null when there is none. */
        private Network current;

        Changes(Network current) {
            this.current = current;
        }

        /** A connection is there. Android also says this once at the start, about the one that we already know. */
        @Override public void onAvailable(Network network) {
            if (!network.equals(current)) changedAt = System.currentTimeMillis();
            current = network;
        }

        /** The connection is gone. */
        @Override public void onLost(Network network) {
            changedAt = System.currentTimeMillis();
            current = null;
        }
    }
}
