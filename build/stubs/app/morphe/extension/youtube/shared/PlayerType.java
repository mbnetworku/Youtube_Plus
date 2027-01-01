package app.morphe.extension.youtube.shared;

/** Only for compiling: the real class is in the app. */
public enum PlayerType {
    NONE;
    public static PlayerType getCurrent() { return NONE; }
    public final boolean isMaximizedOrFullscreen() { return false; }
}
