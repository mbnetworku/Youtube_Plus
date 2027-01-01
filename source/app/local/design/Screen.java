package app.local.design;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;

/** What the Downloads page and its player have in common: the app's colours, pages from edge to edge, and small helpers to build them. */
abstract class Screen extends Activity {
    /** Our own note of the theme that the app had last. A notification can open these pages before YouTube itself has started. */
    private static final String DARK = "dark", WAITING = "waiting";
    private static final int PICTURE = 1;

    boolean dark;
    /** The colours of the page: behind everything, for words, for less important words, and for soft areas. */
    int paper, ink, grey, soft;
    FrameLayout root;
    /** The file whose new picture the user is choosing at the moment. */
    private String waiting;

    /** Builds the screen again if the app turned out to be white and not dark, or the other way round. */
    private void checkColours() {
        if (!isFinishing() && !isDestroyed() && Utils.isDarkModeEnabled() != dark) recreate();
    }

    /** Called when the screen opens: takes over the app's colours and makes an empty page over the whole screen. */
    @Override protected void onCreate(Bundle saved) {
        SharedPreferences own = getSharedPreferences(Setup.OWN_FILE, Context.MODE_PRIVATE);
        boolean known = Utils.isDarkModeStatusKnown();
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        dark = known ? Utils.isDarkModeEnabled() : own.getBoolean(DARK, night);
        if (known) own.edit().putBoolean(DARK, dark).apply();
        else Utils.setIsDarkModeEnabled(dark);
        setTheme(dark ? android.R.style.Theme_DeviceDefault_NoActionBar : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        super.onCreate(saved);
        // Opened without the app before it: the app reads its own colour setting a moment later.
        if (!known) {
            getWindow().getDecorView().post(this::checkColours);
            getWindow().getDecorView().postDelayed(this::checkColours, 1000);
        }
        if (saved != null) waiting = saved.getString(WAITING);
        paper = dark ? Color.BLACK : Color.WHITE;
        ink = dark ? 0xFFF1F1F1 : 0xFF0F0F0F;
        grey = dark ? 0xFFAAAAAA : 0xFF606060;
        soft = dark ? 0xFF1F1F1F : 0xFFF2F2F2;
        root = new FrameLayout(this);
        root.setBackgroundColor(paper);
        root.setOnApplyWindowInsetsListener(this::takeRoom);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        // On some tablets and car radios the page ends above the navigation bar. What is behind it has the same colour then.
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(paper));
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowManager.LayoutParams window = getWindow().getAttributes();
        window.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(window);
        setContentView(root);
        // Only now: opening the page sets this back, and Android would lay a white veil behind its buttons.
        getWindow().setNavigationBarContrastEnforced(false);
        showSigns(!dark);
    }

    /** Makes the signs in the status bar dark for a bright page, or bright for a dark one. */
    void showSigns(boolean darkSigns) {
        if (Build.VERSION.SDK_INT >= 30) {
            int both = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars != null) bars.setSystemBarsAppearance(darkSigns ? both : 0, both);
        } else {
            root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | (darkSigns ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        }
    }

    /** Shows or hides the phone's bars. Hidden ones come for a moment when the user wipes from the edge. */
    void showBars(boolean show) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars == null) return;
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (show) bars.show(WindowInsets.Type.systemBars());
            else bars.hide(WindowInsets.Type.systemBars());
        } else {
            int hidden = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION, now = root.getSystemUiVisibility();
            root.setSystemUiVisibility(show ? now & ~hidden : now | hidden);
        }
    }

    /** Hears from Android how much the status bar, the navigation bar and the camera take at each side. */
    private WindowInsets takeRoom(View view, WindowInsets room) {
        if (Build.VERSION.SDK_INT >= 30) {
            Insets taken = room.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            keepClear(taken.left, taken.top, taken.right, taken.bottom);
        } else {
            keepClear(room.getStableInsetLeft(), room.getStableInsetTop(), room.getStableInsetRight(), room.getStableInsetBottom());
        }
        return room;
    }

    /** Keeps the important things of the page away from the edges that Android uses. */
    abstract void keepClear(int left, int top, int right, int bottom);

    /** A file was changed in one of the sheets: shows it as it is now. Null means that it was deleted. */
    abstract void changed(SavedFile file);

    /** Opens the phone's own picture chooser. The chosen picture becomes the picture of this file. */
    void choosePicture(SavedFile file) {
        waiting = file.key;
        Intent any = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(Build.VERSION.SDK_INT >= 33 ? new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*") : any, PICTURE);
        } catch (ActivityNotFoundException e) {
            try {
                startActivityForResult(any, PICTURE);
            } catch (ActivityNotFoundException none) {
                Log.w(Setup.TAG, "no picture chooser", none);
                FileSheets.tell(this, "This phone has no app to choose a picture.");
            }
        }
    }

    /** The user has chosen a picture, or went back without one. */
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        Uri picture = data == null ? null : data.getData();
        if (request == PICTURE && result == RESULT_OK && picture != null && waiting != null) FileSheets.takePicture(this, waiting, picture);
        waiting = null;
    }

    /** Android may close this screen while the picture chooser is open. Then the file is remembered here. */
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(WAITING, waiting);
    }

    /** Turns a size in dp into pixels. */
    int dp(float size) {
        return dp(this, size);
    }

    /** The same for places without a screen. */
    static int dp(Context context, float size) {
        return Math.round(size * context.getResources().getDisplayMetrics().density);
    }

    /** Makes one text. */
    TextView text(CharSequence words, float size, int colour, boolean strong) {
        TextView view = new TextView(this);
        view.setText(words);
        view.setTextSize(size);
        view.setTextColor(colour);
        if (strong) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    /** Lets a text take so many lines at most, and ends it with three dots when it is longer. */
    static TextView lines(TextView view, int most) {
        view.setMaxLines(most);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    /** One of the app's own icons in any colour. Null when the app does not have it. */
    static Drawable icon(Context context, String name, int colour) {
        int number = context.getResources().getIdentifier(name, "drawable", context.getPackageName());
        if (number == 0) return null;
        Drawable icon = context.getDrawable(number).mutate();
        icon.setTint(colour);
        return icon;
    }

    /** A round button with an icon, as big as a finger needs. "says" is read aloud for people who cannot see it. */
    ImageView button(String icon, int colour, String says, Runnable action) {
        ImageView view = new ImageView(this);
        view.setImageDrawable(icon(this, icon, colour));
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setContentDescription(says);
        view.setBackground(press(null, 100));
        view.setOnClickListener(tapped -> action.run());
        return view;
    }

    /** A background that lights up under the finger. "filled" is what is seen all the time, or null. */
    Drawable press(Drawable filled, float corner) {
        return new RippleDrawable(ColorStateList.valueOf(ink & 0xFFFFFF | 0x24000000), filled, round(Color.WHITE, corner));
    }

    /** A filled shape with round corners. */
    GradientDrawable round(int colour, float corner) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(colour);
        shape.setCornerRadius(dp(corner));
        return shape;
    }

    /** Cuts the corners of a view round. */
    static void cutCorners(View view, float corner) {
        int radius = dp(view.getContext(), corner);
        view.setOutlineProvider(new ViewOutlineProvider() {
            /** Gives Android the shape to cut out. */
            @Override public void getOutline(View shown, Outline shape) {
                shape.setRoundRect(0, 0, shown.getWidth(), shown.getHeight(), radius);
            }
        });
        view.setClipToOutline(true);
    }
}
