package app.local.design;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

/**
 * Our own part of the app. The app already has the glass, card and speed options built in,
 * but they are switched off. This class switches them on the first time the app starts.
 */
public final class Setup {
    static final String TAG = "LocalDesign";
    /** Our own small settings file, apart from the app's settings. */
    static final String OWN_FILE = "local_design";
    /** Raise this number when options are added below, so that an update switches them on too. */
    private static final int VERSION = 8;

    /** Options to switch on or off. */
    private static final Object[][] SWITCHES = {
            // Bottom bar: round ends, a highlight that slides and can be dragged. If it is glass at all, see BarChoice.
            {"morphe_navigation_bar_glass_round", true},
            // The button for the videos of the channels that the user follows. YouTube itself adds the "+" when an account is signed in.
            {"morphe_hide_subscriptions_button", false},
            {"morphe_liquid_glass_hold_drag_tabs", true},
            {"morphe_liquid_glass_detached_search", false},
            // Top of Home: only the logo, the bell and the search, then the row of tabs (see TopTabs). Casting is in the player.
            {"morphe_hide_toolbar_cast_button", true},
            {"morphe_hide_filter_bar_in_feed", true},
            // Glass in the other places.
            {"morphe_glass_menus", true},
            {"morphe_glass_player_control_buttons", true},
            // Round player buttons without a ring around them.
            {"morphe_glass_player_control_buttons_edge", false},
            {"morphe_snackbar_glass", true},
            // The small disc for loading again has no glass: the phone had to draw the whole page once more for it.
            {"morphe_refresh_indicator_glass", false},
            // Shorts: colours of the video behind the bars, and only the buttons of the picture.
            {"morphe_shorts_ambient_mode", true},
            {"morphe_shorts_clear_screen_button", false},
            // The Download button under the player, and above the heart in Shorts.
            {"morphe_hide_download_button", false},
            {"morphe_shorts_download_action_button", true},
            {"morphe_hide_shorts_subscribe_button", false},
            // Videos over normal web connections: some networks slow the other kind (QUIC) down.
            {"morphe_disable_quic_protocol", true},
            // This rule threw away picture formats that were already loading: such videos stopped and came back blurry.
            {"morphe_prioritize_video_quality", false},
            // A button in the player that turns the sound of this video off and on.
            {"morphe_mute_video_button", true},
            // Small helpers: a tap on the time bar jumps there, holding a video opens its menu.
            {"morphe_tap_to_seek", true},
            {"morphe_feed_long_press_menu", true},
            // No windows and messages about MicroG, the web view, the network or other services.
            {"morphe_microg_battery_optimization_dialog", false},
            {"morphe_check_watch_history_domain_name", false},
            {"morphe_spoof_video_streams_webview_dialog", false},
            {"morphe_ryd_toast_on_connection_error", false},
            {"morphe_sb_toast_on_connection_error", false},
            {"morphe_dearrow_connection_toast", false},
            {"morphe_vot_show_http_error_dialog", false},
            {"morphe_debug_toast_on_error", false},
            // No hidden download of 186 MB in the background. It is only for the search in the settings, and still there by hand.
            {"morphe_settings_ai_search_download_declined", true},
    };

    /** Options with a text or number. The app keeps numbers as text. */
    private static final String[][] VALUES = {
            // Frosted glass, dense enough to read what stands on it. The bottom bar has its own look, see BarLook.
            {"morphe_glass_style", "FROSTED"},
            {"morphe_glass_menus_opacity", "75"},
            {"morphe_glass_menus_blur", "40"},
            {"morphe_navigation_bar_glass_button_spacing", "60"},
            {"morphe_feed_card_layout", "CARDS_WITH_ACTION_BUTTONS"},
            // Player buttons and time: dark grey glass that the video only shines through a little.
            {"morphe_glass_player_control_buttons_tint", "custom"},
            {"morphe_glass_player_control_buttons_tint_custom_color", "#2E2E2E"},
            {"morphe_glass_player_control_buttons_tint_intensity", "82"},
            // Plain black or white below the video. A glow in the colours of the video made the text there hard to read.
            {"morphe_disable_ambient_mode_where", "ALWAYS"},
            // YouTube's normal logo. The user can choose another one in the settings.
            {"morphe_header_logo", "REGULAR"},
            // Download saves a file on the phone, without an account. What the button opens is in DownloadSheet.
            {"morphe_download_mode", "EXPORT"},
            // Loads four times more of a video ahead, so a short network gap does not stop it.
            {"morphe_playback_buffer_size", "MEDIUM"},
            // No logo animation: the home page shows sooner.
            {"morphe_splash_screen_style", "DISABLED"},
            // Long videos and music go on without the question "Continue watching?".
            {"morphe_continue_watching_prompt", "DISABLED"},
    };

    /** Options that an earlier version of this class set: name, the value then, the value now. */
    private static final String[][] CHANGED_VALUES = {
            {"morphe_glass_style", "LIQUID", "FROSTED"},
            {"morphe_header_logo", "PREMIUM", "REGULAR"},
    };

    /** The same for options that are on or off. */
    private static final Object[][] CHANGED_SWITCHES = {
            {"morphe_hide_subscriptions_button", true, false},
            {"morphe_hide_download_button", true, false},
            {"morphe_refresh_indicator_glass", true, false},
            {"morphe_shorts_download_action_button", false, true},
    };

    private Setup() {
    }

    /** Called as the very first thing when the app starts, before any of YouTube's own code runs. */
    public static void first(Context context) {
        try {
            if (isTheApp(context)) FirstDay.prepare(context);
        } catch (Throwable t) {
            // The app must start even if this fails.
            Log.e(TAG, "could not prepare the first start", t);
        }
    }

    /** True in the app itself, false in its small helper processes. Those must not write settings. */
    private static boolean isTheApp(Context context) {
        return context.getPackageName().equals(Application.getProcessName());
    }

    /**
     * Called before the app reads its settings. Fills in our options once. An option that the
     * user has already chosen is left alone, and later changes by the user are never undone.
     */
    public static void prepare(Context context) {
        try {
            if (!isTheApp(context)) return;
            FirstDay.makeChannel(context);
            Internet.listen(context);
            KeepPlaying.chooseWay(context);
            SharedPreferences own = context.getSharedPreferences(OWN_FILE, Context.MODE_PRIVATE);
            SharedPreferences settings = context.getSharedPreferences("morphe_prefs", Context.MODE_PRIVATE);
            if (own.getInt("version", 0) < VERSION) update(settings, own);
            Light.apply(settings, own);
            BarChoice.apply(settings, own);
            Updates.look(context);
            Faster.look(context);
        } catch (Throwable t) {
            // The app must start even if this fails.
            Log.e(TAG, "could not prepare the settings", t);
        }
    }

    /** Fills in the options that are new in this version, and changes those that an earlier version had set differently. */
    private static void update(SharedPreferences settings, SharedPreferences own) {
        SharedPreferences.Editor edit = settings.edit();
        for (Object[] option : SWITCHES) {
            if (!settings.contains((String) option[0])) edit.putBoolean((String) option[0], (Boolean) option[1]);
        }
        for (String[] option : VALUES) {
            if (!settings.contains(option[0])) edit.putString(option[0], option[1]);
        }
        if (own.getInt("version", 0) > 0) {
            for (String[] option : CHANGED_VALUES) {
                if (option[1].equals(settings.getString(option[0], null))) edit.putString(option[0], option[2]);
            }
            for (Object[] option : CHANGED_SWITCHES) {
                String name = (String) option[0];
                if (settings.contains(name) && option[1].equals(settings.getBoolean(name, false))) edit.putBoolean(name, (Boolean) option[2]);
            }
            // Choices that are no longer offered: the app goes back to its usual one.
            if (settings.getString("morphe_splash_screen_animation_style", "").contains("MORPHE")) edit.remove("morphe_splash_screen_animation_style");
            if ("API".equals(settings.getString("morphe_microg_stream_spoofing", ""))) edit.remove("morphe_microg_stream_spoofing");
        }
        edit.apply();
        own.edit().putInt("version", VERSION).apply();
    }

    /** Called when one of the app's screens is created. */
    public static void attach(Activity activity) {
        try {
            ShortsLine.attach(activity);
            KeepPlaying.watch();
            UpdateNote.soon(activity);
        } catch (Throwable t) {
            Log.e(TAG, "attach failed", t);
        }
    }
}
