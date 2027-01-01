package io.github.junichiro999222.kaeru;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.function.IntConsumer;

/** はじめの設定と、送り先・大きさの設定。アプリを開くと、終了していたいかちゃんも戻る。 */
public class MainActivity extends Activity {
    private TextView state;
    private LinearLayout setup, sizes;
    private RadioGroup to;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = column();
        page.setPadding(dp(20), dp(20), dp(20), dp(32));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ika = new ImageView(this);
        ika.setImageResource(R.drawable.ika);
        top.addView(ika, new LinearLayout.LayoutParams(dp(96), dp(96)));
        LinearLayout name = column();
        name.setPadding(dp(14), 0, 0, 0);
        TextView title = Ui.text(this, "いかちゃん", 32, Ui.TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        name.addView(title);
        state = Ui.text(this, "", 15, Ui.AQUA);
        name.addView(state);
        top.addView(name);
        page.addView(top);

        setup = card(page, "はじめに");
        setup.addView(Ui.text(this, "ユーザー補助で「いかちゃん」をオンにしてください。\n止められたときは、アプリ情報の右上の ︙ から「制限付き設定を許可」を選んで、もう一度オンにします。", 15, Ui.SOFT));
        add(setup, Ui.pill(this, "ユーザー補助を開く", true, v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        add(setup, Ui.pill(this, "アプリ情報を開く", false, v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));

        LinearLayout send = card(page, "質問の送り先");
        to = new RadioGroup(this);
        for (int i = 0; i < Dest.NAMES.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setId(100 + i); r.setText(Dest.NAMES[i]); r.setTextSize(16); r.setTextColor(Ui.TEXT); r.setMinHeight(dp(48));
            r.setPadding(dp(8), 0, 0, 0);
            r.setButtonTintList(ColorStateList.valueOf(Ui.AQUA));
            to.addView(r, new RadioGroup.LayoutParams(-1, -2));
        }
        to.check(100 + Dest.get(this));
        to.setOnCheckedChangeListener((x, id) -> Dest.set(this, id - 100));
        send.addView(to);
        send.addView(Ui.text(this, "Googleアカウントでログインして使うときは「ブラウザ」へ。", 13, Ui.SOFT));

        sizes = card(page, "ウィンドウの大きさ");

        LinearLayout how = card(page, "使い方");
        how.addView(Ui.text(this, "・動画の上でいかちゃんをタップ\n・単語をタップ、または指でなぞって選ぶ\n・「意味」を押すとChatGPTが答える\n・単語がバーに隠れたら、バーを上下に動かす\n・歯車か、いかちゃんの長押しで、この設定が開く\n・ドラッグして下の ✕ に落とすと終了。アプリを開くと戻る", 15, Ui.TEXT));
        TextView note = Ui.text(this, getString(R.string.about) + "「意味」を押すと、選んだ文字と画面の英語をChatGPTに送ります。アプリに送るときは、画面の画像も付きます。", 13, Ui.SOFT);
        note.setPadding(0, dp(12), 0, 0);
        how.addView(note);

        ScrollView s = new ScrollView(this);
        s.setFitsSystemWindows(true);
        s.setBackgroundColor(Ui.GROUND);
        s.addView(page);
        setContentView(s);
        Dest.setOff(this, false);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); Dest.setOff(this, false); }

    @Override protected void onResume() {
        super.onResume();
        state.setText(FrogService.running ? "およいでいます" : "まだオフです");
        setup.setVisibility(FrogService.running ? View.GONE : View.VISIBLE);
        showSizes();
        to.postDelayed(() -> {
            int[] p = new int[2];
            for (int i = 0; i < to.getChildCount(); i++) {
                View r = to.getChildAt(i); r.getLocationOnScreen(p);
                Log.i(FrogService.TAG, "to" + i + " " + (p[0] + dp(60)) + " " + (p[1] + r.getHeight() / 2));
            }
        }, 500);
    }

    private void showSizes() {
        while (sizes.getChildCount() > 1) sizes.removeViewAt(1);   // 見出しは残す
        for (boolean wide : new boolean[]{false, true}) {
            String way = wide ? "横画面" : "縦画面";
            sizes.addView(slider(way + "の幅", Dest.MIN_W, Dest.width(this, wide), v -> Dest.size(this, wide, v, Dest.height(this, wide))));
            sizes.addView(slider(way + "の高さ", Dest.MIN_H, Dest.height(this, wide), v -> Dest.size(this, wide, Dest.width(this, wide), v)));
        }
        add(sizes, Ui.pill(this, "元の大きさに戻す", false, v -> {
            Dest.prefs(this).edit().remove("w_tall").remove("h_tall").remove("w_wide").remove("h_wide").apply();
            showSizes();
        }));
    }

    private View slider(String name, int min, int value, IntConsumer save) {
        LinearLayout l = column();
        TextView t = Ui.text(this, name + "  " + value + "%", 15, Ui.TEXT);
        t.setPadding(0, dp(8), 0, 0);
        SeekBar s = new SeekBar(this);
        s.setMin(min); s.setMax(100); s.setProgress(value);
        s.setContentDescription(name);
        s.setPadding(s.getPaddingLeft(), dp(12), s.getPaddingRight(), dp(12));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { t.setText(name + "  " + v + "%"); if (user) save.accept(v); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        l.addView(t); l.addView(s);
        return l;
    }

    private int dp(float v) { return Ui.dp(this, v); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout card(LinearLayout page, String head) {
        LinearLayout c = column();
        c.setBackground(Ui.round(this, Ui.CARD, 22, Ui.LINE));
        c.setPadding(dp(18), dp(16), dp(18), dp(18));
        TextView h = Ui.text(this, head, 18, Ui.TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD); h.setPadding(0, 0, 0, dp(8));
        c.addView(h);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(16);
        page.addView(c, p);
        return c;
    }
    private void add(LinearLayout l, View v) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(48)); p.topMargin = dp(12); l.addView(v, p); }
}
