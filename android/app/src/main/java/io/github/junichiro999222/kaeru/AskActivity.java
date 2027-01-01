package io.github.junichiro999222.kaeru;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;
import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.core.content.FileProvider;
import java.io.File;

/** 動画の上に重なる透明な画面。ここからAIを開き、閉じられたら動画に戻る。 */
public class AskActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return;
        String q = getIntent().getStringExtra("q");
        // 質問が自動で入らなかったときは、貼り付ければよい
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("質問", q));
        try {
            if (getIntent().getIntExtra("dest", Dest.WEB) == Dest.WEB) web(q); else share(q);
        } catch (ActivityNotFoundException e) {
            Log.w(FrogService.TAG, "no app", e);
            Toast.makeText(this, "開けるアプリがありません。送り先を変えてみてね", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    static Uri url(String q) { return new Uri.Builder().scheme("https").authority("chatgpt.com").path("/").appendQueryParameter("q", q).build(); }

    private void web(String q) {
        Rect s = getWindowManager().getMaximumWindowMetrics().getBounds();
        CustomTabsIntent tab = new CustomTabsIntent.Builder()
                .setInitialActivityHeightPx(Math.round(s.height() * Dest.height(this, s.width() > s.height()) / 100f), CustomTabsIntent.ACTIVITY_HEIGHT_ADJUSTABLE)
                .setInitialActivityWidthPx(Math.round(s.width() * Dest.width(this, true) / 100f))
                .setActivitySideSheetBreakpointDp(600)
                .setToolbarCornerRadiusDp(16)
                .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
                .build();
        String browser = CustomTabsClient.getPackageName(this, null);
        if (browser != null) tab.intent.setPackage(browser);
        tab.intent.setData(url(q));
        Log.i(FrogService.TAG, "open web " + browser);
        startActivityForResult(tab.intent, 1, tab.startAnimationBundle);
    }

    private void share(String q) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, q);
        String path = getIntent().getStringExtra("image");
        if (path != null) {
            Uri u = FileProvider.getUriForFile(this, getPackageName() + ".files", new File(path));
            i.setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(ClipData.newRawUri("画面", u));
        }
        boolean app = getIntent().getIntExtra("dest", 0) == Dest.APP;
        if (app) i.setPackage("com.openai.chatgpt");
        Log.i(FrogService.TAG, "open share app=" + app);
        startActivityForResult(app ? i : Intent.createChooser(i, "質問の送り先"), 1);
    }

    @Override protected void onActivityResult(int r, int c, Intent d) { finish(); }
}
