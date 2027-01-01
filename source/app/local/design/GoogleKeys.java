package app.local.design;

import android.content.Context;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Asks Google's sign-in server for keys: the lasting key of an account right after the user has signed
 * in on Google's page, and later the short keys that YouTube shows with its requests. Nothing of a
 * request or an answer is ever written to the log.
 *
 * The requests follow the open source project microG (GmsCore), Copyright 2013-2025 microG Project Team,
 * licensed under the Apache License, Version 2.0. You may obtain a copy of the License at
 * http://www.apache.org/licenses/LICENSE-2.0 . This version was written anew and shortened for this app.
 */
final class GoogleKeys {
    private static final String SERVER = "https://android.googleapis.com/auth";
    /** The names under which Google knows its own services, and the YouTube app that this app is made from. */
    private static final String SERVICES = "com.google.android.gms", FRAMEWORK = "com.google.android.gsf",
            SERVICES_SIGNATURE = "38918a453d07199354f8b19af05ec6562ced5788";
    private static final String YOUTUBE = "com.google.android.youtube",
            YOUTUBE_SIGNATURE = "24bb24c05e47e0aefa68a58a766179d9b613a600";
    /** The version of Google's services that the requests are written for. */
    static final int SERVICES_VERSION = 255070000;

    private GoogleKeys() {
    }

    /** Google said no. The message is Google's own word for the reason, for example "BadAuthentication". */
    static final class Refused extends IOException {
        Refused(String reason) {
            super(reason);
        }
    }

    /** Trades the one-time code of Google's sign-in page for the account ("Email") and its lasting key ("Token"). */
    static Map<String, String> exchange(Context context, String code) throws IOException {
        Map<String, String> ask = request(context, SERVICES, SERVICES_SIGNATURE);
        ask.put("service", "ac2dm");
        ask.put("Token", code);
        ask.put("get_accountid", "1");
        ask.put("ACCESS_TOKEN", "1");
        ask.put("droidguard_results", "null");
        ask.put("add_account", "1");
        return send(ask);
    }

    /** Uses the lasting key for the first time, as Android does right after a sign-in. The answer names the account's number. */
    static Map<String, String> confirm(Context context, String email, String key) throws IOException {
        Map<String, String> ask = request(context, SERVICES, SERVICES_SIGNATURE);
        ask.put("Email", email);
        ask.put("service", "ac2dm");
        ask.put("Token", key);
        ask.put("system_partition", "1");
        ask.put("get_accountid", "1");
        ask.put("droidguard_results", "null");
        ask.put("has_permission", "1");
        ask.put("add_account", "1");
        return send(ask);
    }

    /** A sign that the account is on this phone, for the check-in. Null when Google gives none. */
    static String session(Context context, String email, String key) throws IOException {
        Map<String, String> ask = request(context, FRAMEWORK, SERVICES_SIGNATURE);
        ask.put("Email", email);
        ask.put("service", "ac2dm");
        ask.put("Token", key);
        ask.put("has_permission", "1");
        return send(ask).get("LSID");
    }

    /**
     * Asks for a short key for YouTube ("Auth", and until when it works in "Expiry").
     *
     * @param channelKind 0, or the kind of channel that the account acts for, and channel its number
     * @param inFront     false when the app asks in the background
     */
    static Map<String, String> forYouTube(Context context, String email, String key, String scope,
                                          int channelKind, String channel, boolean inFront) throws IOException {
        Map<String, String> ask = request(context, YOUTUBE, YOUTUBE_SIGNATURE);
        ask.put("Email", email);
        ask.put("service", scope);
        ask.put("source", "android");
        ask.put("Token", key);
        if (channelKind != 0) ask.put("delegation_type", String.valueOf(channelKind));
        if (channel != null) ask.put("delegatee_user_id", channel);
        ask.put("oauth2_foreground", inFront ? "1" : "0");
        try {
            Map<String, String> answer = send(ask);
            if (answer.get("Auth") != null) return answer;
        } catch (Refused e) {
            if (!"NeedPermission".equals(e.getMessage())) throw e;
        }
        // Google wants to know that the user agrees. They did, by signing in to this app.
        ask.put("has_permission", "1");
        Map<String, String> answer = send(ask);
        if (answer.get("Auth") == null) throw new Refused("NeedPermission");
        return answer;
    }

    /** The part that is the same in every request: who asks, from which phone, in which language. */
    private static Map<String, String> request(Context context, String app, String signature) {
        Locale locale = Locale.getDefault();
        String country = locale.getCountry().toLowerCase(Locale.US);
        Map<String, String> ask = new LinkedHashMap<>();
        ask.put("app", app);
        ask.put("client_sig", signature);
        ask.put("callerPkg", app);
        ask.put("callerSig", signature);
        ask.put("androidId", Long.toHexString(CheckIn.phone(context)));
        ask.put("sdk_version", String.valueOf(Build.VERSION.SDK_INT));
        ask.put("device_country", country);
        ask.put("operatorCountry", country);
        ask.put("lang", locale.toString());
        ask.put("google_play_services_version", String.valueOf(SERVICES_VERSION));
        return ask;
    }

    /** Sends a request and takes the answer apart: one "name=value" in each line. */
    private static Map<String, String> send(Map<String, String> ask) throws IOException {
        StringBuilder form = new StringBuilder();
        for (Map.Entry<String, String> field : ask.entrySet()) {
            if (form.length() > 0) form.append('&');
            form.append(URLEncoder.encode(field.getKey(), "UTF-8")).append('=').append(URLEncoder.encode(field.getValue(), "UTF-8"));
        }
        byte[] body = form.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = (HttpURLConnection) new URL(SERVER).openConnection();
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            connection.setRequestProperty("User-Agent", "GoogleAuth/1.4 (" + Build.DEVICE + " " + Build.ID + "); gzip");
            connection.setRequestProperty("app", ask.get("app"));
            connection.setRequestProperty("device", ask.get("androidId"));
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body);
            }
            int code = connection.getResponseCode();
            InputStream in = code < 400 ? connection.getInputStream() : connection.getErrorStream();
            Map<String, String> answer = new HashMap<>();
            for (String line : new String(in == null ? new byte[0] : all(in), StandardCharsets.UTF_8).split("\n")) {
                int middle = line.indexOf('=');
                if (middle > 0) answer.put(line.substring(0, middle).trim(), line.substring(middle + 1).trim());
            }
            String no = answer.get("Error");
            // A server with a problem of its own says nothing about the account.
            if (code >= 500 || code != 200 && no == null) throw new IOException("sign-in server: " + code);
            if (no != null) throw new Refused(no);
            return answer;
        } finally {
            connection.disconnect();
        }
    }

    /** Reads everything that comes. */
    static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[1 << 13];
        for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
        in.close();
        return out.toByteArray();
    }
}
