package app.morphe.extension.youtube.patches;
/** Only for the compiler: YouTube's way to open pages. Not put into the app. */
public final class CommandRouterPatch {
    public interface CommandRouter { }
    public static android.app.Activity getActivity(CommandRouter router) { return null; }
}
