package app.local.design;

import android.accounts.Account;
import android.content.Context;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

import com.google.android.gms.auth.TokenData;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Utils;

/**
 * The Google accounts that were added in the app itself, without MicroG. YouTube never signs in by itself:
 * it asks Google's services on the phone which accounts there are, and for a short key for one of them.
 * This class gives these answers from inside the app. It does so when MicroG is not installed, and as
 * long as the app has accounts of its own. In all other cases YouTube asks MicroG, as before.
 *
 * The form of the questions and answers follows the open source project microG (GmsCore), Copyright
 * 2013-2025 microG Project Team, licensed under the Apache License, Version 2.0. You may obtain a copy
 * of the License at http://www.apache.org/licenses/LICENSE-2.0 . This version was written anew and
 * shortened for this app.
 */
public final class Accounts {
    /** What YouTube calls a Google account in this app. */
    static final String TYPE = "app.morphe";
    private static final String QUESTIONS = "com.google.android.auth.IAuthManagerService";
    /** The saved files: the accounts with their lasting keys, the short keys, and the account whose key Google refused last. */
    private static final String ACCOUNTS = "accounts", KEYS = "keys", REFUSED = "refused";
    /** With this scope YouTube does not want a key but the number of the account. */
    private static final String ACCOUNT_NUMBER = "^^_account_id_^^";
    private static final String CHANNEL_SCOPE = "https://www.googleapis.com/auth/identity.plus.page.impersonation ";
    /** A short key is not used in its last five minutes, and lasts an hour when Google does not say how long. */
    private static final long SPARE_S = 300, HOUR_S = 3600;
    /** With these words Google says that an account itself no longer works, and not only one of its services. */
    private static final List<String> ENDED = Arrays.asList("BadAuthentication", "NeedsBrowser", "AccountDeleted", "AccountDisabled");
    /** One lock for each short key: whoever asks for the same key at the same time waits for the first answer. */
    private static final Map<String, Object> LOCKS = new HashMap<>();
    private static Context app;

    private Accounts() {
    }

    /** True when the answers come from here and not from MicroG. */
    public static boolean answers(Context context) {
        return context != null && (MicroG.isMissing(context) || !all(context).isEmpty());
    }

    /** The one who answers YouTube's questions, or null when MicroG does. Asked instead of connecting to MicroG. */
    public static IBinder service(Context context) {
        if (!answers(context)) return null;
        if (app == null) app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        return SERVICE;
    }

    /** The accounts in the form that YouTube expects, or null when MicroG knows them. */
    public static Account[] list(Context context) {
        return answers(context) ? with(context, null) : null;
    }

    /** A short key for the parts of the app that are not from YouTube. Null when there is none, or when MicroG answers. */
    public static String key(String email, Bundle extras) {
        Context context = Utils.getContext();
        if (email == null || !answers(context)) return null;
        try {
            return find(context, email, "oauth2:https://www.googleapis.com/auth/youtube", extras == null ? new Bundle() : extras)
                    .optString("key", null);
        } catch (IOException e) {
            Log.i(Setup.TAG, "no key this time: " + e);
            return null;
        }
    }

    /** All accounts of the app. Each has "email", "key", and if known "number", "name" and "services". */
    static List<JSONObject> all(Context context) {
        JSONArray saved = Safe.read(context, ACCOUNTS).optJSONArray("list");
        List<JSONObject> accounts = new ArrayList<>();
        for (int i = 0; saved != null && i < saved.length(); i++) accounts.add(saved.optJSONObject(i));
        return accounts;
    }

    /** The account with this address, or null. */
    private static JSONObject get(Context context, String email) {
        for (JSONObject account : all(context)) {
            if (account.optString("email").equalsIgnoreCase(email)) return account;
        }
        return null;
    }

    /** Saves an account after the sign-in. An account that is already there gets its new key. */
    static void add(Context context, String email, String key, String number, String name, String services) throws IOException {
        try {
            JSONArray list = new JSONArray();
            JSONObject added = new JSONObject().put("email", email).put("key", key).putOpt("number", number)
                    .putOpt("name", name).putOpt("services", services);
            boolean there = false;
            for (JSONObject account : all(context)) {
                boolean same = account.optString("email").equalsIgnoreCase(email);
                there |= same;
                list.put(same ? added : account);
            }
            if (!there) list.put(added);
            Safe.write(context, ACCOUNTS, new JSONObject().put("list", list));
            Safe.remove(context, REFUSED);
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** Removes an account with its keys from the app. The app itself must be closed at this time. */
    static void remove(Context context, String email) throws IOException {
        JSONArray list = new JSONArray();
        for (JSONObject account : all(context)) {
            if (!account.optString("email").equalsIgnoreCase(email)) list.put(account);
        }
        Safe.remove(context, KEYS);
        Safe.remove(context, REFUSED);
        try {
            if (list.length() == 0) Safe.remove(context, ACCOUNTS);
            else Safe.write(context, ACCOUNTS, new JSONObject().put("list", list));
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** The account whose key Google refused last: its "email", and whether the app was "dark" then. Null when all is well. */
    static JSONObject refused(Context context) {
        JSONObject refused = Safe.read(context, REFUSED);
        return get(context, refused.optString("email")) == null ? null : refused;
    }

    /** Answers YouTube's questions. Each question has a number and comes with its details in a fixed order. */
    private static final IBinder SERVICE = new Binder() {
        /** Reads a question and writes its answer. Must not throw, or the app closes. */
        @Override
        protected boolean onTransact(int question, Parcel data, Parcel reply, int flags) {
            try {
                Bundle answer = new Bundle();
                switch (question) {
                    case 1: // a short key, for an account given by its address
                        data.enforceInterface(QUESTIONS);
                        answer = keyFor(data.readString(), data.readString(), bundle(data));
                        break;
                    case 5: // a short key
                        data.enforceInterface(QUESTIONS);
                        Account account = data.readInt() == 0 ? null : Account.CREATOR.createFromParcel(data);
                        answer = keyFor(account == null ? null : account.name, data.readString(), bundle(data));
                        break;
                    case 2: // this short key no longer works, forget it
                        data.enforceInterface(QUESTIONS);
                        forget(data.readString());
                        answer.putString("Error", "Ok");
                        answer.putBoolean("booleanResult", true);
                        break;
                    case 6: // the accounts, or only those with special features
                        data.enforceInterface(QUESTIONS);
                        answer.putParcelableArray("accounts", with(app, bundle(data).getStringArray("account_features")));
                        break;
                    case 8: // may the app see the accounts
                        answer.putString("Error", "Ok");
                        break;
                    case 9: // may the account do this
                        reply.writeNoException();
                        reply.writeInt(1);
                        return true;
                    default:
                        return super.onTransact(question, data, reply, flags);
                }
                reply.writeNoException();
                reply.writeInt(1);
                answer.writeToParcel(reply, 0);
                return true;
            } catch (Throwable t) {
                // YouTube takes an empty answer as "try again later".
                Log.e(Setup.TAG, "could not answer question " + question, t);
                return false;
            }
        }
    };

    /** Reads the extra details of a question. */
    private static Bundle bundle(Parcel data) {
        Bundle bundle = data.readInt() == 0 ? new Bundle() : Bundle.CREATOR.createFromParcel(data);
        bundle.setClassLoader(Accounts.class.getClassLoader());
        return bundle;
    }

    /** The accounts that have all these features. "service_x" means that the account uses Google's service x. */
    private static Account[] with(Context context, String[] features) {
        List<Account> found = new ArrayList<>();
        for (JSONObject account : all(context)) {
            if (isRefused(context, account.optString("email"))) continue;
            List<String> services = Arrays.asList(account.optString("services").split(","));
            boolean fits = true;
            for (int i = 0; features != null && i < features.length; i++) {
                if (features[i].startsWith("service_")) fits &= services.contains(features[i].substring(8));
            }
            if (fits) found.add(new Account(account.optString("email"), TYPE));
        }
        return found.toArray(new Account[0]);
    }

    /** Answers the question for a short key: with the key, or with the reason why there is none. */
    private static Bundle keyFor(String email, String scope, Bundle extras) {
        Bundle answer = new Bundle();
        answer.putString("authAccount", email);
        answer.putString("accountType", TYPE);
        try {
            JSONObject found = find(app, email, scope, extras);
            boolean oauth = scope.startsWith("oauth2:");
            Bundle details = new Bundle();
            details.putParcelable("TokenData", new TokenData(1, found.optString("key"), found.optLong("until"), false,
                    oauth, oauth ? Arrays.asList(scope.substring(7).split(" ")) : null, null));
            answer.putString("authtoken", found.optString("key"));
            answer.putBundle("tokenDetails", details);
            answer.putString("Error", "OK");
        } catch (GoogleKeys.Refused e) {
            Log.w(Setup.TAG, "Google refused a key: " + e.getMessage());
            // A name that YouTube does not know only ends its request. For the others it would open a page for signing in.
            answer.putString("Error", "Refused");
            if (ENDED.contains(e.getMessage())) goOnWithout(email);
        } catch (IOException e) {
            Log.i(Setup.TAG, "no key this time: " + e);
            answer.putString("Error", "NetworkError");
        }
        return answer;
    }

    /**
     * Google no longer accepts an account. YouTube would ask the user to sign in again at every video. Instead the
     * app goes on without this account: it starts again once, signed out, with the video that was open.
     */
    private static synchronized void goOnWithout(String email) {
        if (email == null || isRefused(app, email)) return;
        try {
            Safe.write(app, REFUSED, new JSONObject().put("email", email).put("dark", Utils.isDarkModeEnabled()));
            Log.i(Setup.TAG, "going on without the account");
            KeepPlaying.startAgainSoon(app);
        } catch (IOException | JSONException e) {
            Log.w(Setup.TAG, "could not remember the account", e);
        }
    }

    /** True when Google no longer accepts this account. It counts again as soon as the user signs in to it. */
    private static boolean isRefused(Context context, String email) {
        return email.equalsIgnoreCase(Safe.read(context, REFUSED).optString("email"));
    }

    /** Finds a short key that still works, or asks Google for a new one. Returns its "key" and "until". */
    private static JSONObject find(Context context, String email, String scope, Bundle extras) throws IOException {
        JSONObject account = email == null ? null : get(context, email);
        if (account == null || scope == null) throw new IOException("no such account in the app");
        long now = System.currentTimeMillis() / 1000;
        try {
            if (scope.equals(ACCOUNT_NUMBER)) {
                if (account.optString("number").isEmpty()) throw new IOException("the number of the account is not known");
                return new JSONObject().put("key", account.optString("number")).put("until", now + HOUR_S);
            }
            scope = scope.equals("oauth2:") ? "oauth2:email openid profile" : scope.replace(CHANNEL_SCOPE, "");
            // A channel that belongs to the account has keys of its own.
            int channelKind = extras.getInt("delegation_type");
            String channel = channelKind == 0 ? null : extras.getString("delegatee_user_id");
            String name = account.optString("email") + "\n" + channelKind + "\n" + channel + "\n" + scope;
            synchronized (lock(name)) {
                JSONObject saved = Safe.read(context, KEYS).optJSONObject(name);
                if (saved != null && saved.optLong("until") - SPARE_S > now) return saved;
                Map<String, String> answer = GoogleKeys.forYouTube(context, account.optString("email"), account.optString("key"),
                        scope, channelKind, channel, !extras.getBoolean("handle_notification"));
                JSONObject found = new JSONObject().put("key", answer.get("Auth")).put("until", until(answer.get("Expiry"), now));
                // Keys for signing in to a web page work only once.
                if (!scope.startsWith("weblogin:")) keep(context, name, found, now);
                CheckIn.reportSometimes(context);
                return found;
            }
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** Until when a short key works, in seconds as Google counts them. */
    private static long until(String answer, long now) {
        try {
            long until = answer == null ? 0 : Long.parseLong(answer);
            return until > 0 ? until : now + HOUR_S;
        } catch (NumberFormatException e) {
            return now + HOUR_S;
        }
    }

    /** The lock for one short key. */
    private static synchronized Object lock(String name) {
        Object lock = LOCKS.get(name);
        if (lock == null) LOCKS.put(name, lock = new Object());
        return lock;
    }

    /** Saves a short key, so that the next start of the app needs no request for it. Old ones go. */
    private static synchronized void keep(Context context, String name, JSONObject found, long now) throws JSONException {
        JSONObject keys = Safe.read(context, KEYS);
        for (Iterator<String> names = keys.keys(); names.hasNext(); ) {
            JSONObject old = keys.optJSONObject(names.next());
            if (old == null || old.optLong("until") < now) names.remove();
        }
        save(context, keys.put(name, found));
    }

    /** Throws a short key away that YouTube says no longer works. */
    private static synchronized void forget(String key) {
        JSONObject keys = Safe.read(app, KEYS);
        boolean gone = false;
        for (Iterator<String> names = keys.keys(); names.hasNext(); ) {
            JSONObject old = keys.optJSONObject(names.next());
            if (old == null || old.optString("key").equals(key)) {
                names.remove();
                gone = true;
            }
        }
        if (gone) save(app, keys);
    }

    /** Writes the short keys. When that fails, the app only asks for them again at its next start. */
    private static void save(Context context, JSONObject keys) {
        try {
            Safe.write(context, KEYS, keys);
        } catch (IOException e) {
            Log.w(Setup.TAG, "could not save a key", e);
        }
    }
}
