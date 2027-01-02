package io.github.junichiro999222.ika;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 画面に浮かぶChatGPTの窓。上の帯で移動、左端で最小化、右下の角でサイズ変更。
 * ✕ は隠すだけで中身を残すので、次の質問も同じ会話に続く。
 */
class FloatWindow {
    interface Host { void capture(); void closed(); void restart(); }

    private static final int BARS = WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout();
    private static final int HEAD = 42;
    private final Context c;
    private final Host host;
    private final WindowManager wm;
    private final WindowManager.LayoutParams lp;
    private final Rect want = new Rect();   // キーボードがないときの位置と大きさ
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Mood mood = new Mood();
    private Root root;
    private WebView web;
    private LinearLayout head;
    private TextView fold, title, again, close, grip;
    private WaveText status;
    private ImageView ika;
    private final Rect back = new Rect();   // 最小化する前の場所
    private boolean open, shown, small, lost;
    private int keyboard, ask;
    private String state = "";
    private long asked, moodAt;
    private boolean touched = true;   // 質問のあとに自分で触ったら、勝手にスクロールしない
    private int resent = -1;   // 送り直しは1つの質問につき1回だけ
    private boolean waiting;   // 質問してから、ChatGPTが考え始めるまで

    /** 窓の外を触ったら、キーボードと戻るボタンを下のアプリに返す。 */
    private class Root extends FrameLayout {
        Root(Context c) { super(c); }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) { focus(false); return true; }
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && e.getY() > dp(HEAD)) { touched = true; focus(true); }
            return super.dispatchTouchEvent(e);
        }
        @Override public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getKeyCode() != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);
            if (e.getAction() == KeyEvent.ACTION_UP) { if (web != null && web.canGoBack()) web.goBack(); else focus(false); }
            return true;
        }
    }

    FloatWindow(Context service, Host host) {
        this.host = host;
        c = new ContextThemeWrapper(service, R.style.Main);
        wm = service.getSystemService(WindowManager.class);
        lp = new WindowManager.LayoutParams(0, 0, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        lp.setFitInsetsTypes(BARS);
        lp.setTitle("いかちゃんのChatGPT");
    }

    boolean isOpen() { return open; }
    /** ロック画面や撮影のあいだ、一時的に隠す。 */
    void visible(boolean on) {
        shown = on && open;
        if (root == null) return;
        root.setVisibility(shown ? View.VISIBLE : View.INVISIBLE);
        if (!shown) focus(false);
        ui.removeCallbacks(tick);
        if (shown) ui.post(tick);
    }

    /** 質問する。会話が残っていれば続きに、なければ新しく。q が null なら、質問せずに開くだけ。 */
    void open(String q) {
        boolean first = root == null, was = open;
        if (first) build();
        open = true;
        if (!was) { web.onResume(); layout(true); }
        if (small) fold(false);
        visible(true);
        if (q != null) {
            asked = SystemClock.elapsedRealtime(); waiting = true; lost = touched = false;
            ask++;
            ui.removeCallbacks(tick); ui.post(tick);
            if (first) fresh(q); else type(q, ask, 0);
        } else {
            if (first) { waiting = lost = false; touched = true; web.loadUrl("https://chatgpt.com/"); }
            Log.i(IkaService.TAG, "chat only");
        }
        Log.i(IkaService.TAG, "open float");
        logPlaces();
    }

    /** ✕。会話は残したまま隠す。 */
    void close() {
        if (!open) return;
        open = false;
        visible(false);
        web.onPause();
        Log.i(IkaService.TAG, "closed");
        host.closed();
    }

    /** ↻。ログイン画面などで真っ白になったときに、ページの記録も消して新しく始める。 */
    void restart() {
        Log.i(IkaService.TAG, "restart");
        Rect keep = new Rect(want);
        destroy();
        WebStorage.getInstance().deleteAllData();
        build();
        web.clearCache(true);
        open = true;
        want.set(keep); apply();
        asked = 0; waiting = false; lost = false; touched = true; ask++;
        visible(true);
        int id = ask;
        CookieManager.getInstance().removeAllCookies(x -> { if (!stale(id)) web.loadUrl("https://chatgpt.com/"); });
        logPlaces();
    }

    /** いかちゃんの終了。会話も片付ける。 */
    void destroy() {
        ui.removeCallbacksAndMessages(null);
        open = shown = small = false; keyboard = 0; state = "";
        if (root != null) { wm.removeView(root); root = null; }
        if (web != null) { web.stopLoading(); web.destroy(); web = null; }
    }

    /** 帯の中の、いかちゃんの席。 */
    int[] seat() { int[] p = new int[2]; ika.getLocationOnScreen(p); return new int[]{p[0] + ika.getWidth() / 2, p[1] + ika.getHeight() / 2}; }
    int seatSize() { return ikaSize(); }
    void seated(boolean on) { if (ika != null) ika.setVisibility(on ? View.VISIBLE : View.INVISIBLE); }

    // ---------- 質問を送る ----------
    private void fresh(String q) {
        state = ""; web.loadUrl(new Uri.Builder().scheme("https").authority("chatgpt.com").path("/").appendQueryParameter("q", q).build().toString());
        int id = ask;
        if (resent != id) ui.postDelayed(() -> check(q, id, 0, 0), 4000);
    }
    /** アドレスで渡した質問は、たまに入力欄に残ったまま送られない。待機中なのに発言がない状態が続いたら、1回だけ送り直す。 */
    private void check(String q, int id, int n, int idle) {
        if (stale(id) || touched || n > 60) return;
        web.evaluateJavascript("[" + Page.STATE + "," + Page.COUNT + "].join()", r -> {
            if (stale(id) || touched) return;
            String k = r.replace("\"", "");
            if (k.matches("\\w+,[1-9]\\d*")) return;   // 送られている
            String url = web.getUrl();
            int i = k.equals("ready,0") && url != null && "chatgpt.com".equals(Uri.parse(url).getHost()) ? idle + 1 : 0;
            if (i < 5) { ui.postDelayed(() -> check(q, id, n + 1, i), 1000); return; }
            Log.i(IkaService.TAG, "resend");
            resent = id; waiting = true;
            type(q, id, 0);
        });
    }
    private boolean stale(int id) { return id != ask || web == null; }
    private void type(String q, int id, int n) {
        if (stale(id)) return;
        String h = web.getUrl() == null ? "" : String.valueOf(Uri.parse(web.getUrl()).getHost());
        if (!h.equals("chatgpt.com")) { fresh(q); return; }
        asked = SystemClock.elapsedRealtime();
        web.evaluateJavascript(Page.type(q), r -> {
            if (stale(id)) return;
            if (r.contains("typed")) ui.postDelayed(() -> send(q, id, 0), 300);
            else if (r.contains("busy") && n < 150) ui.postDelayed(() -> type(q, id, n + 1), 600);   // 前の答えが終わるのを待つ
            else if (n < 12) ui.postDelayed(() -> type(q, id, n + 1), 600);
            else { Log.w(IkaService.TAG, "no composer " + r); fresh(q); }
        });
    }
    private void send(String q, int id, int n) {
        if (stale(id)) return;
        web.evaluateJavascript(Page.SEND, r -> {
            if (stale(id)) return;
            if (r.contains("sent")) {
                asked = SystemClock.elapsedRealtime();
                ui.postDelayed(() -> { shape(); count(); }, 2500);
            } else if (n < 12) ui.postDelayed(() -> send(q, id, n + 1), 300);
            else {
                Log.w(IkaService.TAG, "send failed"); shape();
                waiting = false;
                c.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("質問", q));
                Toast.makeText(c, "うまく送れませんでした。質問はコピーしてあるので、貼り付けて送ってね", Toast.LENGTH_LONG).show();
            }
        });
    }

    // ---------- ひとこと ----------
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!shown || web == null) return;
            web.evaluateJavascript(Page.STATE, r -> { if (shown && web != null) state(r.replace("\"", "")); });
            measureKeyboard();
            ui.postDelayed(this, 700);
        }
    };
    private void state(String s) {
        String h = web.getUrl() == null ? "" : String.valueOf(Uri.parse(web.getUrl()).getHost());
        if (!h.isEmpty() && !h.equals("chatgpt.com") && web.getProgress() == 100) { s = "ready"; waiting = false; }   // ログイン画面など
        if (s.equals("busy")) waiting = false;
        else if (s.equals("ready") && waiting) { if (SystemClock.elapsedRealtime() - asked < 12_000) s = "busy"; else waiting = false; }
        if (lost) s = "lost";
        if (s.equals("busy") && !waiting) show(false);
        long now = SystemClock.elapsedRealtime();
        boolean work = s.equals("busy") || s.equals("load"), worked = state.equals("busy") || state.equals("load");
        if (!s.equals(state)) { Log.i(IkaService.TAG, "state " + s); shape(); if (s.equals("ready") && worked) { show(true); count(); } state = s; if (work && worked) return; }
        else if (!work || now - moodAt < 5000) return;
        moodAt = now;
        status.say(work ? mood.next() : s.equals("lost") ? Mood.LOST : Mood.READY, work);
    }
    /** 答えの先頭を見せる。done でも答えがまだ無ければ、ページの切り替え中なので、次の「待機中」でもう一度見せる。 */
    private void show(boolean done) {
        if (touched || small) return;
        int id = ask;
        web.evaluateJavascript(Page.SHOW, k -> { Log.i(IkaService.TAG, "show " + k); if (done && id == ask && k.startsWith("\"answer")) touched = true; });
    }
    private void count() { if (web != null) web.evaluateJavascript(Page.COUNT, k -> Log.i(IkaService.TAG, "same chat users=" + k)); }
    private void shape() { if (web != null) web.evaluateJavascript(Page.SHAPE, k -> Log.i(IkaService.TAG, "shape " + k)); }

    // ---------- 位置と大きさ ----------
    private int dp(float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    private int ikaSize() { return Math.max(1, dp(43) / 36) * 36; }
    private boolean wide() { Rect b = wm.getMaximumWindowMetrics().getBounds(); return b.width() > b.height(); }
    private Rect area() {
        WindowMetrics m = wm.getMaximumWindowMetrics();
        Insets i = m.getWindowInsets().getInsetsIgnoringVisibility(BARS);
        Rect b = m.getBounds();
        return new Rect(0, 0, b.width() - i.left - i.right, b.height() - i.top - i.bottom);
    }

    /** 設定の大きさに合わせる。reset なら、縦画面は下、横画面は左に寄せる。 */
    void layout(boolean reset) {
        if (root == null) return;
        Rect a = area(); boolean wide = wide();
        int w = a.width() * Dest.width(c, wide) / 100, h = a.height() * Dest.height(c, wide) / 100;
        int x = reset ? wide ? 0 : (a.width() - w) / 2 : want.left, y = reset ? a.height() - h : want.top;
        want.set(x, y, x + w, y + h);
        if (small) { back.set(want); corner(); }
        apply();
    }

    /** 最小化したタブは、じゃまにならない右下の角へ。はみ出す分は apply が戻す。 */
    private void corner() { Rect a = area(); want.offsetTo(a.width(), a.height()); }

    /** 画面の中に収める。キーボードが出ているあいだは、その上までよける。 */
    private void apply() {
        if (root == null) return;
        Rect a = area();
        if (small) {
            head.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.makeMeasureSpec(dp(HEAD), View.MeasureSpec.EXACTLY));
            lp.width = Math.min(a.width(), head.getMeasuredWidth() + dp(4)); lp.height = dp(HEAD + 2);
        } else {
            lp.width = Math.min(a.width(), want.width());
            lp.height = Math.min(Math.max(dp(130), a.height() - keyboard), Math.min(a.height(), want.height()));
            title.setVisibility(lp.width < dp(290) ? View.GONE : View.VISIBLE);
        }
        lp.x = Math.max(0, Math.min(want.left, a.width() - lp.width));
        lp.y = Math.max(0, Math.min(want.top, a.height() - keyboard - lp.height));
        wm.updateViewLayout(root, lp);
    }

    /** キーボードの高さ。窓より下の層にあっても分かるよう、画面全体と窓の両方から調べる。 */
    private void measureKeyboard() {
        if (root == null) return;
        int k = 0;
        if (!small && (lp.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0) {
            WindowInsets all = wm.getMaximumWindowMetrics().getWindowInsets(), mine = root.getRootWindowInsets();
            int screen = all.getInsets(WindowInsets.Type.ime()).bottom - all.getInsetsIgnoringVisibility(BARS).bottom;
            int over = mine == null ? 0 : mine.getInsets(WindowInsets.Type.ime()).bottom;
            boolean up = mine != null && mine.isVisible(WindowInsets.Type.ime());
            if (screen > 0) k = screen;
            else if (over > 0) k = area().height() - (lp.y + lp.height - over);
            else if (up) k = keyboard;   // よけ終わって重なりがなくなった
            if (k != keyboard) Log.i(IkaService.TAG, "keyboard " + k + " screen=" + screen + " over=" + over + " up=" + up);
        }
        if (k != keyboard) { keyboard = k; apply(); logPlaces(); }
    }

    private void focus(boolean on) {
        int f = on ? lp.flags & ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE : lp.flags | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        if (root == null || f == lp.flags) return;
        lp.flags = f;
        if (!on) { keyboard = 0; apply(); logPlaces(); } else wm.updateViewLayout(root, lp);
    }

    /** 帯だけの細長いタブにする／元に戻す。 */
    private void fold(boolean on) {
        small = on;
        if (on) { focus(false); back.set(want); corner(); } else want.set(back);
        fold.setText(on ? "□" : "━");
        fold.setContentDescription(on ? "広げる" : "最小化");
        title.setVisibility(View.VISIBLE);
        title.setPadding(dp(4), 0, dp(on ? 24 : 8), 0);
        for (View v : new View[]{status, again, web, grip}) v.setVisibility(on ? View.GONE : View.VISIBLE);
        apply();
        Log.i(IkaService.TAG, on ? "folded" : "unfolded");
        logPlaces();
    }

    // ---------- 組み立て ----------
    @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    private void build() {
        root = new Root(c);
        root.setOnApplyWindowInsetsListener((v, i) -> { ui.post(this::measureKeyboard); return i; });
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.CARD); bg.setCornerRadius(dp(20));
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(bg);
        box.setPadding(dp(2), 0, dp(2), dp(2));
        box.setClipToOutline(true);
        box.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(20)); }
        });

        head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        fold = label("━", 16); fold.setGravity(Gravity.CENTER); fold.setContentDescription("最小化");
        fold.setOnClickListener(v -> fold(!small));
        ika = new ImageView(c);
        ika.setImageResource(R.drawable.ika); ika.setContentDescription("いかちゃん：画面の文字を調べる");
        ika.setOnClickListener(v -> host.capture());
        title = label("ChatGPT", 15); title.setGravity(Gravity.CENTER_VERTICAL); title.setPadding(dp(4), 0, dp(8), 0); title.setMaxLines(1);
        status = new WaveText(c, 13, Ui.AQUA);
        again = label("↻", 20); again.setGravity(Gravity.CENTER); again.setContentDescription("いかちゃんを再起動");
        again.setOnClickListener(v -> host.restart());
        close = label("✕", 15); close.setGravity(Gravity.CENTER); close.setContentDescription("閉じる");
        close.setOnClickListener(v -> close());
        head.addView(fold, new LinearLayout.LayoutParams(dp(40), dp(HEAD)));
        head.addView(ika, new LinearLayout.LayoutParams(ikaSize(), ikaSize()));
        head.addView(title, new LinearLayout.LayoutParams(-2, dp(HEAD)));
        head.addView(status, new LinearLayout.LayoutParams(0, dp(HEAD), 1));
        head.addView(again, new LinearLayout.LayoutParams(dp(40), dp(HEAD)));
        head.addView(close, new LinearLayout.LayoutParams(dp(42), dp(HEAD)));
        for (View v : new View[]{fold, ika, title, status}) { Ui.noBackGesture(v); v.setOnTouchListener(new Drag(false)); }
        box.addView(head, new LinearLayout.LayoutParams(-1, dp(HEAD)));

        web = new WebView(c);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setWebViewClient(new Client());
        box.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(box, new FrameLayout.LayoutParams(-1, -1));

        grip = label("◢", 20);
        grip.setGravity(Gravity.BOTTOM | Gravity.RIGHT); grip.setPadding(0, 0, dp(3), 0); grip.setTextColor(0xFF12A5C9);
        grip.setContentDescription("ここを持ってサイズを変える");
        Ui.noBackGesture(grip);
        grip.setOnTouchListener(new Drag(true));
        root.addView(grip, new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.BOTTOM | Gravity.RIGHT));
        wm.addView(root, lp);
    }

    private final Runnable places = this::places;
    private void places() {
        if (root == null || !shown) return;
        int[] p = new int[2];
        View[] v = {fold, ika, title, grip, close, again, web}; String[] n = {"fold", "seat", "title", "grip", "close", "again", "page"};
        for (int i = 0; i < v.length; i++) {
            v[i].getLocationOnScreen(p);
            Log.i(IkaService.TAG, n[i] + " " + (p[0] + v[i].getWidth() / 2) + " " + (p[1] + v[i].getHeight() / 2));
        }
        Log.i(IkaService.TAG, "window " + lp.width + " " + lp.height + " bottom=" + (lp.y + lp.height));
        Log.i(IkaService.TAG, "composer " + (p[0] + web.getWidth() / 2) + " " + (p[1] + web.getHeight() - dp(44)));
    }
    private void logPlaces() { ui.removeCallbacks(places); ui.postDelayed(places, 700); }

    private TextView label(String t, int size) {
        TextView v = new TextView(c); v.setText(t); v.setTextSize(size); v.setTextColor(Ui.TEXT); return v;
    }

    private class Drag implements View.OnTouchListener {
        private final boolean resize;
        private float x, y; private int a, b; private boolean moved;
        Drag(boolean resize) { this.resize = resize; }
        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouch(View v, MotionEvent e) {
            int dx = Math.round(e.getRawX() - x), dy = Math.round(e.getRawY() - y);
            Rect r = area();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x = e.getRawX(); y = e.getRawY(); a = resize ? lp.width : lp.x; b = resize ? lp.height : lp.y; moved = false; return true;
                case MotionEvent.ACTION_MOVE:
                    if (!moved && Math.hypot(dx, dy) < dp(8)) return true;
                    moved = true;
                    if (resize) {
                        want.offsetTo(lp.x, lp.y);
                        want.right = want.left + Math.max(r.width() * Dest.MIN_W / 100, Math.min(r.width() - lp.x, a + dx));
                        want.bottom = want.top + Math.max(r.height() * Dest.MIN_H / 100, Math.min(r.height() - lp.y, b + dy));
                    } else want.offsetTo(Math.max(0, Math.min(r.width() - lp.width, a + dx)), Math.max(0, Math.min(r.height() - lp.height, b + dy)));
                    apply();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved) { if (!resize) v.performClick(); return true; }
                    if (resize) {
                        Dest.size(c, wide(), Math.round(want.width() * 100f / r.width()), Math.round(want.height() * 100f / r.height()));
                        Log.i(IkaService.TAG, "resized " + Dest.width(c, wide()) + " " + Dest.height(c, wide()));
                    }
                    logPlaces();
                    return true;
                default: return true;
            }
        }
    }

    private class Client extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            if (!r.isForMainFrame()) return false;
            Uri u = r.getUrl();
            String h = u.getHost() == null ? "" : u.getHost();
            if ("accounts.google.com".equals(h)) {
                Toast.makeText(c, "この窓からはログインできません。ログインなしで使ってね。画面が白くなったら、上の ↻ で再起動できます", Toast.LENGTH_LONG).show();
                return true;
            }
            if ("https".equals(u.getScheme()) && (is(h, "chatgpt.com") || is(h, "openai.com") || is(h, "appleid.apple.com") || is(h, "login.microsoftonline.com") || is(h, "login.live.com"))) return false;
            // 答えの中のリンクなどは、ふだんのブラウザに任せる
            if ("https".equals(u.getScheme()) && r.hasGesture()) {
                try { c.startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (ActivityNotFoundException e) { Log.w(IkaService.TAG, "no browser"); }
            }
            return true;
        }
        private boolean is(String h, String d) { return h.equals(d) || h.endsWith("." + d); }
        @Override public void onPageStarted(WebView v, String url, Bitmap i) { lost = false; }
        @Override public void onPageFinished(WebView v, String url) { Log.i(IkaService.TAG, "loaded " + Uri.parse(url).getHost()); }
        @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse e) { if (r.isForMainFrame()) Log.w(IkaService.TAG, "http " + e.getStatusCode()); }
        @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) { if (r.isForMainFrame()) { lost = true; Log.w(IkaService.TAG, "neterr " + e.getErrorCode()); } }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { Log.w(IkaService.TAG, "renderer gone"); boolean was = open; destroy(); if (was) host.closed(); return true; }
    }
}
