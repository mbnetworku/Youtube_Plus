package app.local.design;

import android.content.SharedPreferences;
import android.os.Process;

/**
 * The light version of the app, for devices with a 32-bit system: car radios, projectors and older phones.
 * They have little memory and weak chips. So the app leaves out what only looks nice and costs much. This is
 * done once. Afterwards everything can be switched on again in the settings, and stays on.
 */
final class Light {
    /** In our own file: the version of this list that was filled in. */
    private static final String DONE = "light_version";
    private static final int VERSION = 1;
    /** Glass that the device would have to work out again for every picture, and the colours around Shorts. */
    private static final String[] OFF = {"morphe_glass_menus", "morphe_glass_player_control_buttons", "morphe_snackbar_glass", "morphe_shorts_ambient_mode"};
    /** Videos come as VP9 and never as AV1. Chips with 32 bits have no part of their own for AV1, and their main part is too slow for it. */
    private static final String FORMAT = "morphe_video_codec", VP9 = "VP9";

    private Light() {
    }

    /** True on a device with a 32-bit system. */
    static boolean isOn() {
        return !Process.is64Bit();
    }

    /** Fills in the light options once, before the app reads its settings. */
    static void apply(SharedPreferences settings, SharedPreferences own) {
        if (!isOn() || own.getInt(DONE, 0) >= VERSION) return;
        SharedPreferences.Editor edit = settings.edit();
        for (String name : OFF) edit.putBoolean(name, false);
        if (!settings.contains(FORMAT)) edit.putString(FORMAT, VP9);
        edit.commit();
        own.edit().putInt(DONE, VERSION).apply();
    }
}
