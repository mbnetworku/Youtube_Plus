package app.morphe.extension.shared;
/** Only for the compiler: gives the running app, its open screen, its theme, and whether there is a network. Not put into the app. */
public class Utils { public static android.content.Context getContext() { return null; } public static android.app.Activity getActivity() { return null; } public static boolean isNetworkConnected() { return true; } public static boolean isDarkModeEnabled() { return false; } public static boolean isDarkModeStatusKnown() { return false; } public static void setIsDarkModeEnabled(boolean dark) { } }
