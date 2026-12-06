package ru.kubiks.blockpuzzle;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/**
 * Обёртка: игра (assets/index.html) во весь экран внутри WebView
 * + мост "AppBridge": реклама, вибрация, оценка в RuStore, кнопка «Назад» и пауза.
 */
public class MainActivity extends Activity {

    private static final String GAME_URL = "file:///android_asset/index.html";
    private static final int BG = 0xFF141C52;

    private FrameLayout root;
    private WebView web;
    private Ads ads;
    private Vibrator vibrator;

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        web = new WebView(this);
        web.setBackgroundColor(BG);
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        // Не даём вырезу камеры перекрывать интерфейс игры
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l = 0, t = 0, r = 0, b = 0;
            if (Build.VERSION.SDK_INT >= 28) {
                DisplayCutout c = insets.getDisplayCutout();
                if (c != null) {
                    l = c.getSafeInsetLeft();
                    t = c.getSafeInsetTop();
                    r = c.getSafeInsetRight();
                    b = c.getSafeInsetBottom();
                }
            }
            v.setPadding(l, t, r, b);
            return insets;
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);           // сохранения (localStorage)
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(true);
        s.setTextZoom(100);                     // крупный шрифт в системе не ломает вёрстку
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setLongClickable(false);
        web.setOnLongClickListener(v -> true);
        web.setHapticFeedbackEnabled(false);

        web.setWebChromeClient(new WebChromeClient());
        // Отладка WebView через chrome://inspect — только в отладочной сборке
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true);
        }
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrl(request.getUrl().toString());
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(url); // Android 6
            }
        });

        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        ads = new Ads(this);
        web.addJavascriptInterface(new Bridge(), "AppBridge");
        web.loadUrl(GAME_URL);
        hideSystemUi();
    }

    /** Методы, доступные из игры как window.AppBridge.* */
    final class Bridge {
        @JavascriptInterface
        public boolean adsEnabled() {
            return ads != null && ads.isEnabled();
        }

        @JavascriptInterface
        public void showInterstitial() {
            runOnUiThread(() -> ads.showInterstitial(r ->
                    js("window.__adDone&&window.__adDone('full',false)")));
        }

        @JavascriptInterface
        public void showRewarded() {
            runOnUiThread(() -> ads.showRewarded(r ->
                    js("window.__adDone&&window.__adDone('rew'," + r + ")")));
        }

        @JavascriptInterface
        public void vibrate(int ms) {
            if (vibrator == null || !vibrator.hasVibrator()) return;
            long d = Math.max(1, Math.min(200, ms));
            try {
                if (Build.VERSION.SDK_INT >= 26) {
                    vibrator.vibrate(VibrationEffect.createOneShot(d, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vibrator.vibrate(d);
                }
            } catch (Exception ignored) {
            }
        }

        /** Открывает страницу игры в RuStore, чтобы игрок поставил оценку. */
        @JavascriptInterface
        public void rate() {
            runOnUiThread(() -> {
                String pkg = getPackageName();
                if (!open("rustore://apps.rustore.ru/app/" + pkg)) {
                    open("https://www.rustore.ru/catalog/app/" + pkg);
                }
            });
        }

        /** Событие для AppMetrica: name + JSON с параметрами. */
        @JavascriptInterface
        public void event(String name, String json) {
            Metrica.event(name, json);
        }

        /** Ошибка JavaScript в игре — уходит в отчёты AppMetrica. */
        @JavascriptInterface
        public void jsError(String msg, String stack) {
            Metrica.jsError(msg, stack);
        }

        @JavascriptInterface
        public void exit() {
            runOnUiThread(MainActivity.this::finish);
        }
    }

    /** Игра не уходит со своей страницы; ссылки (политика, соглашение, почта) открываются в браузере. */
    private boolean handleUrl(String url) {
        if (url == null || url.startsWith("file:///android_asset/")) return false;
        if (url.startsWith("https://") || url.startsWith("http://") || url.startsWith("mailto:")) open(url);
        return true;
    }

    private boolean open(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void js(String code) {
        if (web != null) web.evaluateJavascript(code, null);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (web == null) {
            super.onBackPressed();
            return;
        }
        web.evaluateJavascript("window.__appBack?window.__appBack():'exit'", value -> {
            if ("\"exit\"".equals(value)) finish();
        });
    }

    @Override
    protected void onPause() {
        js("window.__appPause&&window.__appPause(true)");
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
        js("window.__appPause&&window.__appPause(false)");
        hideSystemUi();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @Override
    protected void onDestroy() {
        if (ads != null) ads.destroy();
        if (web != null) {
            web.removeJavascriptInterface("AppBridge");
            root.removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    /** Полноэкранный режим: прячем статус-бар и навигацию (появляются по свайпу). */
    @SuppressWarnings("deprecation")
    private void hideSystemUi() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }
}
