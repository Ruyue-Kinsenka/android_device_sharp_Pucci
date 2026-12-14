package com.sharp.aquosparts

import android.util.Log
import android.view.Surface
import java.io.File

object AquosNative {
    private const val TAG = "AquosNative"
    private var loaded = false

    init {
        try {
            System.loadLibrary("aquosparts_jni")
            loaded = true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load libaquosparts_jni", t)
        }
    }

    @JvmStatic private external fun nativeSetTouchHighReport(enable: Int): Boolean
    @JvmStatic private external fun nativeSetGloveMode(enable: Int): Boolean
    @JvmStatic private external fun nativeSetDoubleTapWake(enable: Int): Boolean
    @JvmStatic private external fun nativeDrawVeilViewSurface(
        surface: Surface,
        patternPixels: IntArray,
        patW: Int,
        patH: Int,
        rotation: Int
    ): Boolean

    fun setTouchHighReport(enable: Boolean): Boolean =
        if (loaded) nativeSetTouchHighReport(if (enable) 1 else 0) else false

    fun setGloveMode(enable: Boolean): Boolean =
        if (loaded) nativeSetGloveMode(if (enable) 1 else 0) else false

    fun setDoubleTapWake(enable: Boolean): Boolean =
        if (loaded) nativeSetDoubleTapWake(if (enable) 1 else 0) else false

    fun setHomeTouchWake(enable: Boolean): Boolean = try {
        File("/sys/devices/platform/soc/soc:fpc1020/touch_wake_enable")
            .writeText(if (enable) "1" else "0")
        true
    } catch (t: Throwable) {
        Log.w(TAG, "Failed to write fpc1020 touch_wake_enable: ${t.message}")
        false
    }

    fun drawVeilViewSurface(
        surface: Surface,
        patternPixels: IntArray,
        patW: Int,
        patH: Int,
        rotation: Int
    ): Boolean =
        if (loaded) nativeDrawVeilViewSurface(surface, patternPixels, patW, patH, rotation) else false
}
