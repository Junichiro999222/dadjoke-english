package io.github.junichiro999222.kaeru;

import android.content.Context;
import android.content.SharedPreferences;

/** 質問の送り先。 */
final class Dest {
    static final int WEB = 0, APP = 1, SHARE = 2;
    static final String[] NAMES = {"ChatGPT（小窓）", "ChatGPTアプリ", "ほかのアプリ"};

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("kaeru", Context.MODE_PRIVATE); }
    static int get(Context c) { return Math.floorMod(prefs(c).getInt("dest", WEB), NAMES.length); }
    static void set(Context c, int d) { prefs(c).edit().putInt("dest", d).apply(); }
}
