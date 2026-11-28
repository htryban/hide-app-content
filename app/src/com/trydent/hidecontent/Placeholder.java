package com.trydent.hidecontent;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;

/** Draws the "App content hidden" card in place of a task's screenshot or live tile. */
final class Placeholder {
    private static final float ICON_DP = 40, GAP_DP = 8, PAD_DP = 12, TEXT_SP = 14;

    private final Drawable icon;
    private final String text;
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    // Last text layout, reused while the width and color stay the same (they do for most frames).
    private StaticLayout layout;
    private int layoutWidth = -1, layoutColor;

    Placeholder(Drawable icon, String text) {
        this.icon = icon;
        this.text = text;
    }

    static boolean isDark(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * @param dim the thumbnail's own dimming paint (alpha follows the Overview dim, e.g. while a
     *            task menu is open), or null
     */
    void draw(Context c, Canvas canvas, float l, float t, float r, float b, float radius, Paint dim) {
        boolean dark = isDark(c);
        int bgColor = c.getColor(dark ? android.R.color.system_neutral2_900 : android.R.color.system_neutral1_10);
        int fg = c.getColor(dark ? android.R.color.system_neutral2_400 : android.R.color.system_neutral2_500);
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        float w = r - l, h = b - t;
        if (w <= 0 || h <= 0) return;

        bg.setColor(bgColor);
        canvas.drawRoundRect(l, t, r, b, radius, radius, bg);

        float density = dm.density;
        int iconSize = Math.round(Math.min(ICON_DP * density, Math.min(w, h) * 0.3f));
        float gap = GAP_DP * density;
        int textWidth = (int) (w - 2 * PAD_DP * density);
        StaticLayout tl = textWidth > 0 ? textLayout(textWidth, fg, dm) : null;
        boolean withText = tl != null && iconSize + gap + tl.getHeight() <= h - 2 * PAD_DP * density;
        float total = iconSize + (withText ? gap + tl.getHeight() : 0);
        float top = t + (h - total) / 2f;

        canvas.save();
        if (iconSize > 0) {
            int il = Math.round(l + (w - iconSize) / 2f), it = Math.round(top);
            icon.setBounds(il, it, il + iconSize, it + iconSize);
            icon.setTint(fg);
            icon.draw(canvas);
        }
        if (withText) {
            canvas.translate(l + (w - textWidth) / 2f, top + iconSize + gap);
            tl.draw(canvas);
        }
        canvas.restore();

        if (dim != null && dim.getAlpha() > 0) canvas.drawRoundRect(l, t, r, b, radius, radius, dim);
    }

    private StaticLayout textLayout(int width, int color, DisplayMetrics dm) {
        if (layout == null || width != layoutWidth || color != layoutColor) {
            textPaint.setColor(color);
            textPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SP, dm));
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), textPaint, width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(2)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build();
            layoutWidth = width;
            layoutColor = color;
        }
        return layout;
    }
}
