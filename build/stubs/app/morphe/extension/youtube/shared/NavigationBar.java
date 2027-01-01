package app.morphe.extension.youtube.shared;

/** Only for compiling: the real class is in the app. */
public final class NavigationBar {
    public static boolean isBackButtonVisible() { return false; }
    public static boolean isSearchBarActive() { return false; }
    public interface AppCompatToolbarPatchInterface { android.graphics.drawable.Drawable patch_getNavigationIcon(); }
}
