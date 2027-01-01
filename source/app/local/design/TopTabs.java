package app.local.design;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;

import com.google.protobuf.MessageLite;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import app.morphe.extension.shared.Utils;

/**
 * The tabs at the top of Home: Home, Subs, Music, Live, Podcasts, and the ones the user adds.
 * YouTube's app can show such tabs itself, only its server does not send them. They are put into the
 * answer for Home here, and YouTube's own code does the rest: loading, swiping and scrolling.
 */
public final class TopTabs {
    /** Ends every title of ours. It is not visible, and tells our row from the rows of channel pages. */
    private static final char MARK = '\u200B';
    private static final String HOME = "FEwhat_to_watch", SUBS = "FEsubscriptions";
    /** Our own small settings: the names of the tabs the user wants, one per line. */
    private static final String KEY = "top_tabs";
    private static final String USUAL = "Subs\nMusic\nLive\nPodcasts";

    /** Numbers of the parts in YouTube's answers. */
    private static final int TAB = 58174010, LIST = 49399797, RELOAD = 60487319, OPEN_PAGE = 48687626, PAGE_ADDRESS = 80226972;

    /** One page that can be a tab or an entry of "More". */
    static final class Page {
        final String name, id, link, icon;

        /** Keeps the name to show, the page's name inside YouTube (or "#" and a topic), its web address and its picture in the app. */
        Page(String name, String id, String link, String icon) {
            this.name = name;
            this.id = id;
            this.link = link;
            this.icon = icon;
        }
    }

    static final Page[] PAGES = {
            new Page("Subs", SUBS, "feed/subscriptions", "yt_outline_experimental_subscriptions_vd_theme_24"),
            new Page("Music", "UC-9-kyTW8ZkZNDHQJ6FgpwQ", "channel/UC-9-kyTW8ZkZNDHQJ6FgpwQ", "yt_outline_music_vd_theme_24"),
            new Page("Live", "UC4R8DWoMoI7CAwX8_LjQHig", "channel/UC4R8DWoMoI7CAwX8_LjQHig", "yt_outline_experimental_live_vd_theme_24"),
            new Page("Podcasts", "#podcast", "hashtag/podcast", "yt_outline_experimental_podcast_vd_theme_24"),
            new Page("Gaming", "#gaming", "channel/UCOpNcN46UbXVtpKMrmU4Abg", "yt_outline_experimental_gaming_vd_theme_24"),
            new Page("Sports", "UCEgdi0XIXXZ-qJOFPf4JSKw", "channel/UCEgdi0XIXXZ-qJOFPf4JSKw", "yt_outline_experimental_trophy_vd_theme_24"),
            new Page("News", "UCYfdidRxbB8Qhf0Nx7ioOYw", "channel/UCYfdidRxbB8Qhf0Nx7ioOYw", "yt_outline_experimental_news_vd_theme_24"),
            new Page("Learning", "UCtFRv9O2AHqOZjjynzrv-xg", "channel/UCtFRv9O2AHqOZjjynzrv-xg", "yt_outline_experimental_lightbulb_vd_theme_24"),
            new Page("Fashion", "#fashion", "channel/UCrpQ4p1Ql_hG8rKXIKM1MOQ", "yt_outline_experimental_fashion_vd_theme_24"),
    };

    /** A list of tabs that was made here. The code of Home knows it by this type and lets the finger swipe between the tabs. */
    public static final class Ours extends ArrayList<Object> {
    }

    private TopTabs() {
    }

    /** Called with the tabs of every page that YouTube is about to show. Gives Home our tabs and leaves other pages as they are. */
    public static List<?> addTabs(List<?> tabs) {
        try {
            if (tabs == null || tabs.size() != 1) return tabs;
            MessageLite home = (MessageLite) tabs.get(0);
            byte[] data = home.toByteArray();
            byte[] id = find(find(data, TAB), 11);
            if (id == null || !HOME.equals(new String(id, StandardCharsets.UTF_8))) return tabs;
            PlainLists.homeArrives();
            Ours all = new Ours();
            // YouTube's own tab for Home has no title, because it expects no row.
            all.add(Bridge.parse(home, join(data, part(TAB, text(2, "Home" + MARK)))));
            for (String name : chosen(Utils.getContext())) all.add(Bridge.parse(home, tab(name)));
            return all.size() > 1 ? all : tabs;
        } catch (Throwable t) {
            // Home must open even if this fails.
            Log.e(Setup.TAG, "could not add the tabs at the top", t);
            return tabs;
        }
    }

    /**
     * Called with the pages that come where a tab expects only a list. Without an account YouTube sends
     * such a page for "Subs". Gives the list inside it, so the tab shows "Sign in" and is not empty.
     */
    public static MessageLite listOf(List<?> tabs, MessageLite empty) {
        try {
            if (tabs.size() != 1) return empty;
            byte[] data = find(((MessageLite) tabs.get(0)).toByteArray(), TAB), id = find(data, 11), list = find(find(data, 4), LIST);
            if (list == null || id == null || !SUBS.equals(new String(id, StandardCharsets.UTF_8))) return empty;
            return Bridge.parse(empty, part(LIST, list));
        } catch (Throwable t) {
            Log.e(Setup.TAG, "could not take the list out of a page", t);
            return empty;
        }
    }

    /** True when this title belongs to one of our tabs. */
    static boolean isOurs(CharSequence title) {
        return title != null && title.length() > 0 && title.charAt(title.length() - 1) == MARK;
    }

    /** The title as it is shown, without our invisible sign. */
    static String shown(CharSequence title) {
        return isOurs(title) ? title.subSequence(0, title.length() - 1).toString() : String.valueOf(title);
    }

    /** The names of the tabs the user wants, in their order. Own topics begin with "#". */
    static Set<String> chosen(Context context) {
        Set<String> all = read(own(context).getString(KEY, USUAL));
        // Without any tab the row would be gone, and with it the "+" that brings tabs back.
        return all.isEmpty() ? read(USUAL) : all;
    }

    /** Reads names that stand one per line. Pages that no longer exist are left out. */
    private static Set<String> read(String names) {
        LinkedHashSet<String> all = new LinkedHashSet<>();
        for (String line : names.split("\n")) {
            // Android adds spaces to a saved text that ends with a new line.
            String name = line.trim();
            if (name.startsWith("#") ? name.length() > 1 : page(name) != null) all.add(name);
        }
        return all;
    }

    /** Saves the tabs the user wants. The pages come in their usual order, own topics after them. */
    static void choose(Context context, Set<String> names) {
        ArrayList<String> all = new ArrayList<>();
        for (Page page : PAGES) if (names.contains(page.name)) all.add(page.name);
        for (String name : names) if (name.startsWith("#")) all.add(name);
        own(context).edit().putString(KEY, TextUtils.join("\n", all)).apply();
    }

    /** Our own small settings file. */
    private static SharedPreferences own(Context context) {
        return context.getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
    }

    /** Writes one tab as YouTube's server would: title, page, and the address under which its content is loaded when it is opened. */
    private static byte[] tab(String name) {
        boolean own = name.startsWith("#");
        String id = own ? name : page(name).id, sign = id, title = name;
        if (own) title = name.substring(1, 2).toUpperCase(Locale.getDefault()) + name.substring(2);
        byte[] what = null;
        if (id.startsWith("#")) {
            // YouTube's page for a topic.
            String word = id.substring(1).replace(" ", "").toLowerCase(Locale.ROOT);
            id = "FEhashtag";
            sign = id + word;
            what = part(93, join(text(1, word), new byte[]{0x18, 1}));
        } else if (id.startsWith("UC")) {
            // A channel has several pages: the first one is meant.
            what = text(2, "featured");
        }
        byte[] page = text(2, id);
        if (what != null) page = join(page, text(3, Uri.encode(Base64.encodeToString(what, Base64.NO_WRAP))));
        byte[] content = part(LIST, part(2, part(RELOAD, text(1, address(page)))));
        return part(TAB, join(part(1, part(OPEN_PAGE, page)), text(2, title + MARK), part(4, content), text(11, sign)));
    }

    /** The page with this name, or null when there is none. */
    private static Page page(String name) {
        for (Page page : PAGES) if (page.name.equals(name)) return page;
        return null;
    }

    /** The address ("continuation") under which YouTube gives the content of a page. */
    private static String address(byte[] page) {
        return Uri.encode(Base64.encodeToString(part(PAGE_ADDRESS, page), Base64.NO_WRAP | Base64.URL_SAFE));
    }

    /** Writes a text with its number. */
    private static byte[] text(int number, String text) {
        return part(number, text.getBytes(StandardCharsets.UTF_8));
    }

    /** Writes a part with its number and length. */
    private static byte[] part(int number, byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length + 10);
        number(out, ((long) number << 3) | 2);
        number(out, data.length);
        out.write(data, 0, data.length);
        return out.toByteArray();
    }

    /** Writes a number in the short form of this format: seven bits per byte. */
    private static void number(ByteArrayOutputStream out, long value) {
        for (; value > 127; value >>>= 7) out.write((int) (value & 127) | 128);
        out.write((int) value);
    }

    /** Puts pieces one after the other. */
    private static byte[] join(byte[]... pieces) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] piece : pieces) out.write(piece, 0, piece.length);
        return out.toByteArray();
    }

    /** Finds the first part with this number. Gives null when there is none. */
    private static byte[] find(byte[] data, int wanted) {
        int[] at = {0};
        while (data != null && at[0] < data.length) {
            long head = read(data, at);
            int kind = (int) (head & 7);
            if (kind == 0) {
                read(data, at);
            } else if (kind == 1) {
                at[0] += 8;
            } else if (kind == 5) {
                at[0] += 4;
            } else if (kind == 2) {
                int length = (int) read(data, at);
                if (head >>> 3 == wanted) return Arrays.copyOfRange(data, at[0], at[0] + length);
                at[0] += length;
            } else {
                return null;
            }
        }
        return null;
    }

    /** Reads a number in the short form and moves the position behind it. */
    private static long read(byte[] data, int[] at) {
        long value = 0;
        for (int shift = 0; ; shift += 7) {
            byte b = data[at[0]++];
            value |= (long) (b & 127) << shift;
            if (b >= 0) return value;
        }
    }
}
