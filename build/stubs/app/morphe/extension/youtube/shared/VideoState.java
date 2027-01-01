package app.morphe.extension.youtube.shared;
/** Only for the compiler: tells if the open video plays. Not put into the app. */
public enum VideoState { NEW, PLAYING, PAUSED, RECOVERABLE_ERROR, UNRECOVERABLE_ERROR, ENDED; public static VideoState getCurrent() { return null; } }
