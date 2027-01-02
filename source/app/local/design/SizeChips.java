package app.local.design;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.patches.SaveOffer;
import app.morphe.extension.shared.theme.ThemeUtils;

/** The sizes of a video or an MP3 as small fields, three beside each other. That takes half the room of a list. */
final class SizeChips extends LinearLayout {
    private static final int IN_A_ROW = 3, HEIGHT_DP = 48, GAP_DP = 6, ROUND_DP = 14;
    private final List<LinearLayout> fields = new ArrayList<>();
    private final List<SaveOffer.Choice> choices;
    private SaveOffer.Choice chosen;

    /** Makes one field for each size. "first" is the one that is chosen at the beginning. */
    SizeChips(Context context, List<SaveOffer.Choice> choices, SaveOffer.Choice first) {
        super(context);
        this.choices = choices;
        setOrientation(VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < choices.size(); i++) {
            if (i % IN_A_ROW == 0) {
                row = new LinearLayout(context);
                addView(row, new LayoutParams(-1, -2));
            }
            row.addView(field(choices.get(i)), place());
        }
        // Empty places at the end, so that all fields have the same width.
        for (int i = choices.size(); i % IN_A_ROW != 0; i++) row.addView(new View(context), place());
        choose(first);
    }

    /** The size that is chosen now. */
    SaveOffer.Choice chosen() {
        return chosen;
    }

    /** Where a field stands in its row. */
    private LayoutParams place() {
        LayoutParams place = new LayoutParams(0, Screen.dp(getContext(), HEIGHT_DP), 1);
        int gap = Screen.dp(getContext(), GAP_DP) / 2;
        place.setMargins(gap, gap, gap, gap);
        return place;
    }

    /** One field: the size above, and how big the file gets below. */
    private View field(SaveOffer.Choice choice) {
        LinearLayout field = new LinearLayout(getContext());
        field.setOrientation(VERTICAL);
        field.setGravity(Gravity.CENTER);
        field.addView(words(choice.name, 14, "sans-serif-medium"));
        field.addView(words(choice.detail, 11, "sans-serif"));
        field.setContentDescription(choice.name + ", " + choice.detail);
        field.setOnClickListener(view -> choose(choice));
        fields.add(field);
        return field;
    }

    /** One line of words in a field. */
    private TextView words(CharSequence text, float size, String letters) {
        TextView line = new TextView(getContext());
        line.setText(text);
        line.setTextSize(size);
        line.setTypeface(Typeface.create(letters, Typeface.NORMAL));
        line.setGravity(Gravity.CENTER);
        line.setSingleLine();
        return line;
    }

    /** Marks a field as the chosen one: filled, with letters in the opposite colour. */
    void choose(SaveOffer.Choice choice) {
        chosen = choice;
        int ink = ThemeUtils.getDialogTextColor();
        for (int i = 0; i < fields.size(); i++) {
            boolean on = choices.get(i) == choice;
            LinearLayout field = fields.get(i);
            GradientDrawable ground = new GradientDrawable();
            ground.setCornerRadius(Screen.dp(getContext(), ROUND_DP));
            ground.setColor(on ? ThemeUtils.getOkButtonBackgroundColor() : ink & 0xFFFFFF | 0x18000000);
            field.setBackground(ground);
            field.setSelected(on);
            int letters = on ? ThemeUtils.getOkButtonTextColor() : ink;
            ((TextView) field.getChildAt(0)).setTextColor(letters);
            ((TextView) field.getChildAt(1)).setTextColor(letters & 0xFFFFFF | 0xB0000000);
        }
    }
}
