package io.github.junichiro999222.kaeru;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.function.IntConsumer;

/** はじめの設定画面。 */
public class MainActivity extends Activity {
    private TextView state;
    private LinearLayout sizes;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        int p = Math.round(20 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p, p, p);
        box.addView(text("カエル先生", 30));
        state = text("", 18);
        box.addView(state);
        box.addView(text("1. 下のボタンから「カエル先生」をオンにします。\n\n「制限付き設定」と出てオンにできないときは、アプリ情報の右上の ︙ から「制限付き設定を許可」を選んで、もう一度試してください。", 16));
        box.addView(button("ユーザー補助の設定を開く", v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        box.addView(button("アプリ情報を開く", v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));
        box.addView(text("2. 質問の送り先", 16));
        RadioGroup g = new RadioGroup(this);
        for (int i = 0; i < Dest.NAMES.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setId(100 + i); r.setText(Dest.NAMES[i]); r.setTextSize(17); r.setMinHeight(p * 2);
            g.addView(r);
        }
        g.check(100 + Dest.get(this));
        g.setOnCheckedChangeListener((x, id) -> Dest.set(this, id - 100));
        box.addView(g);
        box.addView(text("「フロート」が基本です。Googleアカウントでログインして使いたいときは「ブラウザ」を選んでください。", 14));
        sizes = new LinearLayout(this);
        sizes.setOrientation(LinearLayout.VERTICAL);
        box.addView(text("3. ウィンドウの大きさ", 16));
        box.addView(sizes);
        box.addView(text("4. 動画を開いてカエルをタップ。知りたい単語をタップするか、指でなぞって選び、「意味」などを押します。\n\n"
                + getString(R.string.about) + "\n\n「意味」などを押すと、選んだ文字と画面の英語をChatGPTに送ります。アプリに送るときは、画面の画像も付きます。", 16));
        ScrollView s = new ScrollView(this);
        s.setFitsSystemWindows(true);
        s.setBackgroundColor(0xFFF4FBE6);
        s.addView(box);
        setContentView(s);
    }

    @Override protected void onResume() {
        super.onResume();
        state.setText(FrogService.running ? "カエルは動いています" : "カエルはまだオフです");
        showSizes();
    }

    private void showSizes() {
        sizes.removeAllViews();
        for (boolean wide : new boolean[]{false, true}) {
            String way = wide ? "横画面" : "縦画面";
            sizes.addView(slider(way + "の幅", Dest.MIN_W, Dest.width(this, wide), v -> Dest.size(this, wide, v, Dest.height(this, wide))));
            sizes.addView(slider(way + "の高さ", Dest.MIN_H, Dest.height(this, wide), v -> Dest.size(this, wide, Dest.width(this, wide), v)));
        }
        sizes.addView(button("大きさを元に戻す", v -> {
            Dest.prefs(this).edit().remove("w_tall").remove("h_tall").remove("w_wide").remove("h_wide").apply();
            showSizes();
        }));
    }

    private View slider(String name, int min, int value, IntConsumer save) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(name + "  " + value + "%", 15);
        SeekBar s = new SeekBar(this);
        s.setMin(min); s.setMax(100); s.setProgress(value);
        s.setContentDescription(name);
        s.setPadding(s.getPaddingLeft(), 24, s.getPaddingRight(), 24);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { t.setText(name + "  " + v + "%"); if (user) save.accept(v); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        l.addView(t); l.addView(s);
        return l;
    }

    private TextView text(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(0xFF17351D); t.setPadding(0, 16, 0, 16);
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(16); b.setOnClickListener(l);
        return b;
    }
}
