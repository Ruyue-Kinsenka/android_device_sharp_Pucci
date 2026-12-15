package com.sharp.aquosparts

import android.content.Context
import java.io.File
import android.content.SharedPreferences
import android.os.SystemProperties
import android.provider.Settings

object AquosPrefs {
    private const val PREFS_NAME = "aquos_parts_prefs"

    const val KEY_REFRESH_RATE = "refresh_rate"
    const val KEY_TOUCH_HIGH_REPORT = "touch_high_report"
    const val KEY_GLOVE_MODE = "glove_mode"
    const val KEY_DOUBLE_TAP_WAKE = "double_tap_wake"
    const val KEY_HOME_GESTURE = "home_key_gesture"
    const val KEY_HOME_GESTURE_HAPTIC = "home_key_gesture_haptic"
    const val KEY_HOME_TOUCH_WAKE = "home_touch_wake"
    const val KEY_VEILVIEW_ENABLED = "veilview_enabled"
    const val KEY_VEILVIEW_PATTERN = "veilview_pattern"
    const val KEY_VEILVIEW_STRENGTH = "veilview_strength"
    const val KEY_VEILVIEW_CUSTOM_PICK = "veilview_custom_pick"
    const val KEY_VEILVIEW_CUSTOM_VER = "veilview_custom_ver"
    const val KEY_VEILVIEW_CUSTOM_NAME = "veilview_custom_name"
    private const val KEY_SAVED_COLOR_MODE = "saved_color_mode"

    const val MODE_AUTO = "auto"
    const val MODE_120 = "120"
    const val MODE_60 = "60"

    const val DEFAULT_VEIL_PATTERN = 0
    const val PATTERN_CUSTOM = 4
    const val DEFAULT_VEIL_STRENGTH = 1 // Standard (VeilViewMid = ModeID 21)

    fun prefs(context: Context): SharedPreferences {
        val dpCtx = context.createDeviceProtectedStorageContext()
        return dpCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getRefreshMode(context: Context): String {
        val cr = context.contentResolver
        val peak = Settings.System.getFloat(cr, Settings.System.PEAK_REFRESH_RATE, 120f)
        val min = Settings.System.getFloat(cr, Settings.System.MIN_REFRESH_RATE, 60f)
        return when {
            peak < 90f -> MODE_60
            min >= 90f -> MODE_120
            else -> MODE_AUTO
        }
    }

    fun setRefreshMode(context: Context, mode: String, syncTouch: Boolean = true) {
        val cr = context.contentResolver
        val (minFps, peakFps) = when (mode) {
            MODE_60 -> 60f to 60f
            MODE_120 -> 120f to 120f
            else -> 60f to 120f
        }
        Settings.System.putFloat(cr, Settings.System.MIN_REFRESH_RATE, minFps)
        Settings.System.putFloat(cr, Settings.System.PEAK_REFRESH_RATE, peakFps)
        prefs(context).edit().putString(KEY_REFRESH_RATE, mode).apply()
        if (syncTouch) {
            val highTouch = (peakFps >= 90f)
            prefs(context).edit().putBoolean(KEY_TOUCH_HIGH_REPORT, highTouch).apply()
            AquosNative.setTouchHighReport(highTouch)
        }
    }

    fun isTouchHighReport(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TOUCH_HIGH_REPORT, true)

    fun setTouchHighReport(context: Context, enable: Boolean) {
        prefs(context).edit().putBoolean(KEY_TOUCH_HIGH_REPORT, enable).apply()
        AquosNative.setTouchHighReport(enable)
    }

    fun isGloveMode(context: Context): Boolean =
        prefs(context).getBoolean(KEY_GLOVE_MODE, false)

    fun setGloveMode(context: Context, enable: Boolean) {
        prefs(context).edit().putBoolean(KEY_GLOVE_MODE, enable).apply()
        AquosNative.setGloveMode(enable)
    }

    fun isDoubleTapWake(context: Context): Boolean {
        val sysVal = Settings.Secure.getInt(
            context.contentResolver,
            Settings.Secure.DOUBLE_TAP_TO_WAKE,
            -1
        )
        return if (sysVal >= 0) sysVal != 0
        else prefs(context).getBoolean(KEY_DOUBLE_TAP_WAKE, false)
    }

    fun setDoubleTapWake(context: Context, enable: Boolean) {
        Settings.Secure.putInt(
            context.contentResolver,
            Settings.Secure.DOUBLE_TAP_TO_WAKE,
            if (enable) 1 else 0
        )
        prefs(context).edit().putBoolean(KEY_DOUBLE_TAP_WAKE, enable).apply()
        AquosNative.setDoubleTapWake(enable)
    }

    fun isHomeGestureEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HOME_GESTURE, true)

    fun setHomeGestureEnabled(context: Context, enable: Boolean) {
        prefs(context).edit().putBoolean(KEY_HOME_GESTURE, enable).apply()
        FingerprintNavHal.applyAsync(enable, maxRetries = 3)
    }

    fun isHomeGestureHapticEnabled(context: Context): Boolean =
        Settings.System.getInt(
            context.contentResolver,
            HomeGestureKeyHandler.SETTING_HAPTIC_ENABLED,
            1
        ) != 0

    private const val PROP_HOME_HAPTIC = "persist.vendor.aquos.home_haptic"

    fun setHomeGestureHapticEnabled(context: Context, enable: Boolean) {
        Settings.System.putInt(
            context.contentResolver,
            HomeGestureKeyHandler.SETTING_HAPTIC_ENABLED,
            if (enable) 1 else 0
        )
        prefs(context).edit().putBoolean(KEY_HOME_GESTURE_HAPTIC, enable).apply()
        try {
            SystemProperties.set(PROP_HOME_HAPTIC, if (enable) "1" else "0")
        } catch (_: Throwable) {
        }
    }

    fun isHomeTouchWakeEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HOME_TOUCH_WAKE, true)

    fun setHomeTouchWakeEnabled(context: Context, enable: Boolean) {
        prefs(context).edit().putBoolean(KEY_HOME_TOUCH_WAKE, enable).apply()
        AquosNative.setHomeTouchWake(enable)
    }

    fun isVeilViewEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VEILVIEW_ENABLED, false)

    fun setVeilViewEnabled(context: Context, enable: Boolean) {
        prefs(context).edit().putBoolean(KEY_VEILVIEW_ENABLED, enable).apply()
        VeilViewService.sync(context)
    }

    fun getVeilViewPattern(context: Context): Int =
        prefs(context).getString(KEY_VEILVIEW_PATTERN, DEFAULT_VEIL_PATTERN.toString())
            ?.toIntOrNull()?.coerceIn(0, PATTERN_CUSTOM) ?: DEFAULT_VEIL_PATTERN

    fun setVeilViewPattern(context: Context, pattern: Int) {
        val p = pattern.coerceIn(0, PATTERN_CUSTOM)
        prefs(context).edit().putString(KEY_VEILVIEW_PATTERN, p.toString()).apply()
        if (isVeilViewEnabled(context)) VeilViewService.sync(context)
    }

    fun customVeilPatternFile(context: Context): File =
        File(context.createDeviceProtectedStorageContext().filesDir, "custom_veil_pattern.png")

    fun hasCustomVeilPattern(context: Context): Boolean =
        customVeilPatternFile(context).let { it.exists() && it.length() > 0L }

    fun getCustomVeilVersion(context: Context): Long =
        prefs(context).getLong(KEY_VEILVIEW_CUSTOM_VER, 0L)

    fun getCustomVeilName(context: Context): String? =
        prefs(context).getString(KEY_VEILVIEW_CUSTOM_NAME, null)

    fun bumpCustomVeilVersion(context: Context, displayName: String) {
        val next = getCustomVeilVersion(context) + 1L
        prefs(context).edit()
            .putLong(KEY_VEILVIEW_CUSTOM_VER, next)
            .putString(KEY_VEILVIEW_CUSTOM_NAME, displayName)
            .apply()
    }

    fun getVeilViewStrength(context: Context): Int =
        prefs(context).getString(KEY_VEILVIEW_STRENGTH, DEFAULT_VEIL_STRENGTH.toString())
            ?.toIntOrNull()?.coerceIn(0, 2) ?: DEFAULT_VEIL_STRENGTH

    fun setVeilViewStrength(context: Context, strength: Int) {
        val s = strength.coerceIn(0, 2)
        prefs(context).edit().putString(KEY_VEILVIEW_STRENGTH, s.toString()).apply()
        if (isVeilViewEnabled(context)) VeilViewService.sync(context)
    }

    fun getSavedNormalColorMode(context: Context): Int =
        prefs(context).getInt(KEY_SAVED_COLOR_MODE, DisplayColorHal.MODE_STANDARD)

    fun setSavedNormalColorMode(context: Context, modeId: Int) {
        if (modeId >= 0 && !DisplayColorHal.isVeilViewMode(modeId)) {
            prefs(context).edit().putInt(KEY_SAVED_COLOR_MODE, modeId).apply()
        }
    }

    fun applyAllOnBoot(context: Context) {
        AquosNative.setTouchHighReport(isTouchHighReport(context))
        AquosNative.setGloveMode(isGloveMode(context))
        AquosNative.setDoubleTapWake(isDoubleTapWake(context))
        AquosNative.setHomeTouchWake(isHomeTouchWakeEnabled(context))
        try {
            SystemProperties.set(PROP_HOME_HAPTIC, if (isHomeGestureHapticEnabled(context)) "1" else "0")
        } catch (_: Throwable) {
        }
        FingerprintNavHal.applyAsync(isHomeGestureEnabled(context), maxRetries = 10)
        if (isVeilViewEnabled(context)) {
            VeilViewService.sync(context)
        }
    }
}
