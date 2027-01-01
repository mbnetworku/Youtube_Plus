package app.local.design;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;
import android.util.Log;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.patches.components.ContextInterface;

/** The page of the open video like in the picture: its title in YouTube's narrow bold font. */
public final class PlayerLook {
    /** How bold the title is. The font goes from 300 to 800. */
    private static final int BOLD = 600;
    /** The cut of the font: a large "opsz" gives the narrow letters of the picture. */
    private static final String CUT = "'wght' " + BOLD + ", 'wdth' 100, 'opsz' 54";
    /** The size of the title, compared with the size that YouTube uses. */
    private static final float SIZE = 0.92f;

    private static volatile Typeface font;
    private static volatile boolean missing;

    private PlayerLook() {
    }

    /** Called with every text the app is about to show. Changes only the title under the player. */
    public static CharSequence onText(ContextInterface place, CharSequence text) {
        try {
            if (missing || text == null || text.length() == 0 || !isTitle(place)) return text;
            Typeface narrow = font();
            if (narrow == null) return text;
            SpannableString title = new SpannableString(text);
            title.setSpan(new InFont(narrow), 0, title.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
            return title;
        } catch (Throwable t) {
            // The title is then shown in the usual font.
            missing = true;
            Log.e(Setup.TAG, "could not set the font of the title", t);
            return text;
        }
    }

    /** True for the title of the open video, not for the line with the views below it. */
    private static boolean isTitle(ContextInterface place) {
        String name = place.patch_getIdentifier();
        if (name == null || !name.startsWith("video_metadata.e")) return false;
        StringBuilder path = place.patch_getPathBuilder();
        return path != null && path.indexOf("video_metadata_inner.e") >= 0 && path.indexOf("video_subtitle.e") < 0;
    }

    /** Loads the font, which is already in the app, once. Letters it does not have, like Arabic or Hindi, come from the phone's own fonts. */
    private static Typeface font() throws Exception {
        if (font != null) return font;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            missing = true;
            return null;
        }
        Context context = Utils.getContext();
        int id = context.getResources().getIdentifier("youtubemarquee_variable_font", "font", context.getPackageName());
        Font bold = new Font.Builder(context.getResources(), id).setFontVariationSettings(CUT).setWeight(BOLD).build();
        font = new Typeface.CustomFallbackBuilder(new FontFamily.Builder(bold).build()).setSystemFallback("sans-serif").build();
        return font;
    }

    /** Shows a piece of text in a given font and a little smaller, and leaves its colour as it is. */
    private static final class InFont extends MetricAffectingSpan {
        private final Typeface font;

        /** Keeps the font. */
        InFont(Typeface font) {
            this.font = font;
        }

        /** Used when the text is measured. */
        @Override
        public void updateMeasureState(TextPaint paint) {
            paint.setFakeBoldText(false);
            paint.setTypeface(font);
            paint.setTextSize(paint.getTextSize() * SIZE);
        }

        /** Used when the text is drawn. */
        @Override
        public void updateDrawState(TextPaint paint) {
            updateMeasureState(paint);
        }
    }
}
