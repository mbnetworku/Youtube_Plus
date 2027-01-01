package app.local.design;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Scanner;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Makes the app start and move faster on devices where Android has not prepared its code. Android prepares
 * an app that was installed from a file only at night, when the device is charged and nobody uses it. A car
 * radio or a projector never comes to that, so there the app stays as slow as at its first start.
 * The app brings a list of the code that is needed most. It gives this list to Android and asks once after every
 * install to prepare the code. Newer Android versions do not allow that question: for them the page "More"
 * has a line that installs the same app again together with the list. Nothing is lost by that.
 */
final class Faster {
    /** In our own file: the install that was already asked for, and the install for which Android said no. */
    private static final String ASKED = "faster_asked", REFUSED = "faster_refused", LIST_THEN = "faster_list";
    /** The start of the app and the first video come first. */
    private static final long WAIT_MS = 45000, MAY_TAKE_MIN = 10;
    /** Prepared code of this app is much bigger than this. */
    private static final long PREPARED_BYTES = 8_000_000;
    private static boolean busy, looked;

    private Faster() {
    }

    /** Asks Android in the background to prepare the code, once after each install. */
    static synchronized void look(Context context) {
        // The app's start calls this several times.
        if (looked) return;
        looked = true;
        SharedPreferences own = context.getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
        long install = installed(context);
        // After real use Android's list is longer. Then it is worth asking once more.
        boolean again = own.getLong(ASKED, 0) == install && own.getLong(REFUSED, 0) != install
                && own.getLong(LIST_THEN, Long.MAX_VALUE) * 13 / 10 < list(context).length();
        if (!again && (own.getLong(ASKED, 0) == install || isPrepared(context))) return;
        Thread thread = new Thread(() -> {
            try {
                Thread.sleep(WAIT_MS);
                if (!again) giveList(context);
                own.edit().putLong(ASKED, install).putLong(LIST_THEN, again ? Long.MAX_VALUE / 13 : list(context).length()).commit();
                boolean done = ask(context);
                if (!done) own.edit().putLong(REFUSED, install).commit();
                Log.i(Setup.TAG, done ? "the app's code is prepared now" : "Android does not prepare the code when the app asks");
            } catch (Exception e) {
                own.edit().putLong(REFUSED, install).commit();
                Log.i(Setup.TAG, "could not ask for prepared code: " + e);
            }
        }, "faster");
        thread.setDaemon(true);
        thread.start();
    }

    /** Our list in the form for this Android version. */
    private static byte[] ownList(Context context) throws Exception {
        String name = Build.VERSION.SDK_INT >= 31 ? "art-profile/baseline.prof" : "dexopt/baseline.prof";
        try (InputStream in = context.getAssets().open(name)) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] part = new byte[1 << 14];
            for (int n; (n = in.read(part)) > 0; ) all.write(part, 0, n);
            return all.toByteArray();
        }
    }

    /** Puts our list where Android 10 and 11 keep the list of this app. Android adds to it what it sees itself. Newer versions do not take the app's question anyway. */
    private static void giveList(Context context) {
        if (Build.VERSION.SDK_INT >= 31) return;
        try {
            byte[] own = ownList(context);
            File there = list(context);
            if (there.length() < own.length) Files.write(there.toPath(), own);
        } catch (Exception e) {
            // Then only the list that Android has made itself counts.
            Log.i(Setup.TAG, "could not give the list to Android: " + e);
        }
    }

    /** Asks Android's own service. True when it did the work. */
    private static boolean ask(Context context) throws Exception {
        Process asking = new ProcessBuilder("/system/bin/cmd", "package", "compile", "-m", "speed-profile", "-f", context.getPackageName())
                .redirectErrorStream(true).start();
        asking.getOutputStream().close();
        String answer;
        try (Scanner text = new Scanner(asking.getInputStream(), "UTF-8").useDelimiter("\\A")) {
            answer = text.hasNext() ? text.next().trim() : "";
        }
        if (!asking.waitFor(MAY_TAKE_MIN, TimeUnit.MINUTES)) asking.destroy();
        return answer.contains("Success") && isPrepared(context);
    }

    /** True when the line on the page "More" can help: the code is not prepared, and Android said no to the app's own question. */
    static boolean canHelp(Context context) {
        SharedPreferences own = context.getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
        return own.getLong(REFUSED, 0) == installed(context) && !isPrepared(context);
    }

    /** When the app was installed or updated last. */
    private static long installed(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.lastUpdateTime;
        } catch (Exception e) {
            return 0;
        }
    }

    /** True when Android has prepared code for this app. Older Android versions do not let the app list this folder, so it looks for each kind of device by name. */
    private static boolean isPrepared(Context context) {
        File folder = new File(new File(context.getApplicationInfo().sourceDir).getParentFile(), "oat");
        for (String kind : new String[] {"arm", "arm64", "x86", "x86_64"}) {
            if (new File(folder, kind + "/base.odex").length() > PREPARED_BYTES) return true;
        }
        return false;
    }

    /** Android's list of the code that this app needs. */
    private static File list(Context context) {
        return new File("/data/misc/profiles/cur/" + android.os.Process.myUid() / 100000 + "/" + context.getPackageName() + "/primary.prof");
    }

    /** Installs the same app again with the list beside it. Android asks the user once. The app closes at the end. */
    static void installAgain(Activity activity) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            try {
                PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(activity.getPackageName());
                int id = installer.createSession(params);
                try (PackageInstaller.Session session = installer.openSession(id)) {
                    File app = new File(activity.getApplicationInfo().sourceDir);
                    try (InputStream in = new FileInputStream(app); OutputStream out = session.openWrite("base.apk", 0, app.length())) {
                        byte[] part = new byte[1 << 16];
                        for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
                        session.fsync(out);
                    }
                    byte[] list = packed(ownList(activity));
                    try (OutputStream out = session.openWrite("base.dm", 0, list.length)) {
                        out.write(list);
                        session.fsync(out);
                    }
                    session.commit(answerTo(activity, id));
                }
            } catch (Throwable t) {
                busy = false;
                Log.e(Setup.TAG, "could not install again", t);
            }
        }, "faster-install").start();
    }

    /** The list in the form in which Android's installer wants it. */
    private static byte[] packed(byte[] list) throws Exception {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(all)) {
            zip.putNextEntry(new ZipEntry("primary.prof"));
            zip.write(list);
            zip.closeEntry();
        }
        return all.toByteArray();
    }

    /** Shows Android's question when it comes. */
    private static android.content.IntentSender answerTo(Activity activity, int id) {
        Context app = activity.getApplicationContext();
        String action = app.getPackageName() + ".FASTER";
        BroadcastReceiver receiver = new BroadcastReceiver() {
            /** Android asks the user, or says that it did not work. */
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent question = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (question != null) activity.startActivity(question);
                    return;
                }
                app.unregisterReceiver(this);
                busy = false;
                Log.i(Setup.TAG, "install again: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            }
        };
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, new IntentFilter(action), Context.RECEIVER_NOT_EXPORTED);
        else app.registerReceiver(receiver, new IntentFilter(action));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        return PendingIntent.getBroadcast(app, id, new Intent(action).setPackage(app.getPackageName()), flags).getIntentSender();
    }
}
