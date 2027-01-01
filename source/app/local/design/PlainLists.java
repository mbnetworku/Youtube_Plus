package app.local.design;

import android.os.Handler;
import android.os.Looper;

import app.morphe.extension.youtube.shared.NavigationBar;
import app.morphe.extension.youtube.shared.PlayerType;

/** Decides which lists keep YouTube's plain rows. All other lists show the cards with buttons. */
public final class PlainLists {
    /** True while the videos of Home are being unpacked. Only the main thread uses it. */
    private static boolean unpackingHome;

    private PlainLists() {
    }

    /**
     * Called when the answer for Home arrives. That can be behind an open video or page, when the app was
     * opened by a link. The app unpacks the first videos at once, before its main thread does anything else.
     */
    static void homeArrives() {
        if (Looper.myLooper() != Looper.getMainLooper()) return;
        unpackingHome = true;
        new Handler(Looper.getMainLooper()).post(() -> unpackingHome = false);
    }

    /**
     * True for the list under an open video and for pages with a back arrow, such as a channel
     * or a playlist. False for the home page and for search results: they show the cards.
     */
    public static boolean here() {
        if (Looper.myLooper() == Looper.getMainLooper() && unpackingHome) return false;
        if (PlayerType.getCurrent().isMaximizedOrFullscreen()) return true;
        return NavigationBar.isBackButtonVisible() && !NavigationBar.isSearchBarActive();
    }
}
