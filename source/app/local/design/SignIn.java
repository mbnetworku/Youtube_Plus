package app.local.design;

import android.accounts.AccountManagerCallback;
import android.accounts.AccountManagerFuture;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.os.ResultReceiver;

import java.util.concurrent.TimeUnit;

import app.morphe.extension.shared.Utils;

/**
 * Opens the app's own screen for Google accounts (see SignInScreen) at the places where YouTube would open
 * MicroG or Android's account settings. Only when the app itself answers for the accounts, see Accounts.
 */
public final class SignIn {
    /** The screen's name in the app's manifest. It has its own process there. */
    private static final String SCREEN = "app.morphe.extension.shared.patches.OldMicroGActivity";

    private SignIn() {
    }

    /** True when this phone has no MicroG. */
    public static boolean noMicroG(Context context) {
        return MicroG.isMissing(context);
    }

    /** True while MicroG is being installed. The app waits for that on the sign-in screen. */
    public static boolean isInstalling(Context context) {
        return MicroG.isInstalling(context);
    }

    /** Called when the user adds an account. Returns false when that is MicroG's work, as before. */
    public static boolean open(Activity activity, AccountManagerCallback<Bundle> added) {
        if (!Accounts.answers(activity)) return false;
        ResultReceiver receiver = new ResultReceiver(new Handler(Looper.getMainLooper())) {
            /** The sign-in worked: YouTube goes on with the new account. */
            @Override
            protected void onReceiveResult(int code, Bundle account) {
                added.run(new Answer(account));
            }
        };
        activity.startActivity(screen(activity, SignInScreen.ADD).putExtra(SignInScreen.ADDED, plain(receiver)));
        return true;
    }

    /**
     * Called before one of YouTube's screens opens another screen. Android's own account settings do not know
     * the accounts of this app, so our screen opens instead of them. Everything else stays as it is.
     */
    public static Intent instead(Activity activity, Intent intent) {
        if (intent == null) return null;
        String action = intent.getAction(), name = intent.getComponent() == null ? "" : intent.getComponent().getClassName();
        boolean manage = "android.settings.SYNC_SETTINGS".equals(action);
        boolean add = "android.settings.ADD_ACCOUNT_SETTINGS".equals(action) || name.endsWith(".AddAccountActivity");
        if (!manage && !add || !Accounts.answers(activity)) return intent;
        return screen(activity, manage ? SignInScreen.ACCOUNTS : SignInScreen.ADD);
    }

    /** Called from the settings: installs the included MicroG. If the phone already has it or a newer one, opens its page on the web. */
    public static void install(Activity activity) {
        if (activity == null) return;
        activity.startActivity(MicroG.isUpToDate(activity)
                ? new Intent(Intent.ACTION_VIEW, Uri.parse("https://morphe.software/microg"))
                : screen(activity, SignInScreen.MICROG));
    }

    /** The screen that asks to sign in again. Without any details, because YouTube opens it only then. */
    static Intent repair(Context context) {
        return new Intent().setClassName(context, SCREEN);
    }

    /** The order to open our screen for a task, in the colours that the app has now. */
    private static Intent screen(Context context, String task) {
        return new Intent().setClassName(context, SCREEN).putExtra(SignInScreen.TASK, task)
                .putExtra(SignInScreen.DARK, Utils.isDarkModeEnabled());
    }

    /** The same receiver in Android's own form, so that it can be handed to another process. */
    private static ResultReceiver plain(ResultReceiver receiver) {
        Parcel parcel = Parcel.obtain();
        receiver.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        ResultReceiver plain = ResultReceiver.CREATOR.createFromParcel(parcel);
        parcel.recycle();
        return plain;
    }

    /** An answer that is already there, in the form in which YouTube gets one from Android's list of accounts. */
    private static final class Answer implements AccountManagerFuture<Bundle> {
        private final Bundle account;

        Answer(Bundle account) {
            this.account = account;
        }

        /** There is nothing left to stop. */
        @Override
        public boolean cancel(boolean interrupt) {
            return false;
        }

        /** An answer that is there was not stopped. */
        @Override
        public boolean isCancelled() {
            return false;
        }

        /** The answer is there. */
        @Override
        public boolean isDone() {
            return true;
        }

        /** The new account. */
        @Override
        public Bundle getResult() {
            return account;
        }

        /** The new account, without waiting. */
        @Override
        public Bundle getResult(long time, TimeUnit unit) {
            return account;
        }
    }
}
