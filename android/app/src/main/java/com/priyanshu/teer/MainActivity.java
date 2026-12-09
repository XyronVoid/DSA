package com.priyanshu.teer;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import androidx.webkit.WebViewAssetLoader;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.regex.Pattern;

/**
 * The whole app is one WebView showing the game that is packed into the APK's assets.
 * Nothing is loaded from the network: the app does not even hold the internet permission.
 */
public class MainActivity extends Activity {
    /** A reserved domain that never resolves; requests to it are answered from the assets. */
    private static final String HOST = WebViewAssetLoader.DEFAULT_DOMAIN;
    private static final String HOME = "https://" + HOST + "/index.html";
    private static final Pattern HEX_COLOUR = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final int BG = 0xFF0B0B0F;

    private FrameLayout root;
    private WebView web;
    private WebViewAssetLoader assets;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        assets = new WebViewAssetLoader.Builder()
                .addPathHandler("/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener(this::fitInsideBars);
        setContentView(root);
        startWeb();

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
    }

    /** Android 15+ draws apps under the status and navigation bars; the game is kept clear of both. */
    private WindowInsets fitInsideBars(View v, WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets bars =
                    insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        }
        return legacyInsets(v, insets);
    }

    @SuppressWarnings("deprecation")
    private WindowInsets legacyInsets(View v, WindowInsets insets) {
        v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
        return insets.consumeSystemWindowInsets();
    }

    private void startWeb() {
        try {
            web = new WebView(this);
        } catch (RuntimeException e) {
            // Thrown while the system WebView is missing or in the middle of an update.
            showNoWebView();
            return;
        }
        WebView.setWebContentsDebuggingEnabled((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setSupportMultipleWindows(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        // The layout is designed in px; the phone's font-size setting must not stretch it.
        s.setTextZoom(100);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        web.setBackgroundColor(BG);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setHapticFeedbackEnabled(false);
        // No text-selection or context menus over a game board.
        web.setOnLongClickListener(v -> true);
        web.addJavascriptInterface(new Bridge(), "TeerNative");
        web.setWebViewClient(new Client());

        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web.loadUrl(HOME);
    }

    private void showNoWebView() {
        TextView msg = new TextView(this);
        msg.setText("Arrowlight needs Android System WebView. Please update it from the Play Store, then open the game again.");
        msg.setTextColor(0xFFF2EFE6);
        msg.setTextSize(16);
        msg.setGravity(Gravity.CENTER);
        int pad = Math.round(32 * getResources().getDisplayMetrics().density);
        msg.setPadding(pad, pad, pad, pad);
        root.addView(msg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private final class Client extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (!HOST.equals(uri.getHost())) {
                // Only the game's own files are ever served.
                return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked",
                        Collections.<String, String>emptyMap(), new ByteArrayInputStream(new byte[0]));
            }
            String path = uri.getPath();
            if (path == null || path.isEmpty() || "/".equals(path)) uri = Uri.parse(HOME);
            return assets.shouldInterceptRequest(uri);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return leavesApp(request.getUrl());
        }

        // Android 6 only knows this older form.
        @SuppressWarnings("deprecation")
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return leavesApp(Uri.parse(url));
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // The system killed the page's process (low memory). Start a new one instead of crashing.
            if (view == web) {
                root.removeView(web);
                web.destroy();
                web = null;
                startWeb();
            }
            return true;
        }
    }

    /** Decides what a link does. True means the WebView must not follow it itself. */
    private boolean leavesApp(Uri uri) {
        if (HOST.equals(uri.getHost())) {
            // A link back to the game (from the privacy page) returns to the game that is already
            // in the history instead of stacking a second copy of it on top.
            String path = uri.getPath();
            boolean home = path == null || path.isEmpty() || "/".equals(path) || "/index.html".equals(path);
            if (home && web != null && web.canGoBack()) {
                web.goBack();
                return true;
            }
            return false;
        }
        // Anything outside the game opens in the phone's browser.
        String scheme = uri.getScheme();
        if ("https".equals(scheme) || "http".equals(scheme) || "mailto".equals(scheme)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (ActivityNotFoundException ignored) {
                // No browser installed: the link simply does nothing.
            }
        }
        return true;
    }

    /** What the page may ask of the app. Only the game's own bundled code can reach this. */
    private final class Bridge {
        @JavascriptInterface
        public void theme(String bg, boolean light) {
            if (bg == null || !HEX_COLOUR.matcher(bg).matches()) return;
            final int colour = Color.parseColor(bg);
            runOnUiThread(() -> paintBars(colour, light));
        }

        /** The player's choice for the daily reminder. Android 13+ is asked for permission once. */
        @JavascriptInterface
        public void reminders(boolean on) {
            runOnUiThread(() -> {
                Reminders.set(MainActivity.this, on);
                if (on && Build.VERSION.SDK_INT >= 33 && !Reminders.allowed(MainActivity.this) && Reminders.shouldAsk(MainActivity.this)) {
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
                }
            });
        }
    }

    /** Matches the status and navigation bars to the game's current theme. */
    @SuppressWarnings("deprecation")
    private void paintBars(int colour, boolean light) {
        root.setBackgroundColor(colour);
        if (web != null) web.setBackgroundColor(colour);
        getWindow().setStatusBarColor(colour);
        getWindow().setNavigationBarColor(colour);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(light ? mask : 0, mask);
            }
        } else {
            View decor = getWindow().getDecorView();
            int flags = decor.getSystemUiVisibility();
            int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
            decor.setSystemUiVisibility(light ? flags | mask : flags & ~mask);
        }
    }

    /** Back walks the game's screens first and only leaves the app from the home screen. */
    private void goBack() {
        if (web != null && web.canGoBack()) web.goBack();
        else finish();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        goBack();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Reminders.noteOpened(this);
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            root.removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
