package io.github.junichiro999222.kaeru;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** 撮った画面の上で、単語をタップ・なぞって選ぶ。 */
class CaptureView extends View {
    static class Word {
        final String text; final Rect box; final int line; boolean on;
        Word(String text, Rect box, int line) { this.text = text; this.box = box; this.line = line; }
    }

    final List<Word> words = new ArrayList<>();
    private final Bitmap shot;
    private final Runnable changed;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp = getResources().getDisplayMetrics().density;
    private final int[] at = new int[2];
    private float x0, y0;
    private boolean dragging;

    CaptureView(Context c, Bitmap shot, Runnable changed) { super(c); this.shot = shot; this.changed = changed; }

    @Override protected void onDraw(Canvas c) {
        getLocationOnScreen(at);
        c.translate(-at[0], -at[1]);
        c.drawBitmap(shot, 0, 0, null);
        c.drawColor(0x33000000);
        for (Word w : words) {
            RectF r = new RectF(w.box);
            r.inset(-3 * dp, -2 * dp);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(w.on ? 0x88FFE83D : 0x22FFFFFF);
            c.drawRoundRect(r, 4 * dp, 4 * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(w.on ? 2 * dp : dp);
            paint.setColor(w.on ? 0xFFFFE83D : 0xAA5CC15A);
            c.drawRoundRect(r, 4 * dp, 4 * dp, paint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getRawX(), y = e.getRawY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = x; y0 = y; dragging = false; return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.hypot(x - x0, y - y0) > 12 * dp) { dragging = true; for (Word w : words) w.on = false; }
                if (dragging) {
                    Rect r = new Rect((int) Math.min(x0, x), (int) Math.min(y0, y), (int) Math.max(x0, x) + 1, (int) Math.max(y0, y) + 1);
                    for (Word w : words) w.on = Rect.intersects(r, w.box);
                    update();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!dragging) {
                    Word best = null; double near = 24 * dp;
                    for (Word w : words) {
                        double d = Math.hypot(Math.max(0, Math.max(w.box.left - x, x - w.box.right)), Math.max(0, Math.max(w.box.top - y, y - w.box.bottom)));
                        if (d < near) { near = d; best = w; }
                    }
                    if (best != null) { best.on = !best.on; update(); performClick(); }
                }
                return true;
            default: return true;
        }
    }

    @Override public boolean performClick() { return super.performClick(); }
    private void update() { invalidate(); changed.run(); }

    String text(boolean onlySelected) {
        StringBuilder s = new StringBuilder();
        int line = -1;
        for (Word w : words) {
            if (onlySelected && !w.on) continue;
            if (s.length() > 0) s.append(w.line == line || onlySelected ? ' ' : '\n');
            s.append(w.text);
            line = w.line;
        }
        return s.toString();
    }
}
