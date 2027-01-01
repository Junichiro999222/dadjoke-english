package io.github.junichiro999222.kaeru;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

/** 見た目の共通部品。深い緑の地に、ミント色を1色だけ効かせる。 */
final class Ui {
    static final int GROUND = 0xFF08241B, CARD = 0xFF10382B, LINE = 0xFF1E5A45, MINT = 0xFF3DDC97, TEXT = 0xFFEAFBF3, SOFT = 0xFFA3CFBD;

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
    /** main なら塗り、そうでなければ枠だけの丸いボタン。 */
    static TextView pill(Context c, String s, boolean main, View.OnClickListener l) {
        TextView t = text(c, s, 16, main ? GROUND : TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER); t.setMaxLines(1);
        t.setMinHeight(dp(c, 48)); t.setPadding(dp(c, 20), 0, dp(c, 20), 0);
        Drawable d = round(c, main ? MINT : CARD, 24, main ? 0 : LINE);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), d, null));
        t.setOnClickListener(l);
        return t;
    }
}
