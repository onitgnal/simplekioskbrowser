package com.example.kioskvandroid14;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

public class MainActivity extends Activity {
    private static final long LEGACY_DIAGNOSTIC_INTERVAL_MS = 10000L;
    private static final int MENU_SETTINGS = Menu.FIRST;
    private static final int MENU_RELOAD = Menu.FIRST + 1;
    private static final int MENU_HOME = Menu.FIRST + 2;
    private static final int MENU_CLEAR_CACHE = Menu.FIRST + 3;
    private static final int MENU_EXIT = Menu.FIRST + 4;
    private static final int MAX_DEBUG_LINES = 8;

    private final Handler handler = new Handler();
    private final Runnable hideStatusRunnable = new Runnable() {
        @Override
        public void run() {
            if (statusText != null) {
                statusText.setVisibility(View.GONE);
            }
        }
    };
    private final Runnable autoReloadRunnable = new Runnable() {
        @Override
        public void run() {
            if (config == null || !config.hasUrl()) {
                return;
            }

            showStatus(getString(R.string.status_loading), false);
            if (webView.getUrl() == null || webView.getUrl().length() == 0) {
                loadConfiguredUrl(true);
                return;
            }
            webView.reload();
        }
    };
    private final Runnable legacyDiagnosticRunnable = new Runnable() {
        @Override
        public void run() {
            if (!shouldRunLegacyDiagnostics()) {
                return;
            }

            injectLegacyProbeScript();
            handler.postDelayed(this, LEGACY_DIAGNOSTIC_INTERVAL_MS);
        }
    };

    private WebView webView;
    private ProgressBar progressBar;
    private TextView statusText;
    private TextView debugText;
    private View emptyState;
    private ConfigStore.Config config;
    private PowerManager.WakeLock wakeLock;
    private String defaultUserAgent;
    private String lastHomeUrl = "";
    private final String[] debugLines = new String[MAX_DEBUG_LINES];
    private int debugLineCount;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);

        bindViews();
        initializeBrowser();
        bindButtons();
        renderDebugOverlay();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumeWebViewRuntime();
        reloadConfiguration();
        acquireWakeLockIfNeeded();
    }

    @Override
    protected void onPause() {
        super.onPause();
        cancelAutoReload();
        cancelLegacyDiagnostics();
        pauseWebViewRuntime();
        releaseWakeLock();
    }

    @Override
    protected void onDestroy() {
        releaseWakeLock();
        cancelAutoReload();
        cancelLegacyDiagnostics();
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
        }
        super.onDestroy();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_SETTINGS, 0, R.string.menu_settings);
        menu.add(0, MENU_RELOAD, 1, R.string.menu_reload);
        menu.add(0, MENU_HOME, 2, R.string.menu_home);
        menu.add(0, MENU_CLEAR_CACHE, 3, R.string.menu_clear_cache);
        menu.add(0, MENU_EXIT, 4, R.string.menu_exit);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case MENU_SETTINGS:
                openSettings();
                return true;
            case MENU_RELOAD:
                if (config != null && config.hasUrl()) {
                    webView.reload();
                } else {
                    openSettings();
                }
                return true;
            case MENU_HOME:
                loadConfiguredUrl(true);
                return true;
            case MENU_CLEAR_CACHE:
                webView.clearCache(true);
                showStatus(getString(R.string.status_cache_cleared), true);
                return true;
            case MENU_EXIT:
                finish();
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && config != null && config.hasUrl()) {
            if (config.allowBackNavigation && webView.canGoBack()) {
                webView.goBack();
            } else {
                showStatus(getString(R.string.status_return_home), true);
                loadConfiguredUrl(true);
            }
            return true;
        }

        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            resumeWebViewRuntime();
        }
    }

    private void bindViews() {
        webView = findViewById(R.id.web_view);
        progressBar = findViewById(R.id.progress_bar);
        statusText = findViewById(R.id.status_text);
        debugText = findViewById(R.id.debug_text);
        emptyState = findViewById(R.id.empty_state);
    }

    private void bindButtons() {
        Button settingsButton = findViewById(R.id.settings_button);
        Button reloadButton = findViewById(R.id.reload_button);
        Button openSettingsButton = findViewById(R.id.open_settings_button);
        Button emptyReloadButton = findViewById(R.id.empty_reload_button);

        settingsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                openSettings();
            }
        });

        reloadButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (config != null && config.hasUrl()) {
                    webView.reload();
                } else {
                    openSettings();
                }
            }
        });

        openSettingsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                openSettings();
            }
        });

        emptyReloadButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                loadConfiguredUrl(true);
            }
        });
    }

    private void initializeBrowser() {
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                && Compat.getSdkInt() >= 19) {
            Compat.enableWebContentsDebuggingIfSupported(true);
        }

        WebSettings settings = webView.getSettings();
        defaultUserAgent = Compat.getString(settings, "getUserAgentString");
        webView.setBackgroundColor(0xFF000000);
        applyBrowserPreferences(ConfigStore.load(this));
        Compat.setDefaultLayerIfSupported(webView);

        webView.setWebViewClient(new BrowserClient());
        webView.setWebChromeClient(new BrowserChromeClient());
    }

    private void reloadConfiguration() {
        ConfigStore.Config latestConfig = ConfigStore.load(this);
        boolean shouldReload = config == null || !config.sameAs(latestConfig);

        config = latestConfig;
        applyBrowserPreferences(config);
        Compat.setDefaultLayerIfSupported(webView);
        updateEmptyState();

        if (config.hasUrl()) {
            String preparedUrl = getPreparedHomeUrl();
            if (shouldReload || !preparedUrl.equals(lastHomeUrl)) {
                webView.clearCache(true);
                loadConfiguredUrl(true);
            } else {
                resumeWebViewRuntime();
                scheduleLegacyDiagnostics();
                scheduleAutoReload(config.refreshSeconds);
            }
            renderDebugOverlay();
        } else {
            cancelAutoReload();
            cancelLegacyDiagnostics();
            lastHomeUrl = "";
            webView.loadUrl("about:blank");
            showStatus(getString(R.string.status_needs_setup), true);
            renderDebugOverlay();
        }
    }

    private void applyBrowserPreferences(ConfigStore.Config currentConfig) {
        WebSettings settings = webView.getSettings();

        settings.setJavaScriptEnabled(currentConfig.javascriptEnabled);
        Compat.callBoolean(settings, "setJavaScriptCanOpenWindowsAutomatically", currentConfig.javascriptEnabled);
        Compat.callBoolean(settings, "setLoadsImagesAutomatically", true);
        Compat.callBoolean(settings, "setSupportZoom", true);
        Compat.callBoolean(settings, "setBuiltInZoomControls", true);
        Compat.callBoolean(settings, "setUseWideViewPort", true);
        Compat.callBoolean(settings, "setLoadWithOverviewMode", true);
        Compat.callBoolean(settings, "setDomStorageEnabled", true);
        Compat.callBoolean(settings, "setDatabaseEnabled", true);
        Compat.callBoolean(settings, "setAppCacheEnabled", false);
        Compat.callInt(settings, "setCacheMode", WebSettings.LOAD_NO_CACHE);

        if (currentConfig.desktopUserAgent) {
            Compat.callString(settings, "setUserAgentString", ConfigStore.DESKTOP_USER_AGENT);
        } else if (defaultUserAgent != null && defaultUserAgent.length() > 0) {
            Compat.callString(settings, "setUserAgentString", defaultUserAgent);
        }
    }

    private void loadConfiguredUrl(boolean forceHome) {
        if (config == null || !config.hasUrl()) {
            updateEmptyState();
            showStatus(getString(R.string.status_needs_setup), true);
            return;
        }

        String homeUrl = getPreparedHomeUrl();
        if (!forceHome && homeUrl.equals(webView.getUrl())) {
            webView.reload();
            return;
        }

        lastHomeUrl = homeUrl;
        progressBar.setProgress(0);
        progressBar.setVisibility(View.VISIBLE);
        showStatus(getString(R.string.status_loading), false);
        emptyState.setVisibility(View.GONE);
        resumeWebViewRuntime();
        webView.loadUrl(homeUrl);
    }

    private String getPreparedHomeUrl() {
        return ConfigStore.prepareLaunchUrl(config, Compat.getSdkInt());
    }

    private void updateEmptyState() {
        if (config == null || !config.hasUrl()) {
            emptyState.setVisibility(View.VISIBLE);
        } else {
            emptyState.setVisibility(View.GONE);
        }
    }

    private void showStatus(String message, boolean autoHide) {
        handler.removeCallbacks(hideStatusRunnable);
        statusText.setText(message);
        statusText.setVisibility(View.VISIBLE);
        if (autoHide) {
            handler.postDelayed(hideStatusRunnable, 3500);
        }
    }

    private boolean shouldRunLegacyDiagnostics() {
        return config != null
                && config.diagnosticsEnabled
                && Compat.getSdkInt() <= 19
                && webView != null
                && webView.getUrl() != null && webView.getUrl().length() > 0
                && !"about:blank".equals(webView.getUrl());
    }

    private void scheduleLegacyDiagnostics() {
        cancelLegacyDiagnostics();
        if (!shouldRunLegacyDiagnostics()) {
            return;
        }
        handler.postDelayed(legacyDiagnosticRunnable, LEGACY_DIAGNOSTIC_INTERVAL_MS);
    }

    private void cancelLegacyDiagnostics() {
        handler.removeCallbacks(legacyDiagnosticRunnable);
    }

    private void appendDebugLine(String line) {
        if (line == null) {
            return;
        }

        String trimmed = line.trim();
        if (trimmed.length() == 0) {
            return;
        }

        if (debugLineCount < MAX_DEBUG_LINES) {
            debugLines[debugLineCount] = trimmed;
            debugLineCount++;
        } else {
            for (int i = 1; i < MAX_DEBUG_LINES; i++) {
                debugLines[i - 1] = debugLines[i];
            }
            debugLines[MAX_DEBUG_LINES - 1] = trimmed;
        }

        renderDebugOverlay();
    }

    private void renderDebugOverlay() {
        if (config == null || !config.diagnosticsEnabled) {
            debugText.setVisibility(View.GONE);
            return;
        }

        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < debugLineCount; i++) {
            if (debugLines[i] == null) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(debugLines[i]);
        }

        if (builder.length() == 0) {
            builder.append("No console diagnostics yet.");
        }

        debugText.setText(builder.toString());
        debugText.setVisibility(View.VISIBLE);
    }

    private void injectLegacyVisibilityShim() {
        if (Compat.getSdkInt() > 19 || webView == null || !config.hasUrl() || !config.javascriptEnabled) {
            return;
        }

        webView.loadUrl(
                "javascript:(function(){"
                        + "try{"
                        + "if(!window.__kioskVisibilityShim){"
                        + "window.__kioskVisibilityShim=true;"
                        + "if(window.Object&&Object.defineProperty){"
                        + "try{Object.defineProperty(document,'hidden',{get:function(){return false;}});}catch(e){}"
                        + "try{Object.defineProperty(document,'webkitHidden',{get:function(){return false;}});}catch(e){}"
                        + "try{Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';}});}catch(e){}"
                        + "try{Object.defineProperty(document,'webkitVisibilityState',{get:function(){return 'visible';}});}catch(e){}"
                        + "}"
                        + "document.hidden=false;"
                        + "document.webkitHidden=false;"
                        + "document.visibilityState='visible';"
                        + "document.webkitVisibilityState='visible';"
                        + "}"
                        + "if(document.createEvent){"
                        + "var e=document.createEvent('HTMLEvents');"
                        + "e.initEvent('visibilitychange',true,false);"
                        + "document.dispatchEvent(e);"
                        + "}"
                        + "if(window.dispatchEvent&&document.createEvent){"
                        + "var e2=document.createEvent('HTMLEvents');"
                        + "e2.initEvent('pageshow',true,false);"
                        + "window.dispatchEvent(e2);"
                        + "}"
                        + "if(window.focus){window.focus();}"
                        + "console.log('KIOSK_VIS hidden=' + document.hidden + ' vis=' + document.visibilityState);"
                        + "}catch(ex){console.log('KIOSK_VIS_ERR ' + ex);}"
                        + "})()");
    }

    private void injectLegacyProbeScript() {
        if (config == null || !config.diagnosticsEnabled) {
            return;
        }

        if (webView == null || webView.getUrl() == null || webView.getUrl().length() == 0 || "about:blank".equals(webView.getUrl())) {
            return;
        }

        webView.loadUrl(
                "javascript:(function(){"
                        + "try{"
                        + "if(!window.__kioskErrorHook){"
                        + "window.__kioskErrorHook=true;"
                        + "var oldOnError=window.onerror;"
                        + "window.onerror=function(msg,src,line,col,err){"
                        + "console.log('KIOSK_JSERR ' + msg + ' @' + src + ':' + line + ':' + col);"
                        + "if(oldOnError){return oldOnError.apply(this,arguments);}"
                        + "return false;"
                        + "};"
                        + "}"
                        + "console.log('KIOSK_PROBE ua=' + navigator.userAgent);"
                        + "console.log('KIOSK_PROBE ws=' + (!!window.WebSocket) + ' es=' + (!!window.EventSource) + ' fetch=' + (!!window.fetch) + ' promise=' + (!!window.Promise) + ' raf=' + (!!window.requestAnimationFrame) + ' hidden=' + document.hidden + ' vis=' + document.visibilityState + ' href=' + location.href);"
                        + "}catch(ex){console.log('KIOSK_PROBE_ERR ' + ex);}"
                        + "})()");
    }

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    private void scheduleAutoReload(int seconds) {
        cancelAutoReload();
        if (seconds <= 0 || config == null || !config.hasUrl()) {
            return;
        }
        handler.postDelayed(autoReloadRunnable, seconds * 1000L);
    }

    private void cancelAutoReload() {
        handler.removeCallbacks(autoReloadRunnable);
    }

    private void resumeWebViewRuntime() {
        if (webView == null) {
            return;
        }

        webView.resumeTimers();
        Compat.callNoArgs(webView, "onResume");
    }

    private void pauseWebViewRuntime() {
        if (webView == null) {
            return;
        }

        Compat.callNoArgs(webView, "onPause");
        webView.pauseTimers();
    }

    private void acquireWakeLockIfNeeded() {
        releaseWakeLock();
        if (config == null || !config.keepAwake) {
            return;
        }

        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        if (powerManager == null) {
            return;
        }

        wakeLock = powerManager.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "GrafanaKioskLegacy");
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire();
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        wakeLock = null;
    }

    private final class BrowserClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            if (url == null || url.length() == 0) {
                return false;
            }

            view.loadUrl(url);
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            progressBar.setVisibility(View.VISIBLE);
            showStatus(getString(R.string.status_loading), false);
            cancelAutoReload();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            progressBar.setVisibility(View.GONE);
            updateEmptyState();
            resumeWebViewRuntime();
            injectLegacyVisibilityShim();
            injectLegacyProbeScript();
            scheduleLegacyDiagnostics();
            showStatus(getString(R.string.status_ready), true);
            scheduleAutoReload(config != null ? config.refreshSeconds : 0);
        }

        @Override
        public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
            progressBar.setVisibility(View.GONE);
            cancelLegacyDiagnostics();
            int retryDelay = ConfigStore.DEFAULT_REFRESH_SECONDS;
            if (config != null && config.refreshSeconds > 0) {
                retryDelay = config.refreshSeconds;
            }
            showStatus("Load failed. Retrying in " + retryDelay + "s.", false);
            scheduleAutoReload(retryDelay);
        }
    }

    private final class BrowserChromeClient extends WebChromeClient {
        @Override
        public void onConsoleMessage(String message, int lineNumber, String sourceID) {
            if (config != null && config.diagnosticsEnabled) {
                appendDebugLine(message);
            }
            super.onConsoleMessage(message, lineNumber, sourceID);
        }

        @Override
        public void onProgressChanged(WebView view, int newProgress) {
            progressBar.setProgress(newProgress);
            if (newProgress >= 100) {
                progressBar.setVisibility(View.GONE);
            } else {
                progressBar.setVisibility(View.VISIBLE);
            }
        }
    }
}
