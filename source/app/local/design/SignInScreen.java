package app.local.design;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.ResultReceiver;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONObject;

import java.io.IOException;
import java.util.List;

/**
 * The app's own screen for Google accounts: signing in on Google's page, signing in again when a key no
 * longer works, the list of accounts, and the install of MicroG for those who want that way instead. It
 * runs in a process of its own (see the manifest), so Google's page has its cookies apart from YouTube's,
 * and the app can be started anew from here. It tells everything on the page itself and has no messages.
 */
public class SignInScreen extends Activity {
    /** What the screen is opened for. Without a word about it, it is for the account whose key Google refused. */
    static final String TASK = "task", ADD = "add", ACCOUNTS = "accounts", MICROG = "microg";
    private static final String REPAIR = "repair";
    /** More about the task: whether the app is dark now, and who waits for the new account. */
    static final String DARK = "dark", ADDED = "added";

    private String task;
    /** The account that must sign in again, or null. */
    private String refused;
    private int paper, ink, grey, soft, dp;
    private FrameLayout root;
    private View page;
    private GooglePage google;
    /** True while the new account is being saved. The back key does nothing in this moment. */
    private boolean saving;
    /** True while the list of accounts is shown. */
    private boolean atList;

    /** Called when the screen opens: prepares it in the app's colours and shows the page for its task. */
    @Override
    protected void onCreate(Bundle saved) {
        task = getIntent().getStringExtra(TASK);
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean dark = getIntent().getBooleanExtra(DARK, night == Configuration.UI_MODE_NIGHT_YES);
        if (task == null) {
            JSONObject account = Accounts.refused(this);
            task = account == null ? ADD : REPAIR;
            if (account != null) {
                refused = account.optString("email");
                dark = account.optBoolean("dark", dark);
            }
        }
        setTheme(dark ? android.R.style.Theme_DeviceDefault_NoActionBar : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        super.onCreate(saved);
        paper = dark ? Color.BLACK : Color.WHITE;
        ink = dark ? 0xFFF1F1F1 : 0xFF0F0F0F;
        grey = dark ? 0xFFAAAAAA : 0xFF606060;
        soft = dark ? 0xFF1F1F1F : 0xFFF2F2F2;
        dp = Math.max(1, Math.round(getResources().getDisplayMetrics().density));

        root = new FrameLayout(this);
        root.setOnApplyWindowInsetsListener(SignInScreen::keepClear);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        setContentView(root);
        // Only now: opening the page sets this back, and Android would lay a white veil behind its buttons.
        getWindow().setNavigationBarContrastEnforced(false);
        paint(paper);
        if (Build.VERSION.SDK_INT >= 33) NewBack.listen(this);

        if (MicroG.isInstalling(this)) {
            showInstalling();
            MicroG.waitFor(this);
        } else if (MICROG.equals(task)) {
            installMicroG();
        } else if (microGAnswers()) {
            MicroG.next(this);
        } else {
            showStart();
        }
    }

    /** Called when the user comes back to this screen, for example from MicroG's sign-in: then the app starts anew. */
    @Override
    protected void onRestart() {
        super.onRestart();
        if (google == null && !saving && !MicroG.isInstalling(this) && microGAnswers()) MicroG.next(this);
    }

    /** Closes Google's page together with the screen. */
    @Override
    protected void onDestroy() {
        closeGoogle();
        super.onDestroy();
    }

    /** The back key, on phones where Android still reports it here. */
    @Override
    public void onBackPressed() {
        goBack();
    }

    /** Goes back inside Google's page, from Google's page to our page, or out of the screen. */
    void goBack() {
        if (saving) return;
        if (google == null) leave();
        else if (!google.back()) showStart();
    }

    /** Goes back to the list of accounts if the user came from there, or out of the screen. */
    private void leave() {
        if (ACCOUNTS.equals(task) && !atList && !Accounts.all(this).isEmpty()) showAccounts();
        else finish();
    }

    /** True when MicroG is there and the app has no accounts of its own: then the accounts are MicroG's work. */
    private boolean microGAnswers() {
        return !Accounts.answers(this);
    }

    /** Shows the first page of the task. */
    private void showStart() {
        if (ACCOUNTS.equals(task) && !Accounts.all(this).isEmpty()) showAccounts();
        else showFirst();
    }

    /** The page before Google's page: says what happens, and offers the other ways. */
    private void showFirst() {
        boolean again = REPAIR.equals(task);
        LinearLayout page = page(again ? "Please sign in again" : Accounts.all(this).isEmpty() ? "Sign in to YouTube" : "Add an account",
                (again ? "Google no longer accepts the saved key of " + refused + ".\n\n" : "")
                        + "Google's own page opens next. Your password goes only to Google. This app keeps the key to your "
                        + "account, encrypted, on this phone.");
        addButton(page, "Sign in with Google", this::openGoogle).requestFocus();
        if (MicroG.canBeAdded(this) && !again) addLink(page, "Use MicroG instead", this::installMicroG);
        addLink(page, "Not now", this::leave);
        show(page);
    }

    /** Opens Google's page. Until it is there, a page with a turning circle is shown. */
    private void openGoogle() {
        showWait("Opening Google…");
        try {
            google = new GooglePage(this, refused, paper != Color.WHITE);
            root.addView(google.web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            google.open();
        } catch (RuntimeException e) {
            Log.e(Setup.TAG, "no web view", e);
            showProblem("This phone shows no web pages inside apps. Please switch on \"Android System WebView\" in the phone's settings.");
        }
    }

    /** Takes Google's page away. */
    private void closeGoogle() {
        if (google == null) return;
        root.removeView(google.web);
        google.close();
        google = null;
        paint(paper);
    }

    /** Google's work is done and the account is saved: YouTube hears about it and goes on. */
    void signedIn(String email) {
        if (isDestroyed()) return;
        setResult(RESULT_OK);
        ResultReceiver waiting = getIntent().getParcelableExtra(ADDED);
        if (waiting != null) {
            Bundle account = new Bundle();
            account.putString("authAccount", email);
            account.putString("accountType", Accounts.TYPE);
            waiting.send(RESULT_OK, account);
        }
        if (ACCOUNTS.equals(task)) showAccounts();
        else finish();
    }

    /** The page while the key is fetched and the account is saved. */
    void showSaving() {
        showWait("Signing in…");
        saving = true;
    }

    /** A page with a title and a turning circle. */
    private void showWait(String title) {
        LinearLayout page = page(title, null);
        addCircle(page);
        show(page);
    }

    /** Something did not work: says what, and lets the user try again. */
    void showProblem(String text) {
        if (isDestroyed()) return;
        LinearLayout page = page("That did not work", text);
        addButton(page, "Try again", this::showStart).requestFocus();
        addLink(page, "Not now", this::leave);
        show(page);
    }

    /** The list of the accounts in the app. Each can be removed here. */
    private void showAccounts() {
        List<JSONObject> accounts = Accounts.all(this);
        LinearLayout page = page(accounts.size() == 1 ? "Your account" : "Your accounts", "Signed in to this app, without MicroG.");
        for (JSONObject account : accounts) addAccount(page, account.optString("name"), account.optString("email"));
        addButton(page, "Done", this::finish).requestFocus();
        addLink(page, "Add another account", this::showFirst);
        show(page);
        atList = true;
    }

    /** Asks before an account is removed. */
    private void askToRemove(String email) {
        LinearLayout page = page("Remove this account?", email + " is taken out of this app, and the app starts again. "
                + "Your Google account itself stays as it is.");
        addButton(page, "Remove", () -> remove(email));
        addLink(page, "Keep it", this::showAccounts).requestFocus();
        show(page);
    }

    /** Removes an account. The app is closed for it and then starts again, signed out from this account. */
    private void remove(String email) {
        MicroG.stopApp(this);
        try {
            Accounts.remove(this, email);
        } catch (IOException e) {
            Log.e(Setup.TAG, "could not remove the account", e);
            showProblem("The account could not be removed.");
            return;
        }
        MicroG.startApp(this);
    }

    /** Installs the MicroG that is inside the app. Android asks the user first. */
    private void installMicroG() {
        showInstalling();
        MicroG.install(this);
    }

    /** The page while MicroG is being installed. */
    private void showInstalling() {
        LinearLayout page = page("Installing MicroG", "It is already inside this app. Allow the install when Android asks. It takes up to a minute.");
        addCircle(page);
        show(page);
    }

    /** MicroG was not installed: shows the reason, or the first page when the user said no. */
    void microGMissing(String reason) {
        if (reason != null) showProblem("MicroG was not installed: " + reason);
        else if (MICROG.equals(task)) finish();
        else showStart();
    }

    /** Puts a page on the screen in place of the one before. */
    private void show(LinearLayout next) {
        closeGoogle();
        saving = false;
        atList = false;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(next);
        if (page != null) root.removeView(page);
        page = scroll;
        root.addView(page, 0);
        next.setAlpha(0f);
        next.animate().alpha(1f).setDuration(180);
    }

    /** Takes our page away behind Google's page. Its circle would go on turning there and cost battery. */
    void hidePage() {
        if (page != null) page.setVisibility(View.INVISIBLE);
    }

    /** Colours the whole screen, and makes the signs of the status bar easy to see on it. */
    void paint(int colour) {
        root.setBackgroundColor(colour);
        boolean bright = Color.luminance(colour) > 0.5f;
        if (Build.VERSION.SDK_INT >= 30) {
            int dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars != null) bars.setSystemBarsAppearance(bright ? dark : 0, dark);
        } else {
            root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | (bright ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        }
    }

    /** Keeps the page clear of the status bar, the navigation bar, the camera and the keyboard. */
    private static WindowInsets keepClear(View view, WindowInsets room) {
        if (Build.VERSION.SDK_INT >= 30) {
            Insets taken = room.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(taken.left, taken.top, taken.right, taken.bottom);
            return WindowInsets.CONSUMED;
        }
        view.setPadding(room.getSystemWindowInsetLeft(), room.getSystemWindowInsetTop(),
                room.getSystemWindowInsetRight(), room.getSystemWindowInsetBottom());
        return room.consumeSystemWindowInsets();
    }

    /** Starts a page: the app's icon, a title and, if there is one, a short text. */
    private LinearLayout page(String title, String text) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setPadding(32 * dp, 32 * dp, 32 * dp, 32 * dp);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        page.addView(icon, 88 * dp, 88 * dp);
        addText(page, title, 24, ink, 24 * dp).setTypeface(Typeface.DEFAULT_BOLD);
        if (text != null) addText(page, text, 16, grey, 12 * dp);
        return page;
    }

    /** Adds one centred text. */
    private TextView addText(LinearLayout page, String text, int size, int colour, int above) {
        TextView view = text(text, size, colour);
        view.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        place.topMargin = above;
        page.addView(view, place);
        return view;
    }

    /** Makes one text. */
    private TextView text(String text, int size, int colour) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(colour);
        return view;
    }

    /** Adds the filled round button of a page. */
    private TextView addButton(LinearLayout page, String text, Runnable action) {
        TextView button = addText(page, text, 16, paper, 32 * dp);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(round(ink, 100));
        return press(button, action);
    }

    /** Adds a button that is only a text. */
    private TextView addLink(LinearLayout page, String text, Runnable action) {
        return press(addText(page, text, 16, ink, 8 * dp), action);
    }

    /** Lets a text work as a button. */
    private TextView press(TextView view, Runnable action) {
        view.setPadding(32 * dp, 14 * dp, 32 * dp, 14 * dp);
        view.setFocusable(true);
        view.setOnClickListener(pressed -> action.run());
        return view;
    }

    /** Adds a circle that turns while the app works. */
    private void addCircle(LinearLayout page) {
        ProgressBar circle = new ProgressBar(this);
        circle.setIndeterminateTintList(ColorStateList.valueOf(ink));
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(40 * dp, 40 * dp);
        place.topMargin = 32 * dp;
        page.addView(circle, place);
    }

    /** Adds one account of the list: its name and address, and the button to remove it. */
    private void addAccount(LinearLayout page, String name, String email) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(20 * dp, 6 * dp, 6 * dp, 6 * dp);
        card.setBackground(round(soft, 24));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        if (!name.isEmpty()) words.addView(text(name, 16, ink));
        words.addView(text(email, 14, name.isEmpty() ? ink : grey));
        card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView remove = press(text("Remove", 14, ink), () -> askToRemove(email));
        remove.setTypeface(Typeface.DEFAULT_BOLD);
        remove.setPadding(16 * dp, 14 * dp, 16 * dp, 14 * dp);
        card.addView(remove);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        place.topMargin = 16 * dp;
        page.addView(card, place);
    }

    /** A filled shape with round corners. */
    private GradientDrawable round(int colour, int corner) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(colour);
        shape.setCornerRadius(corner * dp);
        return shape;
    }

    /** The back gesture as Android 13 and newer report it. In a class of its own, because older phones do not know it. */
    private static final class NewBack {
        /** Listens to the gesture as long as the screen is open. */
        static void listen(SignInScreen screen) {
            screen.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, screen::goBack);
        }
    }
}
