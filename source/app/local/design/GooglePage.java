package app.local.design;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.PixelCopy;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

/**
 * Google's own sign-in page for phones, shown inside the app. What the user types goes from the page
 * straight to Google: this class never reads it. When Google is satisfied, the page leaves a one-time code
 * in a cookie. The code is traded for the lasting key of the account, and the page's cookies are deleted.
 *
 * Which page this is, what it asks the phone, and what comes after it follows the open source project microG
 * (GmsCore), Copyright 2013-2025 microG Project Team, licensed under the Apache License, Version 2.0. You may
 * obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0 . This version was written anew
 * and shortened for this app.
 */
final class GooglePage extends WebViewClient {
    private static final String SETUP = "https://accounts.google.com/EmbeddedSetup",
            AGAIN = "https://accounts.google.com/embedded/reauth/v2/android",
            CONTINUE = "https://accounts.google.com/signin/continue",
            PROGRAMMATIC = "https://accounts.google.com/o/oauth2/programmatic_auth",
            NEW_ACCOUNT = "https://accounts.google.com/signup";
    private static final String NO_ANSWER = "No answer from Google. Is the phone online?";
    /** The page is given up after the first time. It is shown after the second time even if it does not say that it is ready. */
    private static final long GIVE_UP_MS = 45000, SHOW_MS = 6000;
    /** How long the app waits until Google knows that the account is on this phone. It goes on without that, too. */
    private static final long REPORT_MS = 5000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean hasOwnFolder;

    /** The view that shows the page. */
    final WebView web;
    private final SignInScreen screen;
    private final String email;
    private final Runnable giveUp = this::giveUp, show = this::show;
    private boolean shown, done;
    /** True while a page of Google itself is open. Other pages, for example of a company, get no answers from the phone. */
    private volatile boolean atGoogle;

    /** Prepares the page. With an address it is for signing in to that account again. */
    GooglePage(SignInScreen screen, String email, boolean dark) {
        this.screen = screen;
        this.email = email;
        if (!hasOwnFolder) {
            hasOwnFolder = true;
            try {
                WebView.setDataDirectorySuffix("sign_in");
            } catch (IllegalStateException e) {
                Log.w(Setup.TAG, "the web view was already used", e);
            }
        }
        web = new WebView(screen);
        web.setVisibility(View.INVISIBLE);
        web.setBackgroundColor(dark ? Color.BLACK : Color.WHITE);
        web.setWebViewClient(this);
        web.addJavascriptInterface(new Phone(), "mm");
        WebSettings settings = web.getSettings();
        String name = settings.getUserAgentString();
        if (name.startsWith("Mozilla/5.0 (")) {
            name = "Mozilla/5.0 (Linux; Android " + Build.VERSION.RELEASE + "; " + Build.MODEL + " Build/" + Build.ID + "; wv)"
                    + name.substring(name.indexOf(')') + 1);
        }
        // "MinuteMaid" is Google's name for the page that is made for adding an account to a phone.
        settings.setUserAgentString(name + " MinuteMaid OcIdWebView ({\"os\":\"Android\",\"osVersion\":" + Build.VERSION.SDK_INT
                + ",\"app\":\"" + screen.getPackageName() + "\",\"callingAppId\":\"\",\"isDarkTheme\":" + dark + "})");
        settings.setJavaScriptEnabled(true);
        settings.setSupportMultipleWindows(false);
        settings.setSaveFormData(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setDatabaseEnabled(false);
        settings.setNeedInitialFocus(false);
        settings.setUseWideViewPort(false);
        settings.setSupportZoom(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        if (Build.VERSION.SDK_INT >= 33) settings.setAlgorithmicDarkeningAllowed(dark);
        else settings.setForceDark(dark ? WebSettings.FORCE_DARK_ON : WebSettings.FORCE_DARK_OFF);
    }

    /** Opens the page with empty cookies, as soon as Google knows the phone. */
    void open() {
        MAIN.postDelayed(giveUp, GIVE_UP_MS);
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.removeAllCookies(removed -> new Thread(() -> {
            try {
                CheckIn.ensure(screen);
                MAIN.post(() -> {
                    if (!done) web.loadUrl(address());
                });
            } catch (IOException e) {
                Log.w(Setup.TAG, "check-in did not work: " + e);
                MAIN.post(() -> fail(NO_ANSWER));
            }
        }, "sign-in").start());
    }

    /** Goes one step back inside the page. Returns false when there is none. */
    boolean back() {
        if (!shown || !web.canGoBack()) return false;
        web.goBack();
        return true;
    }

    /** Called when the page is no longer needed. Nothing of the visit stays on the phone. */
    void close() {
        done = true;
        MAIN.removeCallbacks(giveUp);
        MAIN.removeCallbacks(show);
        web.stopLoading();
        web.clearCache(true);
        web.clearHistory();
        web.destroy();
        WebStorage.getInstance().deleteAllData();
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
    }

    /** The address of Google's page, with the phone's language and country. */
    private String address() {
        Locale locale = Locale.getDefault();
        Uri.Builder address = Uri.parse(email == null ? SETUP : AGAIN).buildUpon()
                .appendQueryParameter("source", "android")
                .appendQueryParameter("xoauth_display_name", "Android Device")
                .appendQueryParameter("lang", locale.getLanguage())
                .appendQueryParameter("cc", locale.getCountry().toLowerCase(Locale.US))
                .appendQueryParameter("langCountry", locale.toString().toLowerCase(Locale.US))
                .appendQueryParameter("hl", locale.toString().replace("_", "-"))
                .appendQueryParameter("tmpl", "new_account");
        if (email != null) address.appendQueryParameter("Email", email);
        return address.build().toString();
    }

    /** Decides where a link leads. Making a new account opens in the phone's browser, links to other apps do nothing. */
    @Override
    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        Uri address = request.getUrl();
        if (!"https".equals(address.getScheme()) && !"http".equals(address.getScheme())) return true;
        String path = address.getPath();
        if (!request.isForMainFrame() || path == null || !path.contains("/signup") || !isGoogle(address.toString())) return false;
        String kind = address.getQueryParameter("biz");
        try {
            screen.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(kind == null ? NEW_ACCOUNT : NEW_ACCOUNT + "?biz=" + Uri.encode(kind))));
        } catch (RuntimeException e) {
            Log.w(Setup.TAG, "no browser", e);
        }
        return true;
    }

    /** A page starts to load: remembers whether it is one of Google's. */
    @Override
    public void onPageStarted(WebView view, String address, Bitmap icon) {
        atGoogle = isGoogle(address);
    }

    /** The address changed, also inside one page: looks whether the sign-in is finished. */
    @Override
    public void doUpdateVisitedHistory(WebView view, String address, boolean again) {
        look(address);
    }

    /** A page is loaded: shows it if it is the first one, and looks whether the sign-in is finished. */
    @Override
    public void onPageFinished(WebView view, String address) {
        if (done) return;
        if (shown) {
            matchFrame();
        } else if (address.contains("#identifier") || String.valueOf(Uri.parse(address).getPath()).endsWith("/identifier")) {
            show();
        } else if (isGoogle(address)) {
            MAIN.postDelayed(show, SHOW_MS);
        }
        look(address);
    }

    /** The page itself could not be loaded. */
    @Override
    public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
        if (request.isForMainFrame() && !shown) MAIN.post(() -> fail(NO_ANSWER));
    }

    /** Android closed the part that draws the page, for example because the phone had no memory left. */
    @Override
    public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
        MAIN.post(() -> fail("Android closed Google's page. Please close some other apps first."));
        return true;
    }

    /** True for a page of Google's sign-in. */
    private static boolean isGoogle(String address) {
        return address != null && address.startsWith("https://accounts.google.com/");
    }

    /** Google's page ends the sign-in by going to one of these addresses. */
    private void look(String address) {
        if (!isGoogle(address)) return;
        // Afterwards, because the page must not be closed while it is telling us something.
        if (address.endsWith("#close") || address.startsWith(CONTINUE)) MAIN.post(() -> finish(SETUP));
        else if (address.startsWith(PROGRAMMATIC)) MAIN.post(() -> finish(PROGRAMMATIC));
    }

    /** Shows the page over the waiting page. */
    private void show() {
        MAIN.removeCallbacks(show);
        if (done || shown) return;
        shown = true;
        MAIN.removeCallbacks(giveUp);
        web.setAlpha(0f);
        web.setVisibility(View.VISIBLE);
        web.animate().alpha(1f).setDuration(180).withEndAction(() -> {
            if (done) return;
            screen.hidePage();
            matchFrame();
        });
        web.requestFocus();
    }

    /** The page did not come in time. */
    private void giveUp() {
        fail(NO_ANSWER);
    }

    /** Ends with a problem, which our screen shows in place of the page. */
    private void fail(String text) {
        if (!done) screen.showProblem(text);
    }

    /** Gives the strips above and below the page the same colour as the page: takes it from a point at the page's left edge. */
    private void matchFrame() {
        web.postVisualStateCallback(0, new WebView.VisualStateCallback() {
            /** The page is drawn now, so its colour can be read. */
            @Override
            public void onComplete(long request) {
                if (done || web.getWidth() == 0 || web.getHeight() == 0) return;
                int[] place = new int[2];
                web.getLocationInWindow(place);
                int x = place[0] + 2, y = place[1] + web.getHeight() / 2;
                Bitmap dot = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
                try {
                    PixelCopy.request(screen.getWindow(), new Rect(x, y, x + 1, y + 1), dot, result -> {
                        if (result == PixelCopy.SUCCESS && !done) screen.paint(dot.getPixel(0, 0) | 0xFF000000);
                    }, MAIN);
                } catch (IllegalArgumentException e) {
                    Log.i(Setup.TAG, "the page's colour could not be read");
                }
            }
        });
    }

    /** The user is signed in at Google: takes the one-time code out of the cookies and goes on with it. */
    private void finish(String address) {
        if (done) return;
        String cookies = CookieManager.getInstance().getCookie(address), code = null;
        for (String cookie : (cookies == null ? "" : cookies).split(";")) {
            if (cookie.trim().startsWith("oauth_token=")) code = cookie.trim().substring("oauth_token=".length());
        }
        if (code == null || code.isEmpty()) {
            fail("Google's page was closed without a sign-in.");
            return;
        }
        String found = code;
        screen.showSaving();
        new Thread(() -> signIn(screen, found), "sign-in").start();
    }

    /** Trades the code for the account and its key, saves them, and tells our screen. */
    private static void signIn(SignInScreen screen, String code) {
        try {
            Map<String, String> answer = GoogleKeys.exchange(screen, code);
            String email = answer.get("Email"), key = answer.get("Token"), number = answer.get("accountId");
            if (email == null || key == null) throw new GoogleKeys.Refused("no account");
            String first = answer.get("firstName"), last = answer.get("lastName");
            String confirmed = GoogleKeys.confirm(screen, email, key).get("accountId");
            Accounts.add(screen, email, key, confirmed != null ? confirmed : number,
                    ((first == null ? "" : first) + " " + (last == null ? "" : last)).trim(), answer.get("services"));
            Thread report = new Thread(() -> {
                try {
                    CheckIn.report(screen.getApplicationContext());
                } catch (IOException e) {
                    Log.i(Setup.TAG, "check-in with the account did not work: " + e);
                }
            }, "check-in");
            report.start();
            report.join(REPORT_MS);
            MAIN.post(() -> screen.signedIn(email));
        } catch (GoogleKeys.Refused e) {
            Log.w(Setup.TAG, "Google refused the sign-in: " + e.getMessage());
            MAIN.post(() -> screen.showProblem("Google did not accept the sign-in (" + e.getMessage() + ")."));
        } catch (IOException | InterruptedException e) {
            Log.w(Setup.TAG, "the sign-in did not work: " + e);
            MAIN.post(() -> screen.showProblem(NO_ANSWER));
        }
    }

    /** Calls a function of the page, on the thread that the page needs. */
    private void call(String script) {
        MAIN.post(() -> {
            if (!done && atGoogle) web.evaluateJavascript(script, null);
        });
    }

    /**
     * What Google's page may ask the phone or tell it. The names are Google's. The page learns no phone number,
     * no contacts and nothing about the SIM card. Most of what it tells is not needed here.
     */
    private final class Phone {
        /** The accounts that are already in the app, so that the page does not add one twice. */
        @JavascriptInterface
        public String getAccounts() {
            JSONArray accounts = new JSONArray();
            if (atGoogle) {
                for (JSONObject account : Accounts.all(screen)) accounts.put(account.optString("email"));
            }
            return accounts.toString();
        }

        /** The number that Google gave this phone at the check-in. */
        @JavascriptInterface
        public String getAndroidId() {
            long phone = atGoogle ? CheckIn.phone(screen) : 0;
            return phone == 0 ? null : Long.toHexString(phone);
        }

        /** The page is ready to be seen. */
        @JavascriptInterface
        public void showView() {
            MAIN.post(GooglePage.this::show);
        }

        /** The sign-in is finished. */
        @JavascriptInterface
        public void closeView() {
            MAIN.post(() -> {
                if (atGoogle) finish(SETUP);
            });
        }

        /** The user does not want to sign in. */
        @JavascriptInterface
        public void skipLogin() {
            MAIN.post(() -> {
                if (!done) screen.goBack();
            });
        }

        /** Shows the keyboard for the field that the page has chosen. */
        @JavascriptInterface
        public void showKeyboard() {
            MAIN.post(() -> screen.getSystemService(InputMethodManager.class).showSoftInput(web, InputMethodManager.SHOW_IMPLICIT));
        }

        /** Hides the keyboard. */
        @JavascriptInterface
        public void hideKeyboard() {
            MAIN.post(() -> screen.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(web.getWindowToken(), 0));
        }

        /** The page wants a proof that only Google's own services can make. It goes on when it hears that there is none. */
        @JavascriptInterface
        public void getDroidGuardResult(String request) {
            call("window.setDgResult('null')");
        }

        /** The page wants a security key or passkey. That needs Google's own services, so the user gets the page's other ways. */
        @JavascriptInterface
        public void startFido2SignRequest(String request) {
            call("window.setFido2SkResult({\"errorCode\":9,\"errorMessage\":\"Security keys do not work here\"})");
        }

        /** The version of Google's services that the answers fit to. */
        @JavascriptInterface
        public int getPlayServicesVersionCode() {
            return GoogleKeys.SERVICES_VERSION;
        }

        /** The same for the part that signs in. */
        @JavascriptInterface
        public int getAuthModuleVersionCode() {
            return GoogleKeys.SERVICES_VERSION;
        }

        /** The version of Android. */
        @JavascriptInterface
        public int getBuildVersionSdk() {
            return Build.VERSION.SDK_INT;
        }

        /** The form of the phone's answers. */
        @JavascriptInterface
        public int getDeviceDataVersionInfo() {
            return 1;
        }

        /** Not counted. */
        @JavascriptInterface
        public int getDeviceContactsCount() {
            return -1;
        }

        /** Not told. */
        @JavascriptInterface
        public int getSimState() {
            return 0;
        }

        /** Not told. */
        @JavascriptInterface
        public String getSimSerial() {
            return null;
        }

        /** Not told. */
        @JavascriptInterface
        public String getPhoneNumber() {
            return null;
        }

        /** Not told. */
        @JavascriptInterface
        public String fetchVerifiedPhoneNumber() {
            return null;
        }

        /** Not told. */
        @JavascriptInterface
        public boolean hasPhoneNumber() {
            return false;
        }

        /** Not told. */
        @JavascriptInterface
        public boolean hasTelephony() {
            return false;
        }

        /** The one who uses the app may add accounts to it. */
        @JavascriptInterface
        public boolean isUserOwner() {
            return true;
        }

        /** No account is left out. */
        @JavascriptInterface
        public String getAllowedDomains() {
            return "[]";
        }

        /** The phone was not reset. */
        @JavascriptInterface
        public String getFactoryResetChallenges() {
            return "[]";
        }

        /** Not needed. */
        @JavascriptInterface
        public void addAccount(String account) {
        }

        /** Not needed: the name and password stay between the page and Google. */
        @JavascriptInterface
        public void attemptLogin(String account, String password) {
        }

        /** Not needed. */
        @JavascriptInterface
        public void backupSyncOptIn(String account) {
        }

        /** Not needed: no such request is running. */
        @JavascriptInterface
        public void cancelFido2SignRequest() {
        }

        /** Not needed. */
        @JavascriptInterface
        public void clearOldLoginAttempts() {
        }

        /** Not needed. */
        @JavascriptInterface
        public void fetchIIDToken(String entity) {
        }

        /** Not needed: the back key does this. */
        @JavascriptInterface
        public void goBack() {
        }

        /** Not needed. */
        @JavascriptInterface
        public void launchEmergencyDialer() {
        }

        /** Not written down, because it can hold private things. */
        @JavascriptInterface
        public void log(String text) {
        }

        /** Not needed. */
        @JavascriptInterface
        public void notifyOnTermsOfServiceAccepted() {
        }

        /** Not needed: no such request is running. */
        @JavascriptInterface
        public void sendFido2SkUiEvent(String event) {
        }

        /** Not needed: the address comes with Google's answer. */
        @JavascriptInterface
        public void setAccountIdentifier(String account) {
        }

        /** Not needed: the page has its own buttons. */
        @JavascriptInterface
        public void setAllActionsEnabled(boolean on) {
        }

        /** Not needed. */
        @JavascriptInterface
        public void setBackButtonEnabled(boolean on) {
        }

        /** Not needed. */
        @JavascriptInterface
        public void setNewAccountCreated() {
        }

        /** Not needed: the page has its own buttons. */
        @JavascriptInterface
        public void setPrimaryActionEnabled(boolean on) {
        }

        /** Not needed: the page has its own buttons. */
        @JavascriptInterface
        public void setPrimaryActionLabel(String text, int kind) {
        }

        /** Not needed: the page has its own buttons. */
        @JavascriptInterface
        public void setSecondaryActionEnabled(boolean on) {
        }

        /** Not needed: the page has its own buttons. */
        @JavascriptInterface
        public void setSecondaryActionLabel(String text, int kind) {
        }

        /** Not needed. */
        @JavascriptInterface
        public void startAfw() {
        }
    }
}
