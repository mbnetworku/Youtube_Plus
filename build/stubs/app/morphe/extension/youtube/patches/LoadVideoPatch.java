package app.morphe.extension.youtube.patches;
/** Only for the compiler: loads the open video again at the same place, and tells if the app is on the screen. Not put into the app. */
public class LoadVideoPatch { public static void initializeReloadVideo() { } public static boolean isAppShown() { return true; } }
