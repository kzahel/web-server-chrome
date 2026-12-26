package app.ok200.android.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.core.content.edit
import app.ok200.android.R

const val PREFS_NAME = "ok200_prefs"
internal const val DEFAULT_CORS_ENABLED = false

/**
 * Centralized settings backed by SharedPreferences.
 * All keys use the same prefs file as before for backward compatibility.
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // --- Server settings (existing) ---

    var port: Int
        get() = prefs.safeInt(KEY_PORT, 8080).takeIf { it in 1..65_535 } ?: 8080
        set(value) = prefs.edit { putInt(KEY_PORT, value) }

    var rootUri: String?
        get() = prefs.safeString(KEY_ROOT_URI, null)
        set(value) = prefs.edit { putString(KEY_ROOT_URI, value) }

    var rootDisplayName: String?
        get() = prefs.safeString(KEY_ROOT_DISPLAY, null)
        set(value) = prefs.edit { putString(KEY_ROOT_DISPLAY, value) }

    var allFilesAccess: Boolean
        get() = prefs.safeBoolean(KEY_ALL_FILES_ACCESS, false)
        set(value) = prefs.edit { putBoolean(KEY_ALL_FILES_ACCESS, value) }

    var lanEnabled: Boolean
        get() = prefs.safeBoolean(KEY_LAN_ENABLED, true)
        set(value) = prefs.edit { putBoolean(KEY_LAN_ENABLED, value) }

    var directoryListing: Boolean
        get() = prefs.safeBoolean(KEY_DIRECTORY_LISTING, true)
        set(value) = prefs.edit { putBoolean(KEY_DIRECTORY_LISTING, value) }

    var corsEnabled: Boolean
        get() = prefs.safeBoolean(KEY_CORS_ENABLED, DEFAULT_CORS_ENABLED)
        set(value) = prefs.edit { putBoolean(KEY_CORS_ENABLED, value) }

    var spaEnabled: Boolean
        get() = prefs.safeBoolean(KEY_SPA_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_SPA_ENABLED, value) }

    /** True only while a reliable foreground-service run is requested or active. */
    var desiredRunning: Boolean
        get() = prefs.safeBoolean(KEY_DESIRED_RUNNING, false)
        set(value) = prefs.edit { putBoolean(KEY_DESIRED_RUNNING, value) }

    // --- Lifecycle and power management settings ---

    /**
     * What should happen after the application leaves the foreground.
     * Default BACKGROUND keeps casual serving lightweight; reliable unattended
     * serving remains an explicit foreground-service choice.
     */
    var lifetimeMode: ServerLifetimeMode
        get() = ServerLifetimeMode.fromString(
            prefs.safeString(KEY_LIFETIME_MODE, ServerLifetimeMode.BACKGROUND.key)
                ?: ServerLifetimeMode.BACKGROUND.key
        )
        set(value) = prefs.edit { putString(KEY_LIFETIME_MODE, value.key) }

    /** A reliable run was blocked or stopped because its notification was unavailable. */
    var reliableNotificationBlockedNotice: Boolean
        get() = prefs.safeBoolean(KEY_RELIABLE_NOTIFICATION_BLOCKED_NOTICE, false)
        set(value) = prefs.edit { putBoolean(KEY_RELIABLE_NOTIFICATION_BLOCKED_NOTICE, value) }

    /**
     * How aggressively to keep the device awake while serving.
     * Default NONE — screen-off availability is an explicit opt-in.
     */
    var wakeLockMode: WakeLockMode
        get() = WakeLockMode.fromString(
            prefs.safeString(KEY_WAKE_LOCK_MODE, WakeLockMode.DEFAULT.key) ?: WakeLockMode.DEFAULT.key
        )
        set(value) = prefs.edit { putString(KEY_WAKE_LOCK_MODE, value.key) }

    /**
     * Whether to auto-start the server on device boot.
     * Default OFF — user must opt in.
     */
    var startOnBoot: Boolean
        get() = prefs.safeBoolean(KEY_START_ON_BOOT, false)
        set(value) = prefs.edit { putBoolean(KEY_START_ON_BOOT, value) }

    /**
     * Whether to stop the server when battery drops below threshold.
     * Default OFF.
     */
    var shutdownOnLowBattery: Boolean
        get() = prefs.safeBoolean(KEY_SHUTDOWN_ON_LOW_BATTERY, false)
        set(value) = prefs.edit { putBoolean(KEY_SHUTDOWN_ON_LOW_BATTERY, value) }

    /**
     * Battery percentage threshold for shutdown (5-50%).
     * Default 15%.
     */
    var shutdownBatteryThreshold: Int
        get() = prefs.safeInt(KEY_SHUTDOWN_BATTERY_THRESHOLD, 15).coerceIn(5, 50)
        set(value) = prefs.edit { putInt(KEY_SHUTDOWN_BATTERY_THRESHOLD, value.coerceIn(5, 50)) }

    companion object {
        // Existing keys (unchanged for backward compatibility)
        const val KEY_PORT = "port"
        const val KEY_ROOT_URI = "root_uri"
        const val KEY_ROOT_DISPLAY = "root_display"
        const val KEY_ALL_FILES_ACCESS = "all_files_access"
        private const val KEY_LAN_ENABLED = "lan_enabled"
        private const val KEY_DIRECTORY_LISTING = "directory_listing"
        private const val KEY_CORS_ENABLED = "cors_enabled"
        private const val KEY_SPA_ENABLED = "spa_enabled"
        private const val KEY_DESIRED_RUNNING = "desired_running"

        // Lifecycle and power management keys
        private const val KEY_LIFETIME_MODE = "lifetime_mode"
        private const val KEY_RELIABLE_NOTIFICATION_BLOCKED_NOTICE = "reliable_notification_blocked_notice"
        private const val KEY_WAKE_LOCK_MODE = "wake_lock_mode"
        private const val KEY_START_ON_BOOT = "start_on_boot"
        private const val KEY_SHUTDOWN_ON_LOW_BATTERY = "shutdown_on_low_battery"
        private const val KEY_SHUTDOWN_BATTERY_THRESHOLD = "shutdown_battery_threshold"
    }
}

private fun SharedPreferences.safeBoolean(key: String, default: Boolean): Boolean =
    try {
        getBoolean(key, default)
    } catch (_: ClassCastException) {
        default
    }

private fun SharedPreferences.safeInt(key: String, default: Int): Int =
    try {
        getInt(key, default)
    } catch (_: ClassCastException) {
        default
    }

private fun SharedPreferences.safeString(key: String, default: String?): String? =
    try {
        getString(key, default)
    } catch (_: ClassCastException) {
        default
    }

/** Server ownership after the application leaves the foreground. */
enum class ServerLifetimeMode(val key: String, @StringRes val labelRes: Int) {
    /** Deterministic activity-scoped serving. */
    APP_OPEN("app_open", R.string.lifetime_app_open_title),

    /** Application-owned serving with no Android component keeping the process important. */
    BACKGROUND("background", R.string.lifetime_background_title),

    /** Foreground-service serving with a visible ongoing notification. */
    RELIABLE("reliable", R.string.lifetime_reliable_title);

    companion object {
        fun fromString(key: String): ServerLifetimeMode =
            entries.firstOrNull { it.key == key } ?: BACKGROUND
    }
}

/** Pure dependency rules shared by UI-facing and runtime lifecycle paths. */
object ServerLifetimePolicy {
    fun modeAvailable(mode: ServerLifetimeMode, notificationAvailable: Boolean): Boolean =
        mode != ServerLifetimeMode.RELIABLE || notificationAvailable

    fun effectiveWakeLockMode(
        mode: ServerLifetimeMode,
        notificationAvailable: Boolean,
        requested: WakeLockMode
    ): WakeLockMode =
        if (mode == ServerLifetimeMode.RELIABLE && notificationAvailable) requested else WakeLockMode.NONE

    fun startOnBootAvailable(mode: ServerLifetimeMode, notificationAvailable: Boolean): Boolean =
        mode == ServerLifetimeMode.RELIABLE && notificationAvailable
}

/**
 * Three-tier wake lock aggressiveness.
 */
enum class WakeLockMode(val key: String, @StringRes val labelRes: Int) {
    /** No locks — battery priority. Server may become unreachable when screen off. */
    NONE("none", R.string.wake_lock_off_title),

    /** WiFi lock only — keeps network alive, allows CPU to sleep between requests. */
    WIFI_ONLY("wifi_only", R.string.wake_lock_wifi_title),

    /** CPU + WiFi locks — maximum reliability, highest battery usage. */
    FULL("full", R.string.wake_lock_full_title);

    companion object {
        val DEFAULT = NONE

        fun fromString(key: String): WakeLockMode =
            entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}
