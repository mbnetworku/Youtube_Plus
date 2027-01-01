package app.morphe.extension.shared.ui;
import android.content.Context; import android.widget.Button; import android.widget.EditText; import android.widget.LinearLayout; import android.widget.Switch; import android.widget.TextView;
/** Only for the compiler: makes lines and buttons for the app's windows in their look. Not put into the app. */
public class CustomDialog {
    public static Switch createSwitch(Context c, CharSequence text, boolean on) { return null; }
    public static EditText createEditText(Context c) { return null; }
    public static TextView createSectionTitle(Context c, CharSequence text) { return null; }
    public static TextView createSecondaryText(Context c, CharSequence text, float size) { return null; }
    public static Button createAccentButton(Context c, CharSequence text, Runnable action) { return null; }
    public static Button createButton(Context c, CharSequence text, Runnable action) { return null; }
    public static LinearLayout createButtonRow(Context c, Button... buttons) { return null; }
}
