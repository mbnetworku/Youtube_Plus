package app.local.design;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;

/**
 * The page "More" of the row at the top of Home: the downloads, further pages of YouTube, and YouTube's other apps.
 * It lies over the list of Home, below the row of tabs. TopRow opens and closes it.
 */
final class MorePage extends ScrollView {
    private static final int RED = 0xFFE8323C;
    /** Further pages of YouTube: name, picture in the app, web address. The app opens the address itself. */
    private static final String[][] PAGES = {
            {"Posts", "yt_outline_experimental_post_vd_theme_24", "feed/post_home"},
            {"Playables", "yt_outline_experimental_playables_vd_theme_24", "playables"},
            {"Charts", "yt_outline_experimental_arrow_trend_up_vd_theme_24", "feed/charts"},
            {"Gaming", "yt_outline_experimental_gaming_vd_theme_24", "gaming"},
            {"Memberships", "yt_outline_experimental_memberships_vd_theme_24", "feed/channel_memberships"},
    };
    /** YouTube's other apps: name, picture in the app, name of the app for Android. */
    private static final String[][] APPS = {
            {"YouTube Studio", "product_logo_youtube_studio_2024_q4_color_24", "com.google.android.apps.youtube.creator"},
            {"YouTube Music", "product_logo_youtube_music_2024_q4_color_24", "com.google.android.apps.youtube.music"},
            {"YouTube Kids", "product_logo_youtube_kids_2024_q4_color_24", "com.google.android.apps.youtube.kids"},
    };

    private final LinearLayout list;
    private final float density;
    private final int ink;

    /** Makes the page in the colours of the theme. "leaving" runs before a page of YouTube opens over it. */
    MorePage(Context context, boolean dark, Runnable leaving) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        ink = dark ? 0xFFF1F1F1 : 0xFF0F0F0F;
        setBackgroundColor(dark ? 0xFF000000 : 0xFFFFFFFF);
        // Touches beside the lines must not reach the list of Home below.
        setClickable(true);
        setOutlineProvider(null);
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        // At the bottom there is room for the floating bar.
        list.setPadding(0, dp(28), 0, dp(120));
        addView(list, new LayoutParams(-1, -2));
        Updates.look(context);
        String newer = Updates.ready(context);
        if (newer != null) update(newer);
        Activity screen = Utils.getActivity();
        if (screen != null && Faster.canHelp(context)) line("Make the app faster", "yt_outline_experimental_play_black_24", RED, () -> Faster.installAgain(screen));
        line("Downloads", "yt_outline_experimental_download_vd_theme_24", ink, () -> DownloadsPage.open(context));
        for (String[] page : PAGES) line(page[0], page[1], ink, () -> {
            leaving.run();
            web(page[2], true);
        });
        View border = new View(context);
        border.setBackgroundColor(dark ? 0x26FFFFFF : 0x1F000000);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        place.topMargin = place.bottomMargin = dp(8);
        list.addView(border, place);
        for (String[] app : APPS) line(app[0], app[1], 0, () -> app(app[2]));
        line("YouTube Labs", "yt_fill_experimental_youtube_labs_vd_theme_24", RED, () -> web("new", false));
    }

    /** The line for a newer version of this app, and below it what is new. */
    private void update(String version) {
        Context context = getContext();
        line("Update ready · " + version, "yt_outline_experimental_download_vd_theme_24", RED, () -> Updates.open(context));
        String news = Updates.news(context);
        if (news.isEmpty()) return;
        TextView text = new TextView(context);
        text.setText(news);
        text.setTextSize(13f);
        text.setTextColor(ink & 0x00FFFFFF | 0xB3000000);
        text.setPadding(dp(48), 0, dp(16), dp(12));
        text.setOnClickListener(view -> Updates.open(context));
        list.addView(text, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Adds one line: a picture, a name, and what a tap does. Colour 0 leaves the picture as it is. */
    private void line(String name, String picture, int colour, Runnable action) {
        Context context = getContext();
        LinearLayout line = new LinearLayout(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setBackground(new RippleDrawable(ColorStateList.valueOf(ink & 0x00FFFFFF | 0x1F000000), null, new android.graphics.drawable.ColorDrawable(0xFFFFFFFF)));
        line.setOnClickListener(view -> {
            try {
                action.run();
            } catch (Exception e) {
                Log.e(Setup.TAG, "could not open " + name, e);
            }
        });
        ImageView image = new ImageView(context);
        int id = getResources().getIdentifier(picture, "drawable", context.getPackageName());
        Drawable drawable = id == 0 ? null : context.getDrawable(id).mutate();
        if (drawable != null && colour != 0) drawable.setTint(colour);
        image.setImageDrawable(drawable);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(dp(24), dp(24));
        place.setMarginStart(dp(13));
        place.setMarginEnd(dp(11));
        line.addView(image, place);
        TextView text = new TextView(context);
        text.setText(name);
        text.setTextSize(15f);
        text.setTextColor(ink);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        line.addView(text);
        list.addView(line, new ViewGroup.LayoutParams(-1, dp(46)));
    }

    /** Opens an address of YouTube, in this app or in the browser. */
    private void web(String address, boolean here) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/" + address));
        if (here) {
            intent.setPackage(getContext().getPackageName());
        } else {
            // Without this, Android may ask which of the YouTube apps to take.
            intent.setSelector(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER));
        }
        getContext().startActivity(intent);
    }

    /**
     * Opens one of YouTube's other apps. When it is not on the phone, its page in the Play Store opens, or in the browser.
     * Goes past YouTube's screen: that one keeps errors to itself, and then nobody would know that the app is missing.
     */
    private void app(String name) {
        Intent[] ways = {
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(name),
                new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + name)),
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + name)),
        };
        for (Intent way : ways) {
            try {
                getContext().getApplicationContext().startActivity(way.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (Exception missing) {
                // The next way.
            }
        }
    }

    /** A size in dp as pixels. */
    private int dp(float size) {
        return Math.round(size * density);
    }
}
