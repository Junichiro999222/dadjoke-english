package io.github.junichiro999222.ika;

import android.accessibilityservice.AccessibilityService;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import java.util.ArrayDeque;

/** 画面に浮かぶいかちゃん。タップしたときだけ画面を撮り、端末の中で文字を読み取る。 */
public class IkaService extends AccessibilityService {
    static final String TAG = "IKA";
    static volatile boolean running;

    private static final String HINT = "単語をタップ、またはなぞる";
    private static final String ASK = "これについて、" + Page.MARK + "。（スマホの画面から自動で読み取った文字なので、誤字は推測して）";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private TextRecognizer ocr;
    private ImageView ika;
    private WindowManager.LayoutParams ikaAt;
    private FrameLayout panel;
    private FloatWindow chat;
    private TextView bin;
    private Bitmap shot;
    private boolean busy;
    private ValueAnimator swim, glide;

    @Override protected void onServiceConnected() {
        wm = getSystemService(WindowManager.class);
        ocr = TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
        chat = new FloatWindow(this, new FloatWindow.Host() {
            @Override public void capture() { IkaService.this.capture(); }
            @Override public void closed() { swim(false); }
            @Override public void restart() {
                if (swim != null) swim.cancel();
                chat.restart();
                Toast.makeText(IkaService.this, "いかちゃんを再起動しました", Toast.LENGTH_SHORT).show();
            }
        });
        prefs().registerOnSharedPreferenceChangeListener(sizes);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(lock, f);
        locked = getSystemService(KeyguardManager.class).isKeyguardLocked();
        running = true;
        if (!Dest.off(this)) addIka();
    }

    // 設定でサイズを変えたら、開いている窓にもすぐ反映する
    private final SharedPreferences.OnSharedPreferenceChangeListener sizes = (p, k) -> {
        if (k != null && (k.startsWith("w_") || k.startsWith("h_")) && chat != null) chat.layout(false);
        if ("off".equals(k) && running) { if (Dest.off(this)) quit(); else if (ika == null) addIka(); }
    };

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        closePanel();
        stopGlide();
        if (swim != null) swim.cancel();
        if (chat != null) chat.layout(true);
        if (ika != null) { place(); wm.updateViewLayout(ika, ikaAt); }
    }

    @Override public void onDestroy() {
        if (running) unregisterReceiver(lock);
        running = false;
        ui.removeCallbacksAndMessages(null);
        prefs().unregisterOnSharedPreferenceChangeListener(sizes);
        stopGlide();
        if (swim != null) swim.cancel();
        if (chat != null) chat.destroy();
        closePanel();
        if (ika != null) { wm.removeView(ika); ika = null; }
        hideBin();
        if (ocr != null) ocr.close();
        Log.i(TAG, "stopped");
        super.onDestroy();
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    /** ドット絵がにじまないよう、36ドットの整数倍にする。 */
    private int side() { return Math.max(1, Math.round(dp(68) / 36f)) * 36; }
    private Rect screen() { return wm.getMaximumWindowMetrics().getBounds(); }
    private SharedPreferences prefs() { return Dest.prefs(this); }

    // ---------- いかちゃん ----------
    private void addIka() {
        int size = side();
        ikaAt = new WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        ikaAt.gravity = Gravity.TOP | Gravity.LEFT;
        ikaAt.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        ika = new ImageView(this);
        ika.setImageResource(R.drawable.ika);
        ika.setContentDescription("いかちゃん：画面の文字を調べる");
        Ui.noBackGesture(ika);
        ika.setOnClickListener(v -> capture());
        ika.setOnTouchListener(new View.OnTouchListener() {
            float x, y; int fx, fy; boolean moved, held;
            /** 直前の指の位置（時刻, x, y）。標準の VelocityTracker は、動きが飛び飛びに届くと「止まっていた」とみなすので使わない。 */
            final ArrayDeque<float[]> trail = new ArrayDeque<>();
            void track(MotionEvent e) {
                float t = e.getEventTime() - e.getDownTime();
                trail.add(new float[]{t, e.getRawX(), e.getRawY()});
                while (trail.size() > 1 && t - trail.peekFirst()[0] > 120) trail.removeFirst();
            }
            final Runnable hold = () -> { held = true; ika.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); settings(); };
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (v != ika) return true;   // 終了したあとに、残りのドラッグが届くことがある
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) trail.clear();
                track(e);
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (glide != null) { stopGlide(); save(ikaAt.x, ikaAt.y); }   // 泳いでいる途中でつかまえた
                        x = e.getRawX(); y = e.getRawY(); fx = ikaAt.x; fy = ikaAt.y; moved = held = false;
                        ui.postDelayed(hold, 550); break;
                    case MotionEvent.ACTION_MOVE:
                        if (held) break;
                        if (!moved && Math.hypot(e.getRawX() - x, e.getRawY() - y) > dp(10)) { moved = true; ui.removeCallbacks(hold); showBin(); }
                        if (moved) {
                            ikaAt.x = fx + Math.round(e.getRawX() - x); ikaAt.y = fy + Math.round(e.getRawY() - y);
                            wm.updateViewLayout(ika, ikaAt);
                            lightBin(overBin(e));
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        ui.removeCallbacks(hold);
                        if (moved) {
                            boolean drop = overBin(e);
                            hideBin();
                            if (drop) {
                                Toast.makeText(IkaService.this, "いかちゃんは帰りました。アプリを開くと戻ります", Toast.LENGTH_LONG).show();
                                ui.post(() -> Dest.setOff(IkaService.this, true));
                                break;
                            }
                            ikaAt.x = fx + Math.round(e.getRawX() - x); ikaAt.y = fy + Math.round(e.getRawY() - y);
                            float[] a = trail.peekFirst(), b = trail.peekLast();
                            float sec = Math.max(.016f, (b[0] - a[0]) / 1000);
                            glide((b[1] - a[1]) / sec, (b[2] - a[2]) / sec);
                        } else if (!held) v.performClick();
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        ui.removeCallbacks(hold); hideBin(); place(); wm.updateViewLayout(ika, ikaAt); break;
                    default: break;
                }
                return true;
            }
        });
        place();
        wm.addView(ika, ikaAt);
        show(true);
        Log.i(TAG, "squid " + (ikaAt.x + size / 2) + " " + (ikaAt.y + size / 2));
    }

    /** 窓が開いたら帯の席へ、閉じたら元の場所へ泳ぐ。 */
    private void swim(boolean in) {
        if (ika == null) return;
        stopGlide();
        if (swim != null) swim.cancel();
        int half = side() / 2;
        int[] seat = chat.seat();
        float small = chat.seatSize() / (float) side();
        place();
        int hx = ikaAt.x, hy = ikaAt.y, sx = seat[0] - half, sy = seat[1] - half;
        chat.seated(false);
        swim = ValueAnimator.ofFloat(in ? 0 : 1, in ? 1 : 0);
        swim.setDuration(420);
        swim.addUpdateListener(a -> {
            if (ika == null) return;
            float t = (float) a.getAnimatedValue();
            ikaAt.x = Math.round(hx + (sx - hx) * t); ikaAt.y = Math.round(hy + (sy - hy) * t);
            ika.setScaleX(1 + (small - 1) * t); ika.setScaleY(1 + (small - 1) * t);
            wm.updateViewLayout(ika, ikaAt);
        });
        swim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                swim = null;
                chat.seated(true);
                if (ika == null) return;
                place(); ika.setScaleX(1); ika.setScaleY(1);
                wm.updateViewLayout(ika, ikaAt);
                show(panel == null && !busy);
                Log.i(TAG, in ? "seated" : "home");
            }
        });
        show(true);
        swim.start();
    }

    private static final int GLIDE = 700;
    /** 離したときの勢いで、少しだけすーっと進んで止まる。速さは px/秒。画面の端では止まる。 */
    private void glide(float vx, float vy) {
        // だんだん遅くなる動き 1-(1-t)^3 の出だしの速さが、指の速さと同じになる距離
        float dx = vx * GLIDE / 3000f, dy = vy * GLIDE / 3000f, far = (float) Math.hypot(dx, dy);
        if (far > dp(180)) { dx *= dp(180) / far; dy *= dp(180) / far; }
        else if (far < dp(6)) dx = dy = 0;
        int x0 = ikaAt.x, y0 = ikaAt.y;
        save(x0 + Math.round(dx), y0 + Math.round(dy));
        place();   // 止まる場所（画面の中）
        int x1 = ikaAt.x, y1 = ikaAt.y;
        if (Math.hypot(x1 - x0, y1 - y0) < dp(6)) { wm.updateViewLayout(ika, ikaAt); rest(); return; }
        ikaAt.x = x0; ikaAt.y = y0;
        ValueAnimator g = ValueAnimator.ofFloat(0, 1);
        glide = g;
        g.setDuration(GLIDE);
        g.setInterpolator(t -> 1 - (1 - t) * (1 - t) * (1 - t));
        g.addUpdateListener(a -> {
            if (ika == null || glide != g) return;
            float t = (float) a.getAnimatedValue();
            ikaAt.x = Math.round(x0 + (x1 - x0) * t); ikaAt.y = Math.round(y0 + (y1 - y0) * t);
            wm.updateViewLayout(ika, ikaAt);
        });
        g.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) { if (glide == g) { glide = null; rest(); } }
        });
        Log.i(TAG, "glide from " + (x0 + side() / 2) + " " + (y0 + side() / 2) + " speed " + Math.round(Math.hypot(vx, vy)));
        g.start();
    }
    private void rest() { Log.i(TAG, "rest " + (ikaAt.x + side() / 2) + " " + (ikaAt.y + side() / 2)); }
    private void stopGlide() { ValueAnimator g = glide; glide = null; if (g != null) g.cancel(); }
    private void save(int x, int y) {
        Rect s = screen();
        prefs().edit().putFloat("x", unit(x, s.width())).putFloat("y", unit(y, s.height())).apply();
    }

    private float unit(int v, int total) { return Math.max(0f, Math.min(1f, v / (float) Math.max(1, total - side()))); }
    private void place() {
        Rect s = screen();
        ikaAt.x = Math.round(prefs().getFloat("x", 1f) * (s.width() - side()));
        ikaAt.y = Math.round(prefs().getFloat("y", .3f) * (s.height() - side()));
    }

    private void settings() { startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }

    /** 終了。画面から全部消す。ユーザー補助はオンのままなので、アプリを開けばすぐ戻せる。 */
    private void quit() {
        stopGlide();
        if (swim != null) swim.cancel();
        hideBin(); closePanel(); chat.destroy();
        ui.removeCallbacksAndMessages(null);
        if (ika != null) { wm.removeView(ika); ika = null; }
        Log.i(TAG, "quit");
    }

    // ---------- ドラッグ中に出る ✕ ----------
    private int binY() { return screen().height() - dp(110); }
    private boolean overBin(MotionEvent e) { return Math.hypot(e.getRawX() - screen().width() / 2f, e.getRawY() - binY()) < dp(64); }
    private void showBin() {
        if (bin != null) return;
        bin = Ui.text(this, "✕", 26, Ui.TEXT);
        bin.setGravity(Gravity.CENTER);
        FrameLayout box = new FrameLayout(this);   // 大きくなっても切れないよう余白を持たせる
        box.addView(bin, new FrameLayout.LayoutParams(dp(68), dp(68), Gravity.CENTER));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(dp(100), dp(100), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.x = screen().width() / 2 - dp(50); lp.y = binY() - dp(50);
        wm.addView(box, lp);
        lightBin(false);
    }
    private void lightBin(boolean on) {
        if (bin == null || Boolean.valueOf(on).equals(bin.getTag())) return;
        bin.setTag(on);
        bin.setBackground(Ui.round(this, on ? Ui.SUN : 0xE60A6A8E, 34, on ? 0 : Ui.AQUA));
        bin.setTextColor(on ? Ui.INK : Ui.TEXT);
        bin.animate().scaleX(on ? 1.3f : 1).scaleY(on ? 1.3f : 1).setDuration(120);
        if (on) ika.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }
    private void hideBin() { if (bin != null) { wm.removeView((View) bin.getParent()); bin = null; } }

    // ---------- 撮影と読み取り ----------
    private void capture() {
        if (busy || panel != null || locked) return;
        busy = true;
        show(false);
        ui.postDelayed(() -> { if (ika != null) takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult r) {
                pauseVideo();
                Bitmap hard = Bitmap.wrapHardwareBuffer(r.getHardwareBuffer(), r.getColorSpace());
                Bitmap soft = hard == null ? null : hard.copy(Bitmap.Config.ARGB_8888, false);
                r.getHardwareBuffer().close();
                if (soft == null) { fail("画面を撮れませんでした"); return; }
                if (locked) { busy = false; return; }
                shot = soft;
                ocr.process(InputImage.fromBitmap(soft, 0)).addOnSuccessListener(IkaService.this::showPanel)
                        .addOnFailureListener(e -> { Log.e(TAG, "ocr", e); fail("文字を読み取れませんでした"); });
            }
            @Override public void onFailure(int code) {
                fail(code == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ? "少し待ってからもう一度タップしてね" : "画面を撮れませんでした（" + code + "）");
            }
        }); }, 150);
    }

    // ---------- ロック画面 ----------
    private boolean locked;
    private final BroadcastReceiver lock = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) lock(true);
            else if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) lock(false);
            else lock(getSystemService(KeyguardManager.class).isKeyguardLocked());
        }
    };
    /** 画面が消えている間とロック画面では、いかちゃんも窓も隠す。 */
    private void lock(boolean on) {
        locked = on;
        if (on) { ui.removeCallbacksAndMessages(null); hideBin(); closePanel(); }
        show(true);
        Log.i(TAG, on ? "locked" : "unlocked");
    }
    private void show(boolean on) {
        boolean see = on && !locked;
        if (ika != null) ika.setVisibility(see && (!chat.isOpen() || swim != null) ? View.VISIBLE : View.INVISIBLE);
        if (chat != null) chat.visible(see);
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
        show(true);
        if (locked) return;
        Toast.makeText(this, m, Toast.LENGTH_LONG).show();
    }

    // ---------- 選ぶ画面 ----------
    private void showPanel(Text result) {
        if (!running || shot == null || ika == null || locked) return;
        TextView picked = Ui.text(this, HINT, 16, Ui.TEXT);
        CaptureView[] ref = new CaptureView[1];
        CaptureView view = ref[0] = new CaptureView(this, shot, () -> {
            String s = ref[0].text(true);
            picked.setText(s.isEmpty() ? HINT : s);
        });
        int top = wm.getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
        boolean wide = screen().width() > screen().height();
        int n = 0;
        for (Text.TextBlock b : result.getTextBlocks()) for (Text.Line l : b.getLines()) {
            n++;
            for (CaptureView.Word w : Words.of(l, n)) if (wide || w.box.bottom > top) view.words.add(w);
        }
        if (view.words.isEmpty()) { fail("文字が見つかりませんでした。文字が見えている画面でタップしてね"); return; }

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(Ui.round(this, 0xF50A6A8E, 26, Ui.LINE));
        bar.setElevation(dp(8));
        bar.setPadding(dp(10), dp(10), dp(10), dp(10));
        picked.setGravity(Gravity.CENTER);
        picked.setMaxLines(2);
        picked.setEllipsize(android.text.TextUtils.TruncateAt.END);
        picked.setPadding(dp(8), 0, dp(8), dp(8));
        bar.addView(picked, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(this);
        row.setBaselineAligned(false);   // 文字の大きさが違っても、ボタンの高さをそろえる
        TextView mean = Ui.pill(this, "意味", true, v -> ask(view));
        mean.setTextSize(19);
        mean.setPadding(0, 0, 0, 0);
        TextView talk = Ui.pill(this, "チャットをひらく", false, v -> openChat(null));
        talk.setPadding(dp(8), 0, dp(8), 0);
        talk.setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1, android.util.TypedValue.COMPLEX_UNIT_SP);   // 文字を大きくしている端末でも切れないように
        View set = Ui.icon(this, R.drawable.gear, "設定", v -> { closePanel(); settings(); });
        View shut = Ui.icon(this, R.drawable.cross, "閉じる", v -> closePanel());
        row.addView(mean, new LinearLayout.LayoutParams(0, dp(52), 5));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, dp(52), 6);
        right.leftMargin = dp(8);
        row.addView(talk, right);
        row.addView(set, new LinearLayout.LayoutParams(dp(40), dp(52)));
        row.addView(shut, new LinearLayout.LayoutParams(dp(40), dp(52)));
        bar.addView(row, new LinearLayout.LayoutParams(-1, -2));

        panel = new FrameLayout(this);
        panel.addView(view);
        // 横画面の字幕は下に出るので、バーは上に置く。じゃまなときは、バーを持って上下に動かせる
        android.graphics.Insets safe = wm.getMaximumWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(wide ? dp(440) : -1, -2, Gravity.CENTER_HORIZONTAL | (wide ? Gravity.TOP : Gravity.BOTTOM));
        at.setMargins(dp(12) + safe.left, dp(8) + safe.top, dp(12) + safe.right, dp(12) + safe.bottom);
        panel.addView(bar, at);
        bar.setOnTouchListener(new View.OnTouchListener() {
            float y, from;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { y = e.getRawY(); from = v.getTranslationY(); }
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE || e.getActionMasked() == MotionEvent.ACTION_UP) {
                    float low = at.topMargin - v.getTop(), high = panel == null ? low : panel.getHeight() - at.bottomMargin - v.getBottom();
                    v.setTranslationY(Math.max(low, Math.min(high, from + e.getRawY() - y)));
                }
                return true;
            }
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
            int ja = 0; for (CaptureView.Word x : view.words) if (Words.cjk(x.text)) ja++;
            Log.i(TAG, "panel words=" + view.words.size() + " ja=" + ja);
            Log.i(TAG, "word " + w.box.centerX() + " " + w.box.centerY());
            logAt("ask", mean); logAt("talk", talk); logAt("bar", picked); logAt("set", set); logAt("shut", shut);
        }, 400);
    }

    private void logAt(String name, View v) {
        int[] p = new int[2]; v.getLocationOnScreen(p);
        Log.i(TAG, name + " " + (p[0] + v.getWidth() / 2) + " " + (p[1] + v.getHeight() / 2));
    }

    private void closePanel() {
        if (panel != null) { wm.removeView(panel); panel = null; }
        shot = null; busy = false;
        show(true);
    }

    // ---------- 質問 ----------
    private void ask(CaptureView view) {
        String picked = view.text(true), all = view.text(false);
        if (picked.isEmpty()) { Toast.makeText(this, "先に単語をタップして選んでね", Toast.LENGTH_SHORT).show(); return; }
        // 小さい窓で答えがすぐ見えるよう、短く。選んだ言葉を先頭に置く
        StringBuilder q = new StringBuilder("「").append(picked).append("」\n").append(ASK);
        if (!all.equals(picked)) q.append("\n画面の文字: ").append(cut(all.replace('\n', ' '), 500));
        openChat(q.toString());
    }

    /** 窓を開いて、いかちゃんを帯へ泳がせる。q が null なら、質問は送らずに開くだけ。 */
    private void openChat(String q) {
        boolean out = !chat.isOpen();
        closePanel();
        chat.open(q);
        if (!out || ika == null) return;
        wm.removeView(ika); wm.addView(ika, ikaAt);   // 泳ぐあいだ、窓より手前に
        ika.setVisibility(View.VISIBLE);
        ui.postDelayed(() -> { if (chat.isOpen() && !locked) swim(true); }, 250);
    }

    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + "…"; }
}
