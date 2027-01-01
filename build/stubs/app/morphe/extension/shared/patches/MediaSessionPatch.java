package app.morphe.extension.shared.patches;
/** Only for the compiler: what Android knows about the player, and the command "play". Not put into the app. */
public class MediaSessionPatch { public static android.media.session.MediaController getController() { return null; } public static void play() { } }
