package app.morphe.extension.shared.settings.preference.about;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import app.local.design.Updates;
import app.morphe.extension.shared.StringRef;
import app.morphe.extension.shared.Utils;

/** The page behind "About" at the end of the settings, and the first lines in the list of licences. */
public final class OwnPages {
    /** Says what this app is. The licences ask for this, with the date and with the words that it is a changed version. */
    private static final String WHAT_IT_IS = "YouTube Plus is a changed version of the YouTube app for Android.\n\n"
            + "It was made with the open-source project named in the notice below. On 1 January 2027 it was changed further: "
            + "another look, an own sign-in, downloads, an own name and an own signature.\n\n"
            + "It is not an official release of that project. That project, YouTube and Google did not make or check it and give no help for it.\n\n"
            + "The added and changed program parts are free software under the GNU General Public License, version 3. "
            + "Whoever gets this app may ask the person who gave it for the source code of these parts.\n";

    /** The button of the logo: the red field with its play sign, and the small plus. Drawn like the app icon. */
    private static final String LOGO = "<svg viewBox='0 0 48 48'>"
            + "<path style='fill:#FF0033' d='M10,13H32A7,7 0 0 1 39,20V31A7,7 0 0 1 32,38H10A7,7 0 0 1 3,31V20A7,7 0 0 1 10,13Z'/>"
            + "<path style='fill:#FFFFFF' d='M17,19.5V31.5L27.5,25.5Z'/>"
            + "<circle cx='37.5' cy='13.5' r='8.5' fill='#FFFFFF'/>"
            + "<path style='fill:#FF0033' d='M36.2,8.7H38.8V12.2H42.3V14.8H38.8V18.3H36.2V14.8H32.7V12.2H36.2Z'/></svg>";

    private OwnPages() {
    }

    /** The page behind "About": logo, name, version, and the way to the licences. It needs no internet. */
    public static String about(Context context) {
        return AboutDialogStyle.documentStart(context) + AboutDialogStyle.pageStart(true)
                + "<div class=\"dialog-header\"><div class=\"about-header\"><div class=\"app-logo\" style=\"padding:8px\">" + LOGO + "</div>"
                + "<div><div class=\"app-name\">YouTube Plus</div><div class=\"app-component\">A changed version of YouTube</div></div></div>"
                + "<div class=\"version-card\"><div class=\"version-label-row\"><span class=\"version-label\">"
                + StringRef.str("morphe_settings_about_version") + "</span></div><div class=\"version\">" + Updates.VERSION + "</div>"
                + "<div class=\"version-status\">YouTube " + youTubeVersion(context)
                + "" + update(context) + "<div class=\"version-hint\">Not made or checked by YouTube or Google.</div></div></div></div>"
                + "<div class=\"section\"><div class=\"tiles\"><a href=\"https://license/\" class=\"tile\" style=\"grid-column:1/-1\">"
                + AboutDialogStyle.linkIcon("https://license/") + "<span class=\"tile-title\">"
                + StringRef.str("morphe_settings_about_links_licenses") + "</span></a></div></div>"
                + AboutDialogStyle.pageEnd(StringRef.str("morphe_settings_close")) + "</body></html>";
    }

    /** One more line when a newer version is ready. */
    private static String update(Context context) {
        String newer = Updates.ready(context);
        return newer == null ? "" : "<div style=\"color:#E8323C\">Update ready: " + newer + ". Open \"More\" at the top of Home.</div>";
    }

    /** Puts our own parts at the start of the list of licences. The notice that has to stay is behind the first line. */
    static List<LicensesDialog.License> licences(List<LicensesDialog.License> others) {
        List<LicensesDialog.License> all = new ArrayList<>();
        all.add(new LicensesDialog.License("YouTube Plus", Arrays.asList(
                new LicensesDialog.LicenseContent("About this app", WHAT_IT_IS),
                LicensesDialog.LicenseContent.MORPHE_NOTICE, LicensesDialog.LicenseContent.GPL_3)));
        all.add(fromFile("Sign-in (microG)", "microg"));
        all.add(fromFile("MP3 files (jump3r)", "jump3r"));
        for (LicensesDialog.License one : others) {
            // This line is now the first one, with the same texts.
            if (!"Morphe".equals(one.name())) all.add(one);
        }
        return all;
    }

    /** One line of the list whose text is in a file of the app. */
    private static LicensesDialog.License fromFile(String name, String file) {
        String text = "";
        try (InputStream in = Utils.getContext().getAssets().open("licences/" + file + ".txt")) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] part = new byte[8192];
            for (int n; (n = in.read(part)) > 0; ) all.write(part, 0, n);
            text = new String(all.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.w("LocalDesign", "no licence text", e);
        }
        return new LicensesDialog.License(name, Collections.singletonList(new LicensesDialog.LicenseContent(name, text)));
    }

    /** The version of YouTube that this app is made from. */
    private static String youTubeVersion(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }
}
