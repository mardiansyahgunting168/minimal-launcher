package com.local.minimal;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws app icons for the launcher, either in their own colours or as a flat white
 * glyph inside a thin white ring.
 *
 * For the white glyph, in order of preference:
 * 1. the app's own monochrome (themed) icon layer, Android 13+;
 * 2. the silhouette of the adaptive icon's foreground layer, when it is a glyph;
 * 3. the pixels that stand out from the icon's background colour;
 * 4. a grayscale copy of the icon clipped to a circle.
 */
final class IconRenderer {
    /** Above this share of opaque pixels the foreground is a picture, not a glyph. */
    private static final float MAX_GLYPH_COVERAGE = 0.55f;

    private IconRenderer() {}

    static Bitmap render(Drawable icon, int size, float stroke) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        int glyph = Math.round(size * 0.62f);
        Bitmap g = glyph(icon, glyph);
        if (g != null) {
            float off = (size - glyph) / 2f;
            c.drawBitmap(g, off, off, null);
        } else {
            drawGrayscale(c, icon, size, stroke);
        }
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(stroke);
        ring.setColor(Color.WHITE);
        c.drawCircle(size / 2f, size / 2f, size / 2f - stroke, ring);
        return out;
    }

    /**
     * The app's own colours as a plain circle. Adaptive icons are redrawn from their
     * layers, so every icon gets the same round shape whatever mask the system uses.
     */
    static Bitmap renderColor(Drawable icon, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        if (icon instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) icon;
            Path clip = new Path();
            clip.addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW);
            c.clipPath(clip);
            int pad = size / 4;
            for (Drawable layer : new Drawable[] {a.getBackground(), a.getForeground()}) {
                if (layer == null) continue;
                Drawable d = layer.getConstantState() != null
                    ? layer.getConstantState().newDrawable().mutate() : layer.mutate();
                d.setBounds(-pad, -pad, size + pad, size + pad);
                d.draw(c);
            }
        } else {
            // Legacy (non-adaptive) icon: centre it on a dark disc so it matches the rest.
            Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
            disc.setColor(0xFF222222);
            c.drawCircle(size / 2f, size / 2f, size / 2f, disc);
            Drawable d = icon.getConstantState() != null
                ? icon.getConstantState().newDrawable().mutate() : icon.mutate();
            int inset = Math.round(size * 0.16f);
            d.setBounds(inset, inset, size - inset, size - inset);
            d.draw(c);
        }
        return out;
    }

    /** A white glyph of the icon, or null when none can be found. */
    private static Bitmap glyph(Drawable icon, int size) {
        if (icon instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) icon;
            if (Build.VERSION.SDK_INT >= 33 && a.getMonochrome() != null) {
                return whiteLayer(a.getMonochrome(), size);
            }
            if (a.getForeground() != null) {
                Bitmap b = whiteLayer(a.getForeground(), size);
                if (coverage(b) <= MAX_GLYPH_COVERAGE) return b;
            }
        }
        return colorGlyph(icon, size);
    }

    /**
     * For icons whose glyph is painted in the same layer as their background: keeps the
     * pixels that differ clearly from the background colour and paints them white.
     * Only the inner disc is read, so the icon's own outline is not mistaken for a glyph.
     */
    private static Bitmap colorGlyph(Drawable icon, int size) {
        Bitmap src = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Drawable d = icon.getConstantState() != null
            ? icon.getConstantState().newDrawable().mutate() : icon.mutate();
        d.setBounds(0, 0, size, size);
        d.draw(new Canvas(src));

        int[] px = new int[size * size];
        src.getPixels(px, 0, size, 0, 0, size, size);
        float c = size / 2f, r2 = (size * 0.42f) * (size * 0.42f);
        int inside = 0, clear = 0;
        Map<Integer, Integer> counts = new HashMap<>();
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if ((x - c) * (x - c) + (y - c) * (y - c) > r2) continue;
                inside++;
                int p = px[y * size + x];
                if ((p >>> 24) < 128) { clear++; continue; }
                counts.merge(p & 0xF0F0F0, 1, Integer::sum);
            }
        }
        if (inside == 0) return null;

        // Mostly transparent icon: its opaque shape is the glyph.
        boolean bySilhouette = clear > inside * 0.35f;
        int bg = 0, best = -1;
        for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
            if (e.getValue() > best) { best = e.getValue(); bg = e.getKey() | 0x080808; }
        }

        int[] out = new int[size * size];
        int on = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if ((x - c) * (x - c) + (y - c) * (y - c) > r2) continue;
                int p = px[y * size + x];
                int a = p >>> 24;
                boolean glyph = bySilhouette ? a >= 128 : a >= 128 && distance(p, bg) > 80;
                if (glyph) { out[y * size + x] = Color.WHITE; on++; }
            }
        }
        float share = on / (float) inside;
        if (share < 0.02f || share > MAX_GLYPH_COVERAGE) return null;
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        b.setPixels(out, 0, size, 0, 0, size, size);
        return b;
    }

    private static int distance(int p, int q) {
        int dr = ((p >> 16) & 0xFF) - ((q >> 16) & 0xFF);
        int dg = ((p >> 8) & 0xFF) - ((q >> 8) & 0xFF);
        int db = (p & 0xFF) - (q & 0xFF);
        return (int) Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /**
     * Draws an adaptive-icon layer (108dp canvas, 72dp safe zone) so that its safe
     * zone fills the bitmap, with every opaque pixel painted white.
     */
    private static Bitmap whiteLayer(Drawable layer, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Drawable d = layer.getConstantState() != null
            ? layer.getConstantState().newDrawable().mutate() : layer.mutate();
        int pad = size / 4;
        d.setBounds(-pad, -pad, size + pad, size + pad);
        d.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
        d.draw(c);
        return b;
    }

    private static float coverage(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        int opaque = 0;
        for (int p : px) if ((p >>> 24) > 128) opaque++;
        return opaque / (float) px.length;
    }

    private static void drawGrayscale(Canvas c, Drawable icon, int size, float stroke) {
        Drawable d = icon.getConstantState() != null
            ? icon.getConstantState().newDrawable().mutate() : icon.mutate();
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0f);
        d.setColorFilter(new ColorMatrixColorFilter(m));
        Path clip = new Path();
        clip.addCircle(size / 2f, size / 2f, size / 2f - stroke, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        d.setBounds(0, 0, size, size);
        d.draw(c);
        c.restore();
    }
}
