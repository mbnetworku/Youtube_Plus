package app.local.design;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;

import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;

/**
 * Knows whether there is a newer version of YouTube Plus. Twice a day at most it reads one small public text file
 * with the newest version and what is new in it. It sends nothing about the user, and never loads or installs an
 * app by itself: the message (see UpdateNote) and the line on the page "More" only let the browser load the file.
 */
public final class Updates {
    /** The version of YouTube Plus itself. Before publishing it is checked that it is the version that is given to people. */
    public static final String VERSION = "1.6";

    private static final String NEWEST = "https://raw.githubusercontent.com/mbnetworku/Youtube_Plus/main/version.json";
    /** Opens when the app was built without the file with the address for downloading. */
    private static final String PUBLIC_PAGE = "https://github.com/mbnetworku/Youtube_Plus";
    /** The file in the app with the address of the newest app file. */
    private static final String ADDRESS_FILE = "download_page.txt";
    private static final String NAME = "update_version", NEWS = "update_news", LOOKED = "update_looked";
    private static final long PAUSE_MS = 12 * 60 * 60 * 1000L;
    /** The start of the app and the first video come first. */
    private static final int WAIT_MS = 20000;
    private static final int TIMEOUT_MS = 10000, MOST_NEWS = 400;

    private static boolean looking;

    private Updates() {
    }

    /** Looks for a newer version in the background, if the last look was long enough ago. */
    static synchronized void look(Context context) {
        SharedPreferences own = own(context);
        long ago = System.currentTimeMillis() - own.getLong(LOOKED, 0);
        if (looking || ago >= 0 && ago < PAUSE_MS) return;
        looking = true;
        Thread thread = new Thread(() -> {
            try {
                Thread.sleep(WAIT_MS);
                read(own);
                UpdateNote.soon(context);
            } catch (Exception e) {
                // Without internet it looks again at the next start.
                Log.i(Setup.TAG, "could not look for a newer version: " + e);
            } finally {
                looking = false;
            }
        }, "updates");
        thread.setDaemon(true);
        thread.start();
    }

    /** Reads the public file and remembers what it says. */
    private static void read(SharedPreferences own) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(NEWEST).openConnection();
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        try (Scanner text = new Scanner(connection.getInputStream(), "UTF-8").useDelimiter("\\A")) {
            JSONObject newest = new JSONObject(text.next());
            String version = newest.getString("version"), news = newest.optString("news").trim();
            if (!version.matches("\\d{1,4}(\\.\\d{1,4}){0,3}")) throw new IllegalArgumentException("no version");
            if (news.length() > MOST_NEWS) news = news.substring(0, MOST_NEWS) + "…";
            own.edit().putString(NAME, version).putString(NEWS, news).putLong(LOOKED, System.currentTimeMillis()).apply();
            Log.i(Setup.TAG, "newest version: " + version + ", this one: " + VERSION);
        } finally {
            connection.disconnect();
        }
    }

    /** The newer version that is ready, or null when this one is the newest. */
    public static String ready(Context context) {
        String version = own(context).getString(NAME, VERSION);
        return isNewer(version, VERSION) ? version : null;
    }

    /** What is new in the version that is ready. */
    static String news(Context context) {
        return own(context).getString(NEWS, "");
    }

    /** Lets the browser load the newest app file. It is not installed by itself. */
    static void open(Context context) {
        String address = PUBLIC_PAGE;
        try (Scanner text = new Scanner(context.getAssets().open(ADDRESS_FILE), "UTF-8")) {
            address = text.next();
        } catch (Exception e) {
            Log.i(Setup.TAG, "no own address for downloading");
        }
        // Devices with a 32-bit system get the small file that is made for them.
        if (Light.isOn()) address = address.replace("YouTube-Plus.apk", "YouTube-Plus-32bit.apk");
        context.getApplicationContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** Compares two versions number by number, so that 1.10 is newer than 1.9. */
    static boolean isNewer(String one, String other) {
        String[] a = one.split("\\."), b = other.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? Integer.parseInt(a[i]) : 0, y = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    /** Our own small settings file. */
    private static SharedPreferences own(Context context) {
        return context.getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
    }
}
