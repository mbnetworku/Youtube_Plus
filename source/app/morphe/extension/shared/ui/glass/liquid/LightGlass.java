package app.morphe.extension.shared.ui.glass.liquid;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/**
 * A piece of glass with the moving page behind it, made so that it costs the phone very little.
 *
 * The part of the page behind the glass is drawn a second time, but small. Clear glass needs one step more: a
 * short formula that softens the picture a little, bends it at the edge like a lens and darkens it. Frosted glass
 * is the same small picture, strongly blurred. Colour, edge and shape are drawn in full size, so they stay sharp.
 */
final class LightGlass {
    /** The size in which the page is drawn for clear and for frosted glass. */
    private static final float CLEAR_SIZE = 0.5f, FROSTED_SIZE = 1f / 6f;
    /** How much more than the glass is drawn, so that the softening has something to work with at the edge. */
    private static final float CLEAR_ROOM_DP = 4f, FROSTED_ROOM_DP = 12f;
    /** Clear glass: how soft the picture is, how wide the bent edge is, and how far it bends. */
    private static final float SOFT_DP = 1.7f, BAND_DP = 15f, BEND_DP = 15f;
    /** Frosted glass: how strongly the picture is blurred. */
    private static final float BLUR_DP = 16f;
    /** The bright line along the edge of clear glass. */
    private static final float LINE_DP = 1.3f, WHITE_LINE_DP = 1.0f;

    /** The formula for clear glass. It runs on the graphics chip, once for every point of the small picture. */
    private static final String LENS = "uniform shader page;"
            // Where the glass begins, half its size, and its round corners.
            + "uniform float2 corner; uniform float2 halfSize; uniform float radius;"
            + "uniform float band; uniform float bend; uniform float soft; uniform float line;"
            // 1 with light icons, 0 with dark ones.
            + "uniform float dark;"
            // The colour of the glass and how much of it there is: usually, and where the page is as bright as the icons.
            + "uniform float3 colour; uniform float2 strength;"
            + "half4 main(float2 at) {"
            + "  float2 p = at - corner - halfSize;"
            + "  float2 q = abs(p) - halfSize + float2(radius);"
            + "  float2 o = max(q, float2(0.0));"
            + "  float far = length(o);"
            + "  float inside = radius - far - min(max(q.x, q.y), 0.0);"
            + "  float2 way = far > 0.001 ? o / far : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));"
            + "  way *= float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);"
            + "  float e = clamp(1.0 - inside / band, 0.0, 1.0);"
            + "  float2 from = at - way * (bend * (1.0 - sqrt(max(0.0, 1.0 - e * e))));"
            + softened()
            + "  half light = dot(c, half3(0.2126, 0.7152, 0.0722));"
            + "  half3 lively = mix(half3(light), c, half(mix(1.10, 1.25, dark)));"
            + "  float alike = dark > 0.5 ? float(light) : 1.0 - float(light);"
            + "  half3 glass = mix(lively, half3(colour), half(mix(strength.x, strength.y, smoothstep(0.30, 0.90, alike))));"
            // The edge catches the light of what lies right behind it.
            + "  float shine = clamp(1.0 - inside / line, 0.0, 1.0);"
            + "  half3 bright = page.eval(at).rgb * 1.05 + half3(0.10);"
            + "  glass = mix(glass, bright, half(shine * 0.70 * dark));"
            // White glass glows a little inside its edge.
            + "  glass = mix(glass, half3(1.0), half((1.0 - dark) * 0.34 * exp(-max(inside, 0.0) / (line * 3.0))));"
            + "  return half4(clamp(glass, half3(0.0), half3(1.0)), 1.0);"
            + "}";

    private static final Paint PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Writes the part of the formula that softens the picture: the middle value of 16 points around each point, set in a spiral, the near ones counting more. */
    private static String softened() {
        int points = 16;
        double all = 0;
        for (int i = 0; i < points; i++) all += Math.exp(-2 * (i + 0.5) / points);
        StringBuilder text = new StringBuilder("  half3 c = half3(0.0);");
        for (int i = 0; i < points; i++) {
            double far = 2 * Math.sqrt((i + 0.5) / points), turn = i * 2.39996;
            text.append("  c += page.eval(from + soft * float2(").append(number(far * Math.cos(turn))).append(", ").append(number(far * Math.sin(turn)))
                    .append(")).rgb * ").append(number(Math.exp(-2 * (i + 0.5) / points) / all)).append(";");
        }
        return text.toString();
    }

    /** A number with three places, the way the formula needs it. */
    private static String number(double value) {
        return Float.toString(Math.round(value * 1000) / 1000f);
    }

    /** The small picture of the page behind the glass. */
    private final RenderNode picture = new RenderNode("BarGlass");
    private final Path shape = new Path();
    private final RectF place = new RectF();
    /** What the picture was last made for. It is only made again when one of these changes. */
    private float size, room;
    private long madeFor;

    /** Draws the glass: the page behind it in the glass's shape, its colour and its edge. */
    void draw(Canvas canvas, LiquidGlassCapsule bar, LiquidGlassEngine.Params look, float density, boolean frosted, float wish) {
        RectF area = bar.capsule;
        if (area.isEmpty()) return;
        float radius = bar.cornerRadius;
        prepare(bar, look, density, frosted, wish);
        if (!look.isDark) drawShadow(canvas, area, radius, density);
        int before = canvas.save();
        shape.rewind();
        shape.addRoundRect(area, radius, radius, Path.Direction.CW);
        canvas.clipPath(shape);
        canvas.translate(area.left - room, area.top - room);
        canvas.scale(1f / size, 1f / size);
        canvas.drawRenderNode(picture);
        canvas.restoreToCount(before);
        if (frosted) {
            PAINT.setColor(LiquidGlassEngine.withAlpha(look.tintColor, limit(0.80f * wish)));
            canvas.drawRoundRect(area, radius, radius, PAINT);
        }
        if (!look.isDark && !frosted) drawWhiteLine(canvas, area, radius, density);
        else if (bar.rimScale > 0f) LiquidGlassEngine.drawRim(canvas, area, radius, look.isDark, density, (frosted ? 0.9f : 0.7f) * bar.rimScale);
    }

    /** Makes the small picture and its effect when the size, the theme or the look has changed. Otherwise the old one shows the page as it is now, by itself. */
    private void prepare(LiquidGlassCapsule bar, LiquidGlassEngine.Params look, float density, boolean frosted, float wish) {
        RectF area = bar.capsule;
        long now = Float.floatToIntBits(wish) * 31L + look.tintColor;
        now = now * 31 + Float.floatToIntBits(bar.cornerRadius);
        now = now * 31 + (look.isDark ? 1 : 0);
        now = now * 31 + (frosted ? 1 : 0);
        if (now == madeFor && area.equals(place) && picture.hasDisplayList()) return;
        madeFor = now;
        place.set(area);
        size = frosted ? FROSTED_SIZE : CLEAR_SIZE;
        room = (frosted ? FROSTED_ROOM_DP : CLEAR_ROOM_DP) * density;
        int width = (int) Math.ceil((area.width() + 2 * room) * size), height = (int) Math.ceil((area.height() + 2 * room) * size);
        picture.setPosition(0, 0, width, height);
        RecordingCanvas small = picture.beginRecording();
        try {
            small.scale(size, size);
            small.translate(room - area.left, room - area.top);
            bar.backdrop.draw(small);
        } finally {
            picture.endRecording();
        }
        picture.setRenderEffect(frosted
                ? RenderEffect.createBlurEffect(BLUR_DP * density * size, BLUR_DP * density * size, Shader.TileMode.CLAMP)
                : lens(area, bar.cornerRadius, look, density, wish));
    }

    /** Fills in the formula for clear glass. */
    private RenderEffect lens(RectF area, float radius, LiquidGlassEngine.Params look, float density, float wish) {
        RuntimeShader lens = new RuntimeShader(LENS);
        float unit = density * size;
        lens.setFloatUniform("corner", room * size, room * size);
        lens.setFloatUniform("halfSize", area.width() * size / 2f, area.height() * size / 2f);
        lens.setFloatUniform("radius", radius * size);
        lens.setFloatUniform("band", BAND_DP * unit);
        lens.setFloatUniform("bend", BEND_DP * unit);
        lens.setFloatUniform("soft", SOFT_DP * unit);
        lens.setFloatUniform("line", LINE_DP * unit);
        lens.setFloatUniform("dark", look.isDark ? 1f : 0f);
        int colour = look.tintColor;
        lens.setFloatUniform("colour", (colour >> 16 & 255) / 255f, (colour >> 8 & 255) / 255f, (colour & 255) / 255f);
        lens.setFloatUniform("strength", limit((look.isDark ? 0.46f : 0.63f) * wish), limit((look.isDark ? 0.62f : 0.66f) * wish));
        return RenderEffect.createRuntimeShaderEffect(lens, "page");
    }

    /** White glass on a white page needs a soft shadow around it to be seen. */
    private void drawShadow(Canvas canvas, RectF area, float radius, float density) {
        int before = canvas.save();
        shape.rewind();
        shape.addRoundRect(area, radius, radius, Path.Direction.CW);
        canvas.clipOutPath(shape);
        PAINT.setColor(0xFFFFFFFF);
        PAINT.setShadowLayer(9f * density, 0f, 2.5f * density, 0x24000000);
        canvas.drawRoundRect(area, radius, radius, PAINT);
        PAINT.clearShadowLayer();
        canvas.restoreToCount(before);
    }

    /** Clear glass in the white theme has a thin, pure white line all around. */
    private static void drawWhiteLine(Canvas canvas, RectF area, float radius, float density) {
        float half = WHITE_LINE_DP * density / 2f;
        PAINT.setColor(0xFFFFFFFF);
        PAINT.setStyle(Paint.Style.STROKE);
        PAINT.setStrokeWidth(2f * half);
        canvas.drawRoundRect(area.left + half, area.top + half, area.right - half, area.bottom - half, radius - half, radius - half, PAINT);
        PAINT.setStyle(Paint.Style.FILL);
    }

    /** Keeps the strength of the colour between almost clear and almost solid. */
    private static float limit(float strength) {
        return Math.max(0.05f, Math.min(0.96f, strength));
    }
}
