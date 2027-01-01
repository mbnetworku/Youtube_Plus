package app.local.design;

import android.content.Context;
import android.content.Intent;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;

import java.util.LinkedHashSet;
import java.util.Set;

import app.morphe.extension.shared.ui.CustomDialog;
import app.morphe.extension.shared.ui.SheetBottomDialog;

/** The glass sheet of "+" in the row at the top of Home, to choose the tabs. */
final class TopSheets {

    private TopSheets() {
    }

    /** Shows a switch for every page that can be a tab, one for the download sign, and a line to write an own topic. The row changes when the sheet closes. */
    static void choose(Context context) {
        Set<String> names = new LinkedHashSet<>(TopTabs.chosen(context));
        Set<String> before = new LinkedHashSet<>(names);
        LinearLayout sheet = SheetBottomDialog.createMainLayout(context, "Tabs at the top");
        LinearLayout list = column(context);
        for (TopTabs.Page page : TopTabs.PAGES) addSwitch(list, page.name, page.name, names);
        for (String name : before) if (name.startsWith("#")) addSwitch(list, name.substring(1), name, names);
        Switch sign = CustomDialog.createSwitch(context, "Download sign beside the search", DownloadIcon.isWanted(context));
        sign.setGravity(Gravity.CENTER_VERTICAL);
        sign.setOnCheckedChangeListener((view, on) -> DownloadIcon.want(context, on));
        list.addView(sign, new LinearLayout.LayoutParams(-1, -2));
        SheetBottomDialog.addScrollableContent(sheet, list);
        EditText topic = CustomDialog.createEditText(context);
        topic.setHint("Your own topic, for example cricket");
        topic.setSingleLine();
        topic.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        topic.setImeOptions(EditorInfo.IME_ACTION_DONE);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, -2);
        place.topMargin = Math.round(12 * context.getResources().getDisplayMetrics().density);
        sheet.addView(topic, place);
        SheetBottomDialog.SlideDialog window = SheetBottomDialog.createSlideDialog(context, sheet);
        topic.setOnEditorActionListener((view, action, event) -> {
            // "Done" on the keyboard makes a tab of the word and closes the sheet.
            window.dismiss();
            return true;
        });
        window.setOnDismissListener(closed -> {
            String word = topic.getText().toString().replace("#", "").replace("\n", " ").trim();
            if (!word.isEmpty()) names.add("#" + word);
            if (names.equals(before)) return;
            TopTabs.choose(context, names);
            reload(context);
        });
        window.show();
    }

    /** Adds one switch. It only notes the wish, nothing changes before the sheet closes. */
    private static void addSwitch(LinearLayout list, String title, String name, Set<String> names) {
        Switch line = CustomDialog.createSwitch(list.getContext(), title, names.contains(name));
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setOnCheckedChangeListener((view, on) -> {
            if (on) names.add(name);
            else names.remove(name);
        });
        list.addView(line, new LinearLayout.LayoutParams(-1, -2));
    }

    /** An empty list, from top to bottom. */
    private static LinearLayout column(Context context) {
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        return list;
    }

    /** Opens the app's first page again, which makes the row with the new tabs. */
    private static void reload(Context context) {
        try {
            Intent start = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
            context.startActivity(start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        } catch (Exception e) {
            Log.e(Setup.TAG, "could not show the new tabs", e);
        }
    }
}
