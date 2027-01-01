package app.morphe.extension.shared.ui;
import android.content.Context; import android.graphics.drawable.Drawable; import android.view.View; import android.widget.LinearLayout; import android.widget.ScrollView; import android.widget.TextView;
/** Only for the compiler: the glass sheets of the app that come up from the bottom. Not put into the app. */
public class SheetBottomDialog {
    public static class SlideDialog extends android.app.Dialog { private SlideDialog(Context c) { super(c); } }
    public static LinearLayout createMainLayout(Context c) { return null; }
    public static LinearLayout createMainLayout(Context c, CharSequence title) { return null; }
    public static TextView createTitle(Context c, CharSequence title) { return null; }
    public static ScrollView addScrollableContent(LinearLayout sheet, View content) { return null; }
    public static View createActionRow(Context c, Drawable icon, CharSequence title, CharSequence detail, Runnable action) { return null; }
    public static SlideDialog createSlideDialog(Context c, View sheet) { return null; }
}
