package app.morphe.extension.youtube.patches;
/** Only for the compiler: tells if a muted preview may start under the page that is shown, and how to look at a row of tabs. Not put into the app. */
public class DisableAutoFeedRefreshPatch {
    public static boolean allowInlinePlayback() { return true; }
    public interface TabsBar { java.util.List patch_getTabs(); int patch_getIndicatorTab(); float patch_getIndicatorOffset(); int patch_getSelectedTab(); }
}
