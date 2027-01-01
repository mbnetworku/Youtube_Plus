package app.local.design;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ConfigurationInfo;
import android.content.pm.FeatureInfo;
import android.content.res.Configuration;
import android.os.Build;
import android.telephony.TelephonyManager;
import android.util.DisplayMetrics;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.TimeZone;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Makes this phone known to Google, which every Android phone does before an account can be added.
 * Google answers with a number for the phone, and every later request for a key names this number.
 * Serial number, IMEI and network address of the phone are not sent.
 *
 * What is sent and how follows the open source project microG (GmsCore), Copyright 2013-2025 microG
 * Project Team, licensed under the Apache License, Version 2.0. You may obtain a copy of the License at
 * http://www.apache.org/licenses/LICENSE-2.0 . This version was written anew and shortened for this app.
 */
final class CheckIn {
    private static final String SERVER = "https://android.clients.google.com/checkin";
    /** The saved file: the phone's number ("id"), its password ("security"), Google's "digest" and "time", and when it was "done". */
    private static final String FILE = "phone";
    private static final String FIRST_DIGEST = "1-929a0dca0eee55513280171a8585da7dcd3700f8";
    /** After this time the phone reports again, so that Google does not forget it. */
    private static final long AGAIN_AFTER_MS = 5L * 24 * 60 * 60 * 1000;
    private static boolean reporting;

    private CheckIn() {
    }

    /** The number that Google gave this phone, or 0 when it has none yet. */
    static long phone(Context context) {
        return hex(Safe.read(context, FILE), "id");
    }

    /** Makes the phone known if it is not yet, and waits for it. */
    static synchronized void ensure(Context context) throws IOException {
        if (phone(context) == 0) run(context, Collections.emptyList());
    }

    /** Reports to Google which accounts are on this phone. Called after a sign-in, and every few days. */
    static void report(Context context) throws IOException {
        List<String> accounts = new ArrayList<>();
        for (JSONObject account : Accounts.all(context)) {
            String email = account.optString("email");
            try {
                String session = GoogleKeys.session(context, email, account.optString("key"));
                if (session == null) continue;
                accounts.add("[" + email + "]");
                accounts.add(session);
            } catch (GoogleKeys.Refused e) {
                Log.i(Setup.TAG, "an account is left out of the check-in: " + e.getMessage());
            }
        }
        run(context, accounts);
    }

    /** Reports again in the background when the last time is long ago. */
    static void reportSometimes(Context context) {
        if (reporting || Math.abs(System.currentTimeMillis() - Safe.read(context, FILE).optLong("done")) < AGAIN_AFTER_MS) return;
        reporting = true;
        new Thread(() -> {
            try {
                report(context);
            } catch (IOException e) {
                Log.i(Setup.TAG, "check-in did not work this time: " + e);
            }
            reporting = false;
        }, "check-in").start();
    }

    /** Sends the description of the phone and keeps Google's answer. */
    private static synchronized void run(Context context, List<String> accounts) throws IOException {
        JSONObject phone = Safe.read(context, FILE);
        long id = hex(phone, "id"), security = hex(phone, "security");
        Message request = new Message().number(2, id).text(3, phone.optString("digest", FIRST_DIGEST))
                .part(4, about(context, id, phone.optLong("time"))).text(6, Locale.getDefault().toString())
                .number(7, new Random().nextLong());
        if (accounts.isEmpty()) request.text(11, "");
        for (String part : accounts) request.text(11, part);
        request.text(12, TimeZone.getDefault().getID());
        if (security != 0) request.fixed(13, security);
        request.number(14, 3).text(15, "71Q6Rn2DDZl1zPDVaaeEHItd").part(18, screenAndParts(context)).number(20, security != 0 ? 1 : 0);
        try {
            learn(send(request.bytes()), phone);
            if (hex(phone, "id") == 0) throw new IOException("Google gave no number");
            phone.put("done", System.currentTimeMillis());
        } catch (JSONException e) {
            throw new IOException(e);
        }
        Safe.write(context, FILE, phone);
        Log.i(Setup.TAG, "check-in done");
    }

    /** The software of the phone, and the network it is in. */
    private static Message about(Context context, long id, long lastTime) {
        Message build = new Message().text(1, Build.FINGERPRINT).text(2, Build.HARDWARE).text(3, Build.BRAND)
                .text(4, Build.getRadioVersion()).text(5, Build.BOOTLOADER).text(6, "android-google")
                .number(7, Build.TIME / 1000).text(9, Build.DEVICE).number(10, Build.VERSION.SDK_INT)
                .text(11, Build.MODEL).text(12, Build.MANUFACTURER).text(13, Build.PRODUCT).number(14, 0);
        Message event = new Message().text(1, id == 0 ? "event_log_start" : "system_update")
                .text(2, id == 0 ? null : "1536,0,-1,NULL").number(3, System.currentTimeMillis());
        TelephonyManager network = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
        String operator = network == null ? "" : network.getNetworkOperator(), sim = network == null ? "" : network.getSimOperator();
        boolean roaming = network != null && network.isNetworkRoaming();
        return new Message().part(1, build).number(2, lastTime).part(3, event)
                .text(6, operator == null || operator.isEmpty() ? null : operator).text(7, sim == null || sim.isEmpty() ? null : sim)
                .text(8, roaming ? "mobile-roaming" : "mobile-notroaming").number(9, 0);
    }

    /** The screen, the parts and the languages of the phone. */
    private static Message screenAndParts(Context context) {
        ConfigurationInfo parts = ((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE)).getDeviceConfigurationInfo();
        Configuration now = context.getResources().getConfiguration();
        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        Message all = new Message().number(1, parts.reqTouchScreen).number(2, parts.reqKeyboardType).number(3, parts.reqNavigation)
                .number(4, now.screenLayout & Configuration.SCREENLAYOUT_SIZE_MASK)
                .number(5, (parts.reqInputFeatures & ConfigurationInfo.INPUT_FEATURE_HARD_KEYBOARD) != 0 ? 1 : 0)
                .number(6, (parts.reqInputFeatures & ConfigurationInfo.INPUT_FEATURE_FIVE_WAY_NAV) != 0 ? 1 : 0)
                .number(7, screen.densityDpi).number(8, parts.reqGlEsVersion);
        all.texts(9, sorted(context.getPackageManager().getSystemSharedLibraryNames()));
        List<String> features = new ArrayList<>();
        for (FeatureInfo feature : context.getPackageManager().getSystemAvailableFeatures()) {
            if (feature.name != null) features.add(feature.name);
        }
        Collections.sort(features);
        all.texts(10, features);
        for (String kind : Build.SUPPORTED_ABIS) all.text(11, kind);
        all.number(12, screen.widthPixels).number(13, screen.heightPixels);
        List<String> languages = new ArrayList<>();
        for (String language : sorted(context.getAssets().getLocales())) languages.add(language.replace("-", "_"));
        return all.texts(14, languages);
    }

    /** A list of texts in the order of the alphabet. */
    private static List<String> sorted(String[] texts) {
        List<String> list = new ArrayList<>();
        if (texts != null) Collections.addAll(list, texts);
        Collections.sort(list);
        return list;
    }

    /** Sends the request packed, and returns the unpacked answer. */
    private static byte[] send(byte[] request) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(SERVER).openConnection();
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/x-protobuffer");
            connection.setRequestProperty("Content-Encoding", "gzip");
            connection.setRequestProperty("Accept-Encoding", "gzip");
            connection.setRequestProperty("User-Agent", "Android-Checkin/2.0 (" + Build.DEVICE + " " + Build.ID + "); gzip");
            try (OutputStream out = new GZIPOutputStream(connection.getOutputStream())) {
                out.write(request);
            }
            if (connection.getResponseCode() != 200) throw new IOException("check-in: " + connection.getResponseCode());
            InputStream in = connection.getInputStream();
            return GoogleKeys.all("gzip".equals(connection.getContentEncoding()) ? new GZIPInputStream(in) : in);
        } finally {
            connection.disconnect();
        }
    }

    /** Takes the phone's number, its password and the time out of Google's answer. */
    private static void learn(byte[] answer, JSONObject phone) throws IOException, JSONException {
        ByteBuffer in = ByteBuffer.wrap(answer).order(ByteOrder.LITTLE_ENDIAN);
        while (in.hasRemaining()) {
            long tag = number(in);
            int field = (int) (tag >>> 3);
            switch ((int) (tag & 7)) {
                case 0:
                    long number = number(in);
                    if (field == 3) phone.put("time", number);
                    break;
                case 1:
                    long value = in.getLong();
                    if (field == 7) phone.put("id", Long.toHexString(value));
                    if (field == 8) phone.put("security", Long.toHexString(value));
                    break;
                case 2:
                    byte[] part = new byte[(int) number(in)];
                    in.get(part);
                    if (field == 4) phone.put("digest", new String(part, StandardCharsets.UTF_8));
                    break;
                case 5:
                    in.getInt();
                    break;
                default:
                    throw new IOException("unknown form of answer");
            }
        }
    }

    /** Reads one number of an answer: seven bits of it in each byte. */
    private static long number(ByteBuffer in) {
        long number = 0;
        for (int shift = 0; ; shift += 7) {
            byte part = in.get();
            number |= (long) (part & 127) << shift;
            if (part >= 0) return number;
        }
    }

    /** A number that is saved as text in the form that Google's servers use, or 0. */
    private static long hex(JSONObject phone, String name) {
        return Long.parseUnsignedLong(phone.optString(name, "0"), 16);
    }

    /** Writes a message in Google's compact form (protobuf): each value behind the number of its field. */
    private static final class Message {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        /** Adds a whole number, or yes (1) and no (0). */
        Message number(int field, long value) {
            write((long) field << 3);
            write(value);
            return this;
        }

        /** Adds a number that always takes eight bytes. */
        Message fixed(int field, long value) {
            write((long) field << 3 | 1);
            for (int i = 0; i < 8; i++) out.write((int) (value >>> (8 * i)));
            return this;
        }

        /** Adds a text, if there is one. */
        Message text(int field, String value) {
            return value == null ? this : bytes(field, value.getBytes(StandardCharsets.UTF_8));
        }

        /** Adds several texts under the same number. */
        Message texts(int field, List<String> values) {
            for (String value : values) text(field, value);
            return this;
        }

        /** Adds another message inside this one. */
        Message part(int field, Message inner) {
            return bytes(field, inner.bytes());
        }

        /** Adds bytes behind their length. */
        private Message bytes(int field, byte[] value) {
            write((long) field << 3 | 2);
            write(value.length);
            out.write(value, 0, value.length);
            return this;
        }

        /** Writes one number with seven bits in each byte. */
        private void write(long number) {
            for (; (number & ~127L) != 0; number >>>= 7) out.write((int) (number & 127 | 128));
            out.write((int) number);
        }

        /** The finished message. */
        byte[] bytes() {
            return out.toByteArray();
        }
    }
}
