package app.morphe.extension.shared.settings.preference.about;
import java.util.List;
/** Only for the compiler: the page with the licences. Not put into the app. */
class LicensesDialog {
    static final class License { License(String name, List<LicenseContent> texts) { } public String name() { return null; } }
    static final class LicenseContent { static LicenseContent MORPHE_NOTICE, GPL_3; LicenseContent(String title, String text) { } }
}
