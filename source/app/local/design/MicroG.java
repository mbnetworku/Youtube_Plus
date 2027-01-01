package app.local.design;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.IntentSender;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Process;
import android.util.Log;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * The helper app MicroG. This app plays videos and signs in without it, but the user can still choose it:
 * the official MicroG file is inside this app, and one button on the sign-in screen installs it (Android
 * asks the user first). Then MicroG's own sign-in opens, and the app starts again.
 */
final class MicroG {
    private static final String NAME = "app.morphe.android.gms", OLD_NAME = "app.revanced.android.gms";
    /** The MicroG file inside this app, and its version number. Change both together. */
    private static final String FILE = "microg.apk";
    private static final long FILE_VERSION = 255070366L;
    /** Saved once MicroG's sign-in was opened, so that it does not open a second time. */
    private static final String SIGN_IN_OPENED = "sign_in_opened";
    /** True while an install that was started here is running. */
    private static boolean busy;

    private MicroG() {
    }

    /** True when the MicroG file is inside this app. The app file for 32-bit devices has none: MicroG does not run there. */
    static boolean isIncluded(Context context) {
        try (InputStream file = context.getAssets().open(FILE)) {
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /** True when MicroG is missing and can be put in from here. The one inside this app only runs on devices with a 64-bit system. */
    static boolean canBeAdded(Context context) {
        return isMissing(context) && isIncluded(context) && java.util.Arrays.asList(android.os.Build.SUPPORTED_64_BIT_ABIS).contains("arm64-v8a");
    }

    /** True when MicroG is not on this phone. */
    static boolean isMissing(Context context) {
        return version(context, NAME) < 0;
    }

    /** True when this phone has the MicroG that is inside this app, or a newer one. */
    static boolean isUpToDate(Context context) {
        return version(context, NAME) >= FILE_VERSION;
    }

    /**
     * True while Android is still working on our MicroG install. In that time MicroG is already in
     * the list of apps, but it cannot start yet, and YouTube would close.
     */
    static boolean isInstalling(Context context) {
        if (busy) return true;
        try {
            for (PackageInstaller.SessionInfo session : context.getPackageManager().getPackageInstaller().getMySessions()) {
                if (NAME.equals(session.getAppPackageName()) && session.isCommitted()) return true;
            }
        } catch (RuntimeException e) {
            Log.e(Setup.TAG, "could not read the installs", e);
        }
        return false;
    }

    /** Installs the included MicroG. The screen shows that it is running, and hears how it ended. */
    static void install(SignInScreen screen) {
        if (busy) return;
        busy = true;
        own(screen).edit().remove(SIGN_IN_OPENED).commit();
        // On a second thread, so that the screen does not freeze while the file is copied.
        new Thread(() -> {
            try {
                copyToInstaller(screen);
            } catch (Throwable t) {
                Log.e(Setup.TAG, "MicroG install failed", t);
                screen.runOnUiThread(() -> ended(screen, false, t.getMessage()));
            }
        }, "microg-install").start();
    }

    /** For an install that was started before the app was closed: looks twice a second until it is finished. */
    static void waitFor(SignInScreen screen) {
        if (busy) return;
        screen.getWindow().getDecorView().postDelayed(() -> {
            if (screen.isDestroyed()) return;
            if (isInstalling(screen)) waitFor(screen);
            else ended(screen, !isMissing(screen), null);
        }, 500);
    }

    /** The install is over. Goes on with MicroG's sign-in, or tells the screen why there is no MicroG. */
    private static void ended(SignInScreen screen, boolean installed, String reason) {
        busy = false;
        if (screen.isDestroyed()) return;
        if (installed) next(screen);
        else screen.microGMissing(reason);
    }

    /** Hands the included file to Android's installer. */
    private static void copyToInstaller(SignInScreen screen) throws Exception {
        PackageInstaller installer = screen.getPackageManager().getPackageInstaller();
        // Remove what an earlier, unfinished try left behind.
        for (PackageInstaller.SessionInfo old : installer.getMySessions()) installer.abandonSession(old.getSessionId());
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(NAME);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = screen.getAssets().open(FILE);
                 OutputStream out = session.openWrite("base.apk", 0, -1)) {
                byte[] part = new byte[1 << 16];
                for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
                session.fsync(out);
            }
            session.commit(listen(screen, id));
        }
    }

    /** Listens to Android's installer, and returns the address that it must report to. */
    private static IntentSender listen(SignInScreen screen, int id) {
        final Context app = screen.getApplicationContext();
        String action = app.getPackageName() + ".MICROG_INSTALL";
        BroadcastReceiver receiver = new BroadcastReceiver() {
            /** Android wants the user to confirm, or the install is finished. */
            @Override
            public void onReceive(Context context, Intent intent) {
                int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm != null) screen.startActivity(confirm);
                    return;
                }
                app.unregisterReceiver(this);
                // When the user said no, no reason is needed.
                ended(screen, status == PackageInstaller.STATUS_SUCCESS, status == PackageInstaller.STATUS_FAILURE_ABORTED
                        ? null : intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            }
        };
        IntentFilter filter = new IntentFilter(action);
        if (Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            app.registerReceiver(receiver, filter);
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        return PendingIntent.getBroadcast(app, id, new Intent(action).setPackage(app.getPackageName()), flags)
                .getIntentSender();
    }

    /** MicroG is there: opens its sign-in one time, and after that the app. */
    static void next(Activity activity) {
        SharedPreferences own = own(activity);
        // The new MicroG copies the account from an old one, so then no sign-in is needed.
        if (!own.getBoolean(SIGN_IN_OPENED, false) && version(activity, OLD_NAME) < 0) {
            own.edit().putBoolean(SIGN_IN_OPENED, true).commit();
            try {
                activity.startActivity(new Intent(NAME + ".auth.login.LOGIN").setPackage(NAME));
                return;
            } catch (RuntimeException e) {
                Log.e(Setup.TAG, "could not open MicroG's sign-in", e);
            }
        }
        // The app only looks for MicroG while it starts, so it must start anew.
        stopApp(activity);
        startApp(activity);
    }

    /**
     * Ends what is still running of the app itself. The sign-in screen has its own process (see the
     * manifest) and goes on: while MicroG is being installed, Android closes every process that
     * already uses it, and YouTube's own code tries that at once.
     */
    static void stopApp(Context context) {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RunningAppProcessInfo> running = manager.getRunningAppProcesses();
        if (running == null) return;
        for (ActivityManager.RunningAppProcessInfo one : running) {
            if (one.uid == Process.myUid() && one.pid != Process.myPid()) Process.killProcess(one.pid);
        }
    }

    /** Starts the app from its first page and closes this screen. */
    static void startApp(Activity activity) {
        Intent start = activity.getPackageManager().getLaunchIntentForPackage(activity.getPackageName());
        if (start != null) activity.startActivity(Intent.makeRestartActivityTask(start.getComponent()));
        activity.finish();
    }

    /** The version number of an app on this phone, or -1 when it is not installed. */
    private static long version(Context context, String app) {
        try {
            return context.getPackageManager().getPackageInfo(app, 0).getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            return -1;
        }
    }

    /** Our own small settings file. */
    private static SharedPreferences own(Context context) {
        return context.getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
    }
}
