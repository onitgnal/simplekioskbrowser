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
    private static final long LEGACY_RENDER_PULSE_MS = 1000L;
    private static final int MENU_SETTINGS = Menu.FIRST;
    private static final int MENU_RELOAD = Menu.FIRST + 1;
    private static final int MENU_HOME = Menu.FIRST + 2;
    private static final int MENU_CLEAR_CACHE = Menu.FIRST + 3;
    private static final int MENU_EXIT = Menu.FIRST + 4;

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
    private final Runnable legacyRenderPulseRunnable = new Runnable() {
        @Override
        public void run() {
            if (!shouldUseLegacyCompatibilityMode() || webView == null) {
                return;
            }

            pulseLegacyWebView();
            handler.postDelayed(this, LEGACY_RENDER_PULSE_MS);
        }
    };

    private WebView webView;
    private ProgressBar progressBar;
    private TextView statusText;
    private View emptyState;
    private ConfigStore.Config config;
    private PowerManager.WakeLock wakeLock;
    private String defaultUserAgent;
    private String lastHomeUrl = "";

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
        cancelLegacyRenderPulse();
        pauseWebViewRuntime();
        releaseWakeLock();
    }

    @Override
    protected void onDestroy() {
        releaseWakeLock();
        cancelAutoReload();
        cancelLegacyRenderPulse();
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
            scheduleLegacyRenderPulse();
        }
    }

    private void bindViews() {
        webView = findViewById(R.id.web_view);
        progressBar = findViewById(R.id.progress_bar);
        statusText = findViewById(R.id.status_text);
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
        WebSettings settings = webView.getSettings();
        defaultUserAgent = Compat.getString(settings, "getUserAgentString");
        webView.setBackgroundColor(0xFF000000);
        applyBrowserPreferences(ConfigStore.load(this));

        webView.setWebViewClient(new BrowserClient());
        webView.setWebChromeClient(new BrowserChromeClient());
    }

    private void reloadConfiguration() {
        ConfigStore.Config latestConfig = ConfigStore.load(this);
        boolean shouldReload = config == null || !config.sameAs(latestConfig);

        config = latestConfig;
        applyBrowserPreferences(config);
        updateEmptyState();

        if (config.hasUrl()) {
            if (shouldReload || !config.getNormalizedUrl().equals(lastHomeUrl)) {
                webView.clearCache(true);
                loadConfiguredUrl(true);
            } else {
                resumeWebViewRuntime();
                scheduleLegacyRenderPulse();
                scheduleAutoReload(config.refreshSeconds);
            }
        } else {
            cancelAutoReload();
            cancelLegacyRenderPulse();
            lastHomeUrl = "";
            webView.loadUrl("about:blank");
            showStatus(getString(R.string.status_needs_setup), true);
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

        String homeUrl = config.getNormalizedUrl();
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
        cancelLegacyRenderPulse();
        webView.loadUrl(homeUrl);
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

    private boolean shouldUseLegacyCompatibilityMode() {
        return Compat.getSdkInt() <= 19
                && config != null
                && config.hasUrl()
                && config.javascriptEnabled;
    }

    private void scheduleLegacyRenderPulse() {
        cancelLegacyRenderPulse();
        if (!shouldUseLegacyCompatibilityMode()) {
            return;
        }
        handler.postDelayed(legacyRenderPulseRunnable, LEGACY_RENDER_PULSE_MS);
    }

    private void cancelLegacyRenderPulse() {
        handler.removeCallbacks(legacyRenderPulseRunnable);
    }

    private void pulseLegacyWebView() {
        webView.invalidate();
        injectLegacyCompatibilityScript();
    }

    private void injectLegacyCompatibilityScript() {
        if (webView == null) {
            return;
        }

        String url = webView.getUrl();
        if (url == null || url.length() == 0 || "about:blank".equals(url)) {
            return;
        }

        webView.loadUrl(
                "javascript:(function(){"
                        + "try{"
                        + "if(!window.__grafanaKioskCompat){"
                        + "window.__grafanaKioskCompat={};"
                        + "if(!window.requestAnimationFrame){"
                        + "window.requestAnimationFrame=function(cb){return window.setTimeout(function(){cb((new Date()).getTime());},16);};"
                        + "}"
                        + "if(!window.cancelAnimationFrame){"
                        + "window.cancelAnimationFrame=function(id){window.clearTimeout(id);};"
                        + "}"
                        + "window.__grafanaKioskCompat.pulse=function(){"
                        + "if(window.requestAnimationFrame){window.requestAnimationFrame(function(){});}"
                        + "if(window.dispatchEvent&&document.createEvent){"
                        + "var e=document.createEvent('HTMLEvents');"
                        + "e.initEvent('resize',true,false);"
                        + "window.dispatchEvent(e);"
                        + "}"
                        + "};"
                        + "}"
                        + "window.__grafanaKioskCompat.pulse();"
                        + "}catch(e){}"
                        + "})()");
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
            cancelLegacyRenderPulse();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            progressBar.setVisibility(View.GONE);
            updateEmptyState();
            resumeWebViewRuntime();
            injectLegacyCompatibilityScript();
            scheduleLegacyRenderPulse();
            showStatus(getString(R.string.status_ready), true);
            scheduleAutoReload(config != null ? config.refreshSeconds : 0);
        }

        @Override
        public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
            progressBar.setVisibility(View.GONE);
            cancelLegacyRenderPulse();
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
