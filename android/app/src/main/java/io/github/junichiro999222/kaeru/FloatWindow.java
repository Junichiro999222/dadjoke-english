package io.github.junichiro999222.kaeru;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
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
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** 動画の上に浮かぶChatGPTの窓。上の帯で移動、右下の角でサイズ変更。 */
class FloatWindow {
    private static final int BARS = WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout();
    private final Context c;
    private final WindowManager wm;
    private final WindowManager.LayoutParams lp;
    private Root root;
    private WebView web;
    private String question;

    /** 窓の外を触ったら、キーボードと戻るボタンを動画側に返す。 */
    private class Root extends FrameLayout {
        Root(Context c) { super(c); }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) { focus(false); return true; }
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) focus(true);
            return super.dispatchTouchEvent(e);
        }
        @Override public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getKeyCode() != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);
            if (e.getAction() == KeyEvent.ACTION_UP) { if (web != null && web.canGoBack()) web.goBack(); else focus(false); }
            return true;
        }
    }

    FloatWindow(Context service) {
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

    boolean isOpen() { return root != null; }
    void visible(boolean on) { if (root != null) root.setVisibility(on ? View.VISIBLE : View.INVISIBLE); }

    void open(String q, Uri url) {
        question = q;
        if (root == null) build();
        layout(true);
        visible(true);
        web.loadUrl(url.toString());
        Log.i(FrogService.TAG, "open float");
    }

    void close() {
        if (root == null) return;
        wm.removeView(root);
        root = null;
        if (web != null) { web.stopLoading(); web.destroy(); web = null; }
    }

    private int dp(float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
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
        lp.width = a.width() * Dest.width(c, wide) / 100;
        lp.height = a.height() * Dest.height(c, wide) / 100;
        if (reset) { lp.x = wide ? 0 : (a.width() - lp.width) / 2; lp.y = a.height() - lp.height; }
        keepInside(a);
        wm.updateViewLayout(root, lp);
    }
    private void keepInside(Rect a) {
        lp.x = Math.max(0, Math.min(lp.x, a.width() - lp.width));
        lp.y = Math.max(0, Math.min(lp.y, a.height() - lp.height));
    }

    private void focus(boolean on) {
        int f = on ? lp.flags & ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE : lp.flags | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        if (root == null || f == lp.flags) return;
        lp.flags = f;
        wm.updateViewLayout(root, lp);
    }

    @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    private void build() {
        root = new Root(c);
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

        LinearLayout head = new LinearLayout(c);
        TextView title = label("━  ChatGPT", 15);
        title.setGravity(Gravity.CENTER_VERTICAL); title.setPadding(dp(12), 0, 0, 0);
        title.setContentDescription("ここを持って動かす");
        Ui.noBackGesture(title);
        title.setOnTouchListener(new Drag(false));
        head.addView(title, new LinearLayout.LayoutParams(0, dp(42), 1));
        head.addView(tint(button("ブラウザで開く", v -> browser())), new LinearLayout.LayoutParams(-2, dp(42)));
        TextView x = button("✕", v -> close());
        x.setContentDescription("閉じる");
        head.addView(x, new LinearLayout.LayoutParams(dp(48), dp(42)));
        box.addView(head);

        web = new WebView(c);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setWebViewClient(new Client());
        box.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(box, new FrameLayout.LayoutParams(-1, -1));

        TextView grip = label("◢", 20);
        grip.setGravity(Gravity.BOTTOM | Gravity.RIGHT); grip.setPadding(0, 0, dp(3), 0); grip.setTextColor(0xFF12A5C9);
        grip.setContentDescription("ここを持ってサイズを変える");
        Ui.noBackGesture(grip);
        grip.setOnTouchListener(new Drag(true));
        root.addView(grip, new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.BOTTOM | Gravity.RIGHT));
        layoutBeforeAdd();
        wm.addView(root, lp);
        root.postDelayed(() -> { if (root != null) { log("title", title); log("grip", grip); log("close", x); log("page", web); } }, 600);
    }
    private void layoutBeforeAdd() { Rect a = area(); lp.width = a.width() * Dest.width(c, wide()) / 100; lp.height = a.height() * Dest.height(c, wide()) / 100; }

    private void log(String n, View v) {
        int[] p = new int[2]; v.getLocationOnScreen(p);
        Log.i(FrogService.TAG, n + " " + (p[0] + v.getWidth() / 2) + " " + (p[1] + v.getHeight() / 2));
    }
    private TextView label(String t, int size) {
        TextView v = new TextView(c); v.setText(t); v.setTextSize(size); v.setTextColor(Ui.TEXT); return v;
    }
    private TextView button(String t, View.OnClickListener l) {
        TextView v = label(t, 14); v.setGravity(Gravity.CENTER); v.setPadding(dp(10), 0, dp(10), 0); v.setOnClickListener(l); return v;
    }

    private TextView tint(TextView v) { v.setTextColor(Ui.AQUA); return v; }

    private void browser() {
        String q = question;
        close();
        c.startActivity(new Intent(c, AskActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK).putExtra("q", q).putExtra("dest", Dest.WEB));
    }

    private class Drag implements View.OnTouchListener {
        private final boolean resize;
        private float x, y; private int a, b;
        Drag(boolean resize) { this.resize = resize; }
        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouch(View v, MotionEvent e) {
            int dx = Math.round(e.getRawX() - x), dy = Math.round(e.getRawY() - y);
            Rect r = area();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x = e.getRawX(); y = e.getRawY(); a = resize ? lp.width : lp.x; b = resize ? lp.height : lp.y; return true;
                case MotionEvent.ACTION_MOVE:
                    if (resize) {
                        lp.width = Math.max(r.width() * Dest.MIN_W / 100, Math.min(r.width() - lp.x, a + dx));
                        lp.height = Math.max(r.height() * Dest.MIN_H / 100, Math.min(r.height() - lp.y, b + dy));
                    } else { lp.x = a + dx; lp.y = b + dy; keepInside(r); }
                    wm.updateViewLayout(root, lp);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (resize) {
                        Dest.size(c, wide(), Math.round(lp.width * 100f / r.width()), Math.round(lp.height * 100f / r.height()));
                        Log.i(FrogService.TAG, "resized " + Dest.width(c, wide()) + " " + Dest.height(c, wide()));
                    }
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
                Toast.makeText(c, "Googleログインはこの窓では使えません。メールでログインするか「ブラウザで開く」を使ってね", Toast.LENGTH_LONG).show();
                return true;
            }
            if ("https".equals(u.getScheme()) && (is(h, "chatgpt.com") || is(h, "openai.com") || is(h, "appleid.apple.com") || is(h, "login.microsoftonline.com") || is(h, "login.live.com"))) return false;
            // 答えの中のリンクなどは、ふだんのブラウザに任せる
            if ("https".equals(u.getScheme()) && r.hasGesture()) {
                try { c.startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (ActivityNotFoundException e) { Log.w(FrogService.TAG, "no browser"); }
            }
            return true;
        }
        private boolean is(String h, String d) { return h.equals(d) || h.endsWith("." + d); }
        @Override public void onPageFinished(WebView v, String url) { Log.i(FrogService.TAG, "loaded " + Uri.parse(url).getHost()); }
        @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse e) { if (r.isForMainFrame()) Log.w(FrogService.TAG, "http " + e.getStatusCode()); }
        @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) { if (r.isForMainFrame()) Log.w(FrogService.TAG, "neterr " + e.getErrorCode()); }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { close(); return true; }
    }
}
