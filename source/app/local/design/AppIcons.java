package app.local.design;

import android.content.Context;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;

/** Helps the list "App icon" in the settings to show YouTube's own icons: the one of today and the older ones. */
public final class AppIcons {
    private AppIcons() {
    }

    /** The whole picture of one of YouTube's icons, without the phone's round cut. Null for our own icons, which the list finds itself. */
    public static Drawable picture(Context context, String icon) {
        String name;
        switch (icon) {
            case "original": name = "ringo2_ic_launcher"; break;
            case "custom": name = "morphe_launcher_custom"; break;
            case "youtube_icon1": name = "ic_launcher"; break;
            case "youtube_icon2": name = "ringo2_ic_launcher_round"; break;
            default: return null;
        }
        Drawable whole = context.getDrawable(context.getResources().getIdentifier(name, "mipmap", context.getPackageName()));
        if (!(whole instanceof AdaptiveIconDrawable)) return whole;
        AdaptiveIconDrawable both = (AdaptiveIconDrawable) whole;
        return new LayerDrawable(new Drawable[]{both.getBackground(), both.getForeground()});
    }
}
