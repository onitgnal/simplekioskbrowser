package com.example.kioskvandroid14;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import java.util.Locale;

final class ConfigStore {
    static final int DEFAULT_REFRESH_SECONDS = 60;
    static final String DESKTOP_USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/30.0.0.0 Safari/537.36";
    static final String LEGACY_GRAFANA_REFRESH = "5s";

    private static final String PREFS_NAME = "kiosk_config";
    private static final String KEY_URL = "url";
    private static final String KEY_REFRESH_SECONDS = "refresh_seconds";
    private static final String KEY_JAVASCRIPT = "javascript";
    private static final String KEY_DESKTOP = "desktop_user_agent";
    private static final String KEY_WAKE = "wake_lock";
    private static final String KEY_BOOT = "start_on_boot";
    private static final String KEY_BACK = "allow_back_navigation";
    private static final String KEY_DIAGNOSTICS = "diagnostics";

    private ConfigStore() {
    }

    static Config load(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Config config = new Config();
        config.url = prefs.getString(KEY_URL, "");
        config.refreshSeconds = sanitizeRefresh(prefs.getInt(KEY_REFRESH_SECONDS, DEFAULT_REFRESH_SECONDS));
        config.javascriptEnabled = prefs.getBoolean(KEY_JAVASCRIPT, true);
        config.desktopUserAgent = prefs.getBoolean(KEY_DESKTOP, false);
        config.keepAwake = prefs.getBoolean(KEY_WAKE, true);
        config.startOnBoot = prefs.getBoolean(KEY_BOOT, false);
        config.allowBackNavigation = prefs.getBoolean(KEY_BACK, false);
        config.diagnosticsEnabled = prefs.getBoolean(KEY_DIAGNOSTICS, false);
        return config;
    }

    static void save(Context context, Config config) {
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
        editor.putString(KEY_URL, normalizeUrl(config.url));
        editor.putInt(KEY_REFRESH_SECONDS, sanitizeRefresh(config.refreshSeconds));
        editor.putBoolean(KEY_JAVASCRIPT, config.javascriptEnabled);
        editor.putBoolean(KEY_DESKTOP, config.desktopUserAgent);
        editor.putBoolean(KEY_WAKE, config.keepAwake);
        editor.putBoolean(KEY_BOOT, config.startOnBoot);
        editor.putBoolean(KEY_BACK, config.allowBackNavigation);
        editor.putBoolean(KEY_DIAGNOSTICS, config.diagnosticsEnabled);
        editor.commit();
    }

    static String normalizeUrl(String value) {
        if (value == null) {
            return "";
        }

        String trimmed = value.trim();
        if (trimmed.length() == 0) {
            return "";
        }

        String lower = trimmed.toLowerCase(Locale.US);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return trimmed;
        }

        return "http://" + trimmed;
    }

    static String prepareLaunchUrl(Config config, int sdkInt) {
        if (config == null) {
            return "";
        }

        String normalizedUrl = config.getNormalizedUrl();
        if (sdkInt > 19 || normalizedUrl.length() == 0 || !looksLikeGrafanaUrl(normalizedUrl) || hasRefreshParameter(normalizedUrl)) {
            return normalizedUrl;
        }

        Uri uri = Uri.parse(normalizedUrl);
        return uri.buildUpon()
                .appendQueryParameter("refresh", LEGACY_GRAFANA_REFRESH)
                .build()
                .toString();
    }

    private static boolean looksLikeGrafanaUrl(String url) {
        String lower = url.toLowerCase(Locale.US);
        return lower.indexOf("grafana") >= 0
                || lower.indexOf("/d/") >= 0
                || lower.indexOf("/dashboard/") >= 0
                || lower.indexOf("/public-dashboards/") >= 0;
    }

    private static boolean hasRefreshParameter(String url) {
        String lower = url.toLowerCase(Locale.US);
        return lower.indexOf("?refresh=") >= 0 || lower.indexOf("&refresh=") >= 0;
    }

    private static int sanitizeRefresh(int value) {
        if (value < 0) {
            return 0;
        }
        if (value > 86400) {
            return 86400;
        }
        return value;
    }

    static final class Config {
        String url = "";
        int refreshSeconds = DEFAULT_REFRESH_SECONDS;
        boolean javascriptEnabled = true;
        boolean desktopUserAgent = false;
        boolean keepAwake = true;
        boolean startOnBoot = false;
        boolean allowBackNavigation = false;
        boolean diagnosticsEnabled = false;

        boolean hasUrl() {
            return getNormalizedUrl().length() > 0;
        }

        String getNormalizedUrl() {
            return normalizeUrl(url);
        }

        boolean sameAs(Config other) {
            if (other == null) {
                return false;
            }

            return getNormalizedUrl().equals(other.getNormalizedUrl())
                    && refreshSeconds == other.refreshSeconds
                    && javascriptEnabled == other.javascriptEnabled
                    && desktopUserAgent == other.desktopUserAgent
                    && keepAwake == other.keepAwake
                    && startOnBoot == other.startOnBoot
                    && allowBackNavigation == other.allowBackNavigation
                    && diagnosticsEnabled == other.diagnosticsEnabled;
        }
    }
}
