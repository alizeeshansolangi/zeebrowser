package com.zeebrowser.app.data

import android.content.Context
import android.content.SharedPreferences

class BrowserPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("zeebrowser_prefs", Context.MODE_PRIVATE)

    var searchEngine: SearchEngine
        get() = SearchEngine.fromName(prefs.getString(KEY_SEARCH_ENGINE, SearchEngine.GOOGLE.name))
        set(value) = prefs.edit().putString(KEY_SEARCH_ENGINE, value.name).apply()

    var adBlockEnabled: Boolean
        get() = prefs.getBoolean(KEY_AD_BLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_AD_BLOCK, value).apply()

    var darkWebPages: Boolean
        get() = prefs.getBoolean(KEY_DARK_WEB_PAGES, false)
        set(value) = prefs.edit().putBoolean(KEY_DARK_WEB_PAGES, value).apply()

    var defaultThreads: Int
        get() = prefs.getInt(KEY_DEFAULT_THREADS, 8).coerceIn(1, 16)
        set(value) = prefs.edit().putInt(KEY_DEFAULT_THREADS, value.coerceIn(1, 16)).apply()

    var blockPopups: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_POPUPS, true)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_POPUPS, value).apply()

    var doNotTrack: Boolean
        get() = prefs.getBoolean(KEY_DO_NOT_TRACK, true)
        set(value) = prefs.edit().putBoolean(KEY_DO_NOT_TRACK, value).apply()

    var clearIncognitoOnExit: Boolean
        get() = prefs.getBoolean(KEY_CLEAR_INCOGNITO, true)
        set(value) = prefs.edit().putBoolean(KEY_CLEAR_INCOGNITO, value).apply()

    var cleanLinksEnabled: Boolean
        get() = prefs.getBoolean(KEY_CLEAN_LINKS, true)
        set(value) = prefs.edit().putBoolean(KEY_CLEAN_LINKS, value).apply()

    var vaultLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_VAULT_LOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_VAULT_LOCK, value).apply()

    var dnsProvider: DnsProvider
        get() = DnsProvider.fromName(prefs.getString(KEY_DNS_PROVIDER, DnsProvider.SYSTEM.name))
        set(value) = prefs.edit().putString(KEY_DNS_PROVIDER, value.name).apply()

    var antiFingerprintEnabled: Boolean
        get() = prefs.getBoolean(KEY_ANTI_FINGERPRINT, true)
        set(value) = prefs.edit().putBoolean(KEY_ANTI_FINGERPRINT, value).apply()

    var bottomAddressBar: Boolean
        get() = prefs.getBoolean(KEY_BOTTOM_ADDRESS_BAR, false)
        set(value) = prefs.edit().putBoolean(KEY_BOTTOM_ADDRESS_BAR, value).apply()

    var autoHideBars: Boolean
        get() = prefs.getBoolean(KEY_AUTO_HIDE_BARS, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_HIDE_BARS, value).apply()

    var oledBlackEnabled: Boolean
        get() = prefs.getBoolean(KEY_OLED_BLACK, false)
        set(value) = prefs.edit().putBoolean(KEY_OLED_BLACK, value).apply()

    var accentTheme: AccentTheme
        get() = AccentTheme.fromName(prefs.getString(KEY_ACCENT_THEME, AccentTheme.AURORA_CYAN.name))
        set(value) = prefs.edit().putString(KEY_ACCENT_THEME, value.name).apply()

    var backgroundAudioEnabled: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND_AUDIO, false)
        set(value) = prefs.edit().putBoolean(KEY_BACKGROUND_AUDIO, value).apply()

    var videoGesturesEnabled: Boolean
        get() = prefs.getBoolean(KEY_VIDEO_GESTURES, true)
        set(value) = prefs.edit().putBoolean(KEY_VIDEO_GESTURES, value).apply()

    var hibernationMinutes: Int
        get() = prefs.getInt(KEY_HIBERNATION_MINUTES, 10)
        set(value) = prefs.edit().putInt(KEY_HIBERNATION_MINUTES, value).apply()

    var wifiOnlyDownloads: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY_DOWNLOADS, false)
        set(value) = prefs.edit().putBoolean(KEY_WIFI_ONLY_DOWNLOADS, value).apply()

    // v3.0.0 recommended-ON privacy, anti-app-nag, vault & bypass settings
    var stayInBrowserEnabled: Boolean
        get() = prefs.getBoolean(KEY_STAY_IN_BROWSER, true)
        set(value) = prefs.edit().putBoolean(KEY_STAY_IN_BROWSER, value).apply()

    var redirectGuardEnabled: Boolean
        get() = prefs.getBoolean(KEY_REDIRECT_GUARD, true)
        set(value) = prefs.edit().putBoolean(KEY_REDIRECT_GUARD, value).apply()

    var autoDetectAdultVault: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ADULT_VAULT, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_ADULT_VAULT, value).apply()

    var flagSecureEnabled: Boolean
        get() = prefs.getBoolean(KEY_FLAG_SECURE, true)
        set(value) = prefs.edit().putBoolean(KEY_FLAG_SECURE, value).apply()

    var autoWipeIncognitoOnScreenOff: Boolean
        get() = prefs.getBoolean(KEY_WIPE_ON_SCREEN_OFF, false)
        set(value) = prefs.edit().putBoolean(KEY_WIPE_ON_SCREEN_OFF, value).apply()

    var ghostModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_GHOST_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_GHOST_MODE, value).apply()

    var passwordAutoSaveOffer: Boolean
        get() = prefs.getBoolean(KEY_PASSWORD_AUTOSAVE, true)
        set(value) = prefs.edit().putBoolean(KEY_PASSWORD_AUTOSAVE, value).apply()

    var proxyHostPort: String
        get() = prefs.getString(KEY_PROXY_HOST_PORT, "127.0.0.1:8118") ?: "127.0.0.1:8118"
        set(value) = prefs.edit().putString(KEY_PROXY_HOST_PORT, value.trim()).apply()

    var proxyBypassHosts: String
        get() = prefs.getString(KEY_PROXY_BYPASS_HOSTS, "localhost,127.0.0.1") ?: "localhost,127.0.0.1"
        set(value) = prefs.edit().putString(KEY_PROXY_BYPASS_HOSTS, value.trim()).apply()

    var customBlocklistUrl: String
        get() = prefs.getString(KEY_CUSTOM_BLOCKLIST_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_BLOCKLIST_URL, value.trim()).apply()

    var allowedAppLaunchHosts: Set<String>
        get() = prefs.getStringSet(KEY_ALLOWED_APP_HOSTS, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_ALLOWED_APP_HOSTS, value.toSet()).apply()

    var burnMode: BurnMode
        get() = BurnMode.fromName(prefs.getString(KEY_BURN_MODE, BurnMode.ALL_TABS_AND_HISTORY.name))
        set(value) = prefs.edit().putString(KEY_BURN_MODE, value.name).apply()

    fun resetToFactoryDefaults() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_BURN_MODE = "burn_mode"
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_AD_BLOCK = "ad_block_enabled"
        private const val KEY_DARK_WEB_PAGES = "dark_web_pages"
        private const val KEY_DEFAULT_THREADS = "default_threads"
        private const val KEY_BLOCK_POPUPS = "block_popups"
        private const val KEY_DO_NOT_TRACK = "do_not_track"
        private const val KEY_CLEAR_INCOGNITO = "clear_incognito_on_exit"
        private const val KEY_CLEAN_LINKS = "clean_links_enabled"
        private const val KEY_VAULT_LOCK = "vault_lock_enabled"
        private const val KEY_DNS_PROVIDER = "dns_provider"
        private const val KEY_ANTI_FINGERPRINT = "anti_fingerprint_enabled"
        private const val KEY_BOTTOM_ADDRESS_BAR = "bottom_address_bar"
        private const val KEY_AUTO_HIDE_BARS = "auto_hide_bars"
        private const val KEY_OLED_BLACK = "oled_black_enabled"
        private const val KEY_ACCENT_THEME = "accent_theme"
        private const val KEY_BACKGROUND_AUDIO = "background_audio_enabled"
        private const val KEY_VIDEO_GESTURES = "video_gestures_enabled"
        private const val KEY_HIBERNATION_MINUTES = "hibernation_minutes"
        private const val KEY_WIFI_ONLY_DOWNLOADS = "wifi_only_downloads"
        private const val KEY_STAY_IN_BROWSER = "stay_in_browser_enabled"
        private const val KEY_REDIRECT_GUARD = "redirect_guard_enabled"
        private const val KEY_AUTO_ADULT_VAULT = "auto_detect_adult_vault"
        private const val KEY_FLAG_SECURE = "flag_secure_enabled"
        private const val KEY_WIPE_ON_SCREEN_OFF = "wipe_incognito_on_screen_off"
        private const val KEY_GHOST_MODE = "ghost_mode_enabled"
        private const val KEY_PASSWORD_AUTOSAVE = "password_autosave_offer"
        private const val KEY_PROXY_HOST_PORT = "proxy_host_port"
        private const val KEY_PROXY_BYPASS_HOSTS = "proxy_bypass_hosts"
        private const val KEY_CUSTOM_BLOCKLIST_URL = "custom_blocklist_url"
        private const val KEY_ALLOWED_APP_HOSTS = "allowed_app_launch_hosts"
    }
}
