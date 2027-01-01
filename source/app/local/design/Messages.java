package app.local.design;

import android.util.Log;

/** Keeps messages off the screen that are no answer to something the user did. */
public final class Messages {
    /** The app's code that fetches videos. */
    private static final String VIDEO_CODE = "app.morphe.extension.shared.spoof.";
    /** The part of it that talks to the user: the sign-in to the website, in the settings. */
    private static final String SIGN_IN_CODE = VIDEO_CODE + "WebsiteSignIn";

    private Messages() {
    }

    /**
     * Asked before a short message is shown. True when it comes from the code that fetches videos:
     * that code tries another way by itself, so the text only goes to the log.
     */
    public static boolean hide(String text) {
        for (StackTraceElement caller : new Throwable().getStackTrace()) {
            String name = caller.getClassName();
            if (name.startsWith(VIDEO_CODE) && !name.startsWith(SIGN_IN_CODE)) {
                Log.i(Setup.TAG, "message not shown: " + text);
                return true;
            }
        }
        return false;
    }
}
