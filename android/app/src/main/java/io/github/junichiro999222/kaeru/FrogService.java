package io.github.junichiro999222.kaeru;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** 画面に浮かぶカエル。タップしたときだけ画面を撮り、端末の中で英語を読み取る。 */
public class FrogService extends AccessibilityService {
    static final String TAG = "KAERU";
    static volatile boolean running;

    private static final String[][] ASKS = {
            {"意味", "意味と、この場面でのニュアンスは？"},
            {"オチ解説", "ジョークのオチを説明して。何と何が掛かっているの？"},
            {"例文", "やさしい例文を3つ、訳つきで教えて。"},
    };

    private final Handler ui = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private TextRecognizer ocr;
    private ImageView frog;
    private WindowManager.LayoutParams frogAt;
    private FrameLayout panel;
    private FloatWindow chat;
    private Bitmap shot;
    private boolean busy;
    private String before = "";
    private long beforeTime;

    @Override protected void onServiceConnected() {
        wm = getSystemService(WindowManager.class);
        ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        chat = new FloatWindow(this);
        prefs().registerOnSharedPreferenceChangeListener(sizes);
        addFrog();
        running = true;
    }

    // 設定でサイズを変えたら、開いている窓にもすぐ反映する
    private final SharedPreferences.OnSharedPreferenceChangeListener sizes = (p, k) -> {
        if (k != null && (k.startsWith("w_") || k.startsWith("h_")) && chat != null) chat.layout(false);
    };

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        closePanel();
        if (chat != null) chat.layout(true);
        if (frog != null) { place(); wm.updateViewLayout(frog, frogAt); }
    }

    @Override public void onDestroy() {
        running = false;
        ui.removeCallbacksAndMessages(null);
        prefs().unregisterOnSharedPreferenceChangeListener(sizes);
        if (chat != null) chat.close();
        closePanel();
        if (frog != null) { wm.removeView(frog); frog = null; }
        if (ocr != null) ocr.close();
        super.onDestroy();
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private Rect screen() { return wm.getMaximumWindowMetrics().getBounds(); }
    private SharedPreferences prefs() { return getSharedPreferences("kaeru", MODE_PRIVATE); }

    // ---------- カエル ----------
    private void addFrog() {
        int size = dp(56);
        frogAt = new WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        frogAt.gravity = Gravity.TOP | Gravity.LEFT;
        frogAt.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        frog = new ImageView(this);
        frog.setImageResource(R.drawable.frog);
        frog.setContentDescription("カエル先生：画面の英語を調べる");
        frog.setOnClickListener(v -> capture());
        frog.setOnTouchListener(new View.OnTouchListener() {
            float x, y; int fx, fy; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: x = e.getRawX(); y = e.getRawY(); fx = frogAt.x; fy = frogAt.y; moved = false; break;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.hypot(e.getRawX() - x, e.getRawY() - y) > dp(10)) moved = true;
                        if (moved) { frogAt.x = fx + Math.round(e.getRawX() - x); frogAt.y = fy + Math.round(e.getRawY() - y); wm.updateViewLayout(frog, frogAt); }
                        break;
                    case MotionEvent.ACTION_UP:
                        if (moved) {
                            Rect s = screen();
                            prefs().edit().putFloat("x", unit(frogAt.x, s.width())).putFloat("y", unit(frogAt.y, s.height())).apply();
                            place(); wm.updateViewLayout(frog, frogAt);
                        } else v.performClick();
                        break;
                    default: break;
                }
                return true;
            }
        });
        place();
        wm.addView(frog, frogAt);
        Log.i(TAG, "frog " + (frogAt.x + size / 2) + " " + (frogAt.y + size / 2));
    }

    private float unit(int v, int total) { return Math.max(0f, Math.min(1f, v / (float) Math.max(1, total - dp(56)))); }
    private void place() {
        Rect s = screen();
        frogAt.x = Math.round(prefs().getFloat("x", 1f) * (s.width() - dp(56)));
        frogAt.y = Math.round(prefs().getFloat("y", .3f) * (s.height() - dp(56)));
    }

    // ---------- 撮影と読み取り ----------
    private void capture() {
        if (busy || panel != null) return;
        busy = true;
        frog.setVisibility(View.INVISIBLE);
        chat.visible(false);
        ui.postDelayed(() -> takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult r) {
                pauseVideo();
                Bitmap hard = Bitmap.wrapHardwareBuffer(r.getHardwareBuffer(), r.getColorSpace());
                Bitmap soft = hard == null ? null : hard.copy(Bitmap.Config.ARGB_8888, false);
                r.getHardwareBuffer().close();
                if (soft == null) { fail("画面を撮れませんでした"); return; }
                shot = soft;
                ocr.process(InputImage.fromBitmap(soft, 0)).addOnSuccessListener(FrogService.this::showPanel)
                        .addOnFailureListener(e -> { Log.e(TAG, "ocr", e); fail("文字を読み取れませんでした"); });
            }
            @Override public void onFailure(int code) {
                fail(code == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ? "少し待ってからもう一度タップしてね" : "画面を撮れませんでした（" + code + "）");
            }
        }), 150);
    }

    private void pauseVideo() {
        AudioManager a = getSystemService(AudioManager.class);
        if (!a.isMusicActive()) return;
        a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE));
        a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE));
    }

    private void fail(String m) {
        Log.w(TAG, "fail " + m);
        busy = false; shot = null;
        chat.visible(true);
        if (frog != null) frog.setVisibility(View.VISIBLE);
        Toast.makeText(this, m, Toast.LENGTH_LONG).show();
    }

    // ---------- 選ぶ画面 ----------
    private void showPanel(Text result) {
        if (!running || shot == null) return;
        TextView picked = new TextView(this);
        CaptureView[] ref = new CaptureView[1];
        CaptureView view = ref[0] = new CaptureView(this, shot, () -> {
            String s = ref[0].text(true);
            picked.setText(s.isEmpty() ? "知りたい単語をタップ、またはなぞって選んでね" : s);
        });
        int top = wm.getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
        boolean wide = screen().width() > screen().height();
        int n = 0;
        for (Text.TextBlock b : result.getTextBlocks()) for (Text.Line l : b.getLines()) {
            n++;
            for (Text.Element e : l.getElements()) {
                Rect r = e.getBoundingBox();
                if (r == null || !e.getText().matches(".*[A-Za-z].*") || (!wide && r.bottom <= top)) continue;
                view.words.add(new CaptureView.Word(e.getText(), r, n));
            }
        }
        if (view.words.isEmpty()) { fail("英語が見つかりませんでした。字幕が出ているときにタップしてね"); return; }

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(0xFFF4FBE6);
        bar.setPadding(dp(12), dp(8), dp(12), dp(8));
        picked.setText("知りたい単語をタップ、またはなぞって選んでね");
        picked.setTextColor(0xFF17351D); picked.setTextSize(18); picked.setMaxLines(3);
        bar.addView(picked);
        LinearLayout row = new LinearLayout(this);
        for (String[] a : ASKS) row.addView(button(a[0], 0xFF3F9B46, v -> ask(view, a[1])), new LinearLayout.LayoutParams(0, dp(50), 1));
        bar.addView(row);
        LinearLayout low = new LinearLayout(this);
        Button dest = button(Dest.NAMES[Dest.get(this)], 0xFF17351D, v -> {
            int d = (Dest.get(this) + 1) % Dest.NAMES.length;
            Dest.set(this, d);
            ((Button) v).setText(Dest.NAMES[d]);
        });
        low.addView(dest, new LinearLayout.LayoutParams(0, dp(50), 2));
        Button set = button("設定", 0xFF17351D, v -> {
            closePanel();
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        });
        low.addView(set, new LinearLayout.LayoutParams(0, dp(50), 1));
        // バーの下に隠れた単語を選べるように、上下を入れ替える
        Button flip = button("↕", 0xFF17351D, v -> {
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) bar.getLayoutParams();
            p.gravity = p.gravity == Gravity.TOP ? Gravity.BOTTOM : Gravity.TOP;
            bar.setLayoutParams(p);
            bar.requestApplyInsets();
        });
        flip.setContentDescription("操作バーを上下に動かす");
        low.addView(flip, new LinearLayout.LayoutParams(dp(52), dp(50)));
        low.addView(button("閉じる", 0xFF17351D, v -> closePanel()), new LinearLayout.LayoutParams(0, dp(50), 1));
        bar.addView(low);

        panel = new FrameLayout(this);
        panel.addView(view);
        // 横画面の字幕は下に出るので、操作バーは上に置く
        panel.addView(bar, new FrameLayout.LayoutParams(-1, -2, wide ? Gravity.TOP : Gravity.BOTTOM));
        bar.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets s = in.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            boolean up = ((FrameLayout.LayoutParams) v.getLayoutParams()).gravity == Gravity.TOP;
            v.setPadding(dp(12) + s.left, dp(8) + (up ? s.top : 0), dp(12) + s.right, dp(8) + (up ? 0 : s.bottom));
            return in;
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.OPAQUE);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setFitInsetsTypes(0);
        wm.addView(panel, lp);
        busy = false;
        ui.postDelayed(() -> {
            if (panel == null) return;
            CaptureView.Word w = view.words.get(0);
            for (CaptureView.Word x : view.words) if (x.box.bottom < bar.getTop() || x.box.top > bar.getBottom()) { w = x; break; }
            Log.i(TAG, "panel words=" + view.words.size());
            Log.i(TAG, "word " + w.box.centerX() + " " + w.box.centerY());
            logAt("ask", row.getChildAt(0)); logAt("dest", dest); logAt("set", set); logAt("flip", flip);
        }, 400);
    }

    private void logAt(String name, View v) {
        int[] p = new int[2]; v.getLocationOnScreen(p);
        Log.i(TAG, name + " " + (p[0] + v.getWidth() / 2) + " " + (p[1] + v.getHeight() / 2));
    }

    private Button button(String s, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(15); b.setTextColor(0xFFFFFFFF); b.setMaxLines(1);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
        b.setOnClickListener(l);
        return b;
    }

    private void closePanel() {
        if (panel != null) { wm.removeView(panel); panel = null; }
        shot = null; busy = false;
        if (chat != null) chat.visible(true);
        if (frog != null) frog.setVisibility(View.VISIBLE);
    }

    // ---------- 質問 ----------
    private void ask(CaptureView view, String what) {
        String picked = view.text(true), all = view.text(false);
        if (picked.isEmpty()) { Toast.makeText(this, "先に単語をタップして選んでね", Toast.LENGTH_SHORT).show(); return; }
        long now = SystemClock.elapsedRealtime();
        // 小さい窓で答えがすぐ見えるよう、短く。選んだ言葉を先頭に置く
        StringBuilder q = new StringBuilder("「").append(picked).append("」\n").append(what)
                .append("日本語で短く。（動画で英語を勉強中。文字は自動読み取りなので誤字は推測して）");
        if (!all.equals(picked)) q.append("\n画面の英語: ").append(cut(all.replace('\n', ' '), 500));
        if (!before.isEmpty() && now - beforeTime < 120_000 && !before.equals(picked)) q.append("\n少し前のセリフ: ").append(cut(before, 200));
        before = picked; beforeTime = now;

        int dest = Dest.get(this);
        if (dest == Dest.FLOAT) {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("質問", q));
            closePanel();
            boolean first = !chat.isOpen();
            chat.open(q.toString(), AskActivity.url(q.toString()));
            if (first) { wm.removeView(frog); wm.addView(frog, frogAt); }   // カエルを窓より手前に
            return;
        }
        chat.close();
        Intent i = new Intent(this, AskActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                .putExtra("q", q.toString()).putExtra("dest", dest);
        if (dest != Dest.WEB) {
            File dir = new File(getCacheDir(), "shots"), f = new File(dir, "shot.jpg");
            dir.mkdirs();
            try (FileOutputStream o = new FileOutputStream(f)) { shot.compress(Bitmap.CompressFormat.JPEG, 88, o); i.putExtra("image", f.getPath()); }
            catch (IOException e) { Log.e(TAG, "save", e); }
        }
        closePanel();
        startActivity(i);
    }

    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + "…"; }
}
