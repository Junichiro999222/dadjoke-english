package io.github.junichiro999222.kaeru;

import android.content.Context;
import android.content.SharedPreferences;

/** 送り先と、フローティングウィンドウの大きさの設定。 */
final class Dest {
    static final int FLOAT = 0, WEB = 1, APP = 2, SHARE = 3;
    static final String[] NAMES = {"ChatGPT（フロート）", "ChatGPT（ブラウザ）", "ChatGPTアプリ", "ほかのアプリ"};
    static final int MIN_W = 35, MIN_H = 30;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("kaeru", Context.MODE_PRIVATE); }
    static int get(Context c) { return Math.floorMod(prefs(c).getInt("to", FLOAT), NAMES.length); }
    static void set(Context c, int d) { prefs(c).edit().putInt("to", d).apply(); }

    /** ✕に落として終了した状態。アプリを開くまで出てこない。 */
    static boolean off(Context c) { return prefs(c).getBoolean("off", false); }
    static void setOff(Context c, boolean v) { prefs(c).edit().putBoolean("off", v).apply(); }

    /** 画面に対する割合（%）。縦画面と横画面で別々に覚える。 */
    static int width(Context c, boolean wide) { return prefs(c).getInt(wide ? "w_wide" : "w_tall", wide ? 45 : 94); }
    static int height(Context c, boolean wide) { return prefs(c).getInt(wide ? "h_wide" : "h_tall", wide ? 92 : 52); }
    static void size(Context c, boolean wide, int w, int h) {
        prefs(c).edit().putInt(wide ? "w_wide" : "w_tall", clamp(w, MIN_W)).putInt(wide ? "h_wide" : "h_tall", clamp(h, MIN_H)).apply();
    }
    private static int clamp(int v, int min) { return Math.max(min, Math.min(100, v)); }
}
