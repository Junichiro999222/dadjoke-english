package io.github.junichiro999222.ika;

import android.content.Context;
import android.content.SharedPreferences;

/** 終了中かどうかと、ChatGPTの窓の大きさの設定。 */
final class Dest {
    static final int MIN_W = 42, MIN_H = 30;

    // "kaeru" は最初の名前。変えると保存した設定が消えるので、そのまま使う
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("kaeru", Context.MODE_PRIVATE); }

    /** ✕に落として終了した状態。アプリを開くまで出てこない。 */
    static boolean off(Context c) { return prefs(c).getBoolean("off", false); }
    static void setOff(Context c, boolean v) { prefs(c).edit().putBoolean("off", v).apply(); }

    /** 画面に対する割合（%）。縦画面と横画面で別々に覚える。 */
    static int width(Context c, boolean wide) { return clamp(prefs(c).getInt(wide ? "w_wide" : "w_tall", wide ? 45 : 94), MIN_W); }
    static int height(Context c, boolean wide) { return prefs(c).getInt(wide ? "h_wide" : "h_tall", wide ? 92 : 52); }
    static void size(Context c, boolean wide, int w, int h) {
        prefs(c).edit().putInt(wide ? "w_wide" : "w_tall", clamp(w, MIN_W)).putInt(wide ? "h_wide" : "h_tall", clamp(h, MIN_H)).apply();
    }
    private static int clamp(int v, int min) { return Math.max(min, Math.min(100, v)); }
}
