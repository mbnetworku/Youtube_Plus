package app.local.design;

import android.content.SharedPreferences;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceGroup;
import android.util.Log;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.shared.settings.preference.CustomDialogListPreference;

/**
 * The choice "Bottom bar" in the settings: clear glass, frosted glass, or the bar as YouTube itself makes it.
 * The bar has several switches of its own. This class sets them together when another bar is chosen.
 */
public final class BarChoice {
    private static final String KEY = "morphe_bottom_bar_look";
    private static final String CLEAR = "CLEAR", FROSTED = "FROSTED", ORIGINAL = "ORIGINAL";
    /** What the user reads in the list, in the same order as the values. */
    private static final String[] NAMES = {"Clear glass", "Frosted glass", "Original YouTube bar"};
    private static final String[] LOOKS = {CLEAR, FROSTED, ORIGINAL};
    /** The switches that belong to the choice: on for both kinds of glass, off for YouTube's own bar. */
    private static final String GLASS = "morphe_navigation_bar_glass";
    private static final String[] TOGETHER = {GLASS, "morphe_hide_navigation_button_labels", "morphe_navigation_bar_animations"};
    /** The place in our own small file where the bar that was set last is kept. */
    private static final String LAST = "bar_look";

    private static volatile boolean frosted;

    private BarChoice() {
    }

    /** True when the user wants frosted glass, false for clear glass. */
    public static boolean isFrosted() {
        return frosted;
    }

    /**
     * Called at every start, before the app reads its settings. When another bar was chosen, its switches are set.
     * When the user has changed the switch of the glass bar itself, the choice follows it, so that it never shows
     * something else than what is on the screen.
     */
    static void apply(SharedPreferences settings, SharedPreferences own) {
        String last = own.getString(LAST, null), look = settings.getString(KEY, null);
        boolean glass = settings.getBoolean(GLASS, true);
        // Without a stored choice: what was there before this choice existed, or "clear glass", which is not stored.
        if (look == null) look = last == null && !glass ? ORIGINAL : CLEAR;
        if (look.equals(last)) {
            if (glass == ORIGINAL.equals(look)) {
                look = glass ? CLEAR : ORIGINAL;
                settings.edit().putString(KEY, look).apply();
            }
        } else if (last != null || !ORIGINAL.equals(look)) {
            SharedPreferences.Editor edit = settings.edit();
            for (String name : TOGETHER) edit.putBoolean(name, !ORIGINAL.equals(look));
            edit.apply();
        } else {
            settings.edit().putString(KEY, look).apply();
        }
        frosted = FROSTED.equals(look);
        if (!look.equals(last)) own.edit().putString(LAST, look).apply();
    }

    /** Called when the settings are opened: puts the choice at the top of the page with the logo, the icon and the name of the app. */
    public static void addTo(PreferenceFragment page) {
        try {
            Preference logo = page.findPreference("morphe_header_logo");
            if (logo == null || page.findPreference(KEY) != null) return;
            PreferenceGroup group = logo.getParent();
            // The app finds the setting by its name. It is made once; then it is also in the saved and restored settings.
            if (Setting.getSettingFromPath(KEY) == null) new StringSetting(KEY, CLEAR, true);
            CustomDialogListPreference choice = new CustomDialogListPreference(page.getActivity());
            choice.setKey(KEY);
            choice.setTitle("Bottom bar");
            choice.setEntries(NAMES);
            choice.setEntryValues(LOOKS);
            choice.setOrder(-1);
            group.addPreference(choice);
        } catch (Throwable t) {
            // The settings must open even if this fails.
            Log.e(Setup.TAG, "could not add the choice of the bottom bar", t);
        }
    }
}
