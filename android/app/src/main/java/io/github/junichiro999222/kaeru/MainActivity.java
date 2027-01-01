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
import android.widget.TextView;

/** はじめの設定画面。 */
public class MainActivity extends Activity {
    private TextView state;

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
        box.addView(text("3. 動画を開いてカエルをタップ。知りたい単語をタップするか、指でなぞって選び、「意味」などを押します。\n\n"
                + getString(R.string.about) + "\n\n小窓には、選んだ文字と画面の英語を送ります。アプリに送るときは、画面の画像も付きます。", 16));
        ScrollView s = new ScrollView(this);
        s.setFitsSystemWindows(true);
        s.setBackgroundColor(0xFFF4FBE6);
        s.addView(box);
        setContentView(s);
    }

    @Override protected void onResume() {
        super.onResume();
        state.setText(FrogService.running ? "カエルは動いています" : "カエルはまだオフです");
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
