package io.github.junichiro999222.kaeru;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

/** 見た目の共通部品。浅い海の青に、ひとでの黄色を1色だけ効かせる。 */
final class Ui {
    static final int GROUND = 0xFF075A7D, CARD = 0xFF0A6A8E, LINE = 0xFF35A3C6, AQUA = 0xFF7DF0F5, SUN = 0xFFFFE14D, INK = 0xFF14285A, TEXT = 0xFFFFFFFF, SOFT = 0xFFCFF2FB;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    /** 画面の端にあっても、ドラッグが「戻る」ジェスチャーにならないようにする。 */
    static void noBackGesture(View v) {
        v.addOnLayoutChangeListener((x, l, t, r, b, ol, ot, or, ob) -> x.setSystemGestureExclusionRects(java.util.Collections.singletonList(new android.graphics.Rect(0, 0, r - l, b - t))));
    }

    static GradientDrawable round(Context c, int fill, float radius, int line) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill); d.setCornerRadius(dp(c, radius));
        if (line != 0) d.setStroke(dp(c, 1), line);
        return d;
    }
    static TextView text(Context c, String s, float size, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setLineSpacing(0, 1.15f);
        return t;
    }
    static ImageView icon(Context c, int image, String name, View.OnClickListener l) {
        ImageView v = new ImageView(c);
        v.setImageResource(image); v.setScaleType(ImageView.ScaleType.CENTER); v.setContentDescription(name);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), null, round(c, 0xFFFFFFFF, 20, 0)));
        v.setOnClickListener(l);
        return v;
    }
    /** main なら塗り、そうでなければ枠だけの丸いボタン。 */
    static TextView pill(Context c, String s, boolean main, View.OnClickListener l) {
        TextView t = text(c, s, 16, main ? INK : TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER); t.setMaxLines(1);
        t.setMinHeight(dp(c, 48)); t.setPadding(dp(c, 20), 0, dp(c, 20), 0);
        Drawable d = round(c, main ? SUN : CARD, 24, main ? 0 : LINE);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), d, null));
        t.setOnClickListener(l);
        return t;
    }
}
