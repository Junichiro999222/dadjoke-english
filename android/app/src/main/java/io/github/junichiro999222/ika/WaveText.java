package io.github.junichiro999222.ika;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;

/** 1行のひとこと。考え中は、左から右へ1文字ずつ小さくはねる。入りきらない長さなら横に流す。 */
class WaveText extends View {
    private static final float PER_SECOND = 14, HOP = .32f, REST = .5f;   // 進む速さ（文字/秒）、1文字がはねる時間、ひと休み（秒）
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<String> chars = new ArrayList<>();
    private final float dp = getResources().getDisplayMetrics().density;
    private float total;
    private boolean wave;
    private long start;

    WaveText(Context c, float sp, int color) {
        super(c);
        paint.setTextSize(sp * getResources().getDisplayMetrics().density * getResources().getConfiguration().fontScale);
        paint.setColor(color);
    }

    void say(String t, boolean wave) {
        chars.clear(); total = 0;
        BreakIterator b = BreakIterator.getCharacterInstance();
        b.setText(t);
        for (int i = b.first(), j = b.next(); j != BreakIterator.DONE; i = j, j = b.next()) { chars.add(t.substring(i, j)); total += paint.measureText(t, i, j); }
        // 端末の設定でアニメーションを切っている人には、動かさない
        this.wave = wave && ValueAnimator.areAnimatorsEnabled();
        start = SystemClock.uptimeMillis();
        setContentDescription(t);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float t = (SystemClock.uptimeMillis() - start) / 1000f, over = Math.max(0, total - getWidth());
        float x = -over * Math.max(0, Math.min(1, (t - .9f) / 2.8f));
        float base = getHeight() / 2f - (paint.ascent() + paint.descent()) / 2;
        float turn = t % (chars.size() / PER_SECOND + HOP + REST);
        for (int i = 0; i < chars.size(); i++) {
            float p = (turn - i / PER_SECOND) / HOP;
            float up = wave && p > 0 && p < 1 ? (float) Math.sin(Math.PI * p) * 5 * dp : 0;
            c.drawText(chars.get(i), x, base - up, paint);
            x += paint.measureText(chars.get(i));
        }
        if (wave || (over > 0 && t < 4)) postInvalidateOnAnimation();
    }
}
