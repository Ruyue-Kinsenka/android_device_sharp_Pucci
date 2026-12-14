package com.sharp.aquosparts

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.UserHandle
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import java.util.concurrent.atomic.AtomicLong

class VeilViewService : Service(), SurfaceHolder.Callback {

    private var windowManager: WindowManager? = null
    private var displayManager: DisplayManager? = null
    private var surfaceView: SurfaceView? = null
    private var surfaceReady = false
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var lastRotation = -1
    private var lastRenderedPattern = -1
    private var lastRenderedRot = -1
    private var lastRenderedCustomVer = -1L

    private var cachedPatternIdx = -1
    private var cachedCustomVer = -1L
    private var cachedPixels: IntArray? = null
    private var cachedPatW = 0
    private var cachedPatH = 0

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var colorThread: HandlerThread
    private lateinit var colorHandler: Handler

    // Monotonic sequence token to cancel stale async HAL/Choreographer callbacks on rapid toggling
    private val generation = AtomicLong(0L)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    Log.i(TAG, "Screen off: restoring normal hardware mode")
                    generation.incrementAndGet()
                    val restoreMode = AquosPrefs.getSavedNormalColorMode(this@VeilViewService)
                    colorHandler.post { DisplayColorHal.ensureNormalMode(restoreMode) }
                }
                Intent.ACTION_SCREEN_ON -> {
                    if (AquosPrefs.isVeilViewEnabled(this@VeilViewService)) {
                        Log.i(TAG, "Screen on: re-arming hardware VeilView")
                        if (surfaceReady) {
                            armHardwareAfterSurfaceCommit(forceRedraw = true)
                        } else {
                            ensureSurfaceAttached()
                        }
                    }
                }
            }
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && surfaceReady) {
                val rot = currentRotation()
                if (rot != lastRotation) {
                    lastRotation = rot
                    renderPattern(force = true)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        displayManager = getSystemService(DisplayManager::class.java)
        colorThread = HandlerThread("AquosVeilColorHal").apply { start() }
        colorHandler = Handler(colorThread.looper)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(screenReceiver, filter)
        displayManager?.registerDisplayListener(displayListener, mainHandler)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val enabled = AquosPrefs.isVeilViewEnabled(this)
        if (action == ACTION_DISABLE || !enabled) {
            deactivateAndStop()
            return START_NOT_STICKY
        }
        activateOrUpdate()
        return START_STICKY
    }

    override fun onDestroy() {
        generation.incrementAndGet()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Throwable) {}
        try {
            displayManager?.unregisterDisplayListener(displayListener)
        } catch (_: Throwable) {}

        // Guarantee hardware mode is restored BEFORE removing overlay on unexpected destroy
        val restoreMode = AquosPrefs.getSavedNormalColorMode(this)
        DisplayColorHal.ensureNormalMode(restoreMode)
        removeSurface()

        colorThread.quitSafely()
        super.onDestroy()
    }

    /**
     * Exact stock Sharp enable sequence (ZERO cyan flash):
     *   1. Attach SurfaceView while hardware is still in normal mode.
     *   2. Wait for surfaceCreated() to draw & post the 0xE4BBGGRR buffer.
     *   3. After 1 Choreographer frame (overlay latched on screen), switch MDP IGC LUT
     *      on colorHandler and post a <0.5ms cached flush frame so SDM commits immediately.
     */
    private fun activateOrUpdate() {
        if (surfaceView == null) {
            ensureSurfaceAttached()
            // surfaceCreated() will call armHardwareAfterSurfaceCommit()
        } else if (surfaceReady) {
            // Already visible on screen: update pattern and/or strength seamlessly
            armHardwareAfterSurfaceCommit(forceRedraw = false)
        }
    }

    private fun armHardwareAfterSurfaceCommit(forceRedraw: Boolean) {
        val gen = generation.incrementAndGet()
        val patIdx = AquosPrefs.getVeilViewPattern(this)
        val rot = currentRotation()
        lastRotation = rot

        val customVer = if (patIdx == AquosPrefs.PATTERN_CUSTOM) AquosPrefs.getCustomVeilVersion(this) else -1L
        val needDraw = forceRedraw || (patIdx != lastRenderedPattern) || (rot != lastRenderedRot) || (customVer != lastRenderedCustomVer)
        if (needDraw) {
            if (!renderPattern(force = true)) {
                Log.e(TAG, "Failed to render pattern before arming hardware; keeping normal mode")
                val restoreMode = AquosPrefs.getSavedNormalColorMode(this)
                colorHandler.post { DisplayColorHal.ensureNormalMode(restoreMode) }
                return
            }
        }

        // Wait 1 VSync so SurfaceFlinger has latched the 0xE4BBGGRR overlay before IGC LUT enables
        Choreographer.getInstance().postFrameCallback {
            if (gen != generation.get() || !surfaceReady || !AquosPrefs.isVeilViewEnabled(this)) {
                return@postFrameCallback
            }
            val targetMode = DisplayColorHal.strengthToModeId(AquosPrefs.getVeilViewStrength(this))
            colorHandler.post {
                if (gen != generation.get()) return@post
                val cur = DisplayColorHal.getActiveModeId()
                if (cur >= 0 && !DisplayColorHal.isVeilViewMode(cur)) {
                    AquosPrefs.setSavedNormalColorMode(this, cur)
                }
                val ok = if (cur == targetMode) true else DisplayColorHal.setActiveModeId(targetMode)
                mainHandler.post {
                    if (gen != generation.get()) return@post
                    if (!ok) {
                        Log.e(TAG, "Failed to enable hardware VeilView mode $targetMode; removing overlay")
                        removeSurface()
                        stopSelf()
                    } else if (surfaceReady) {
                        // Fast <0.5ms memcpy post forces SDM HWC to commit the new IGC LUT on this exact VSync
                        renderPattern(force = true)
                    }
                }
            }
        }
    }

    /**
     * Exact stock Sharp disable sequence (ZERO cyan flash, ZERO stuck IGC LUT):
     *   1. Keep SurfaceView visible while restoring hardware normal mode on colorHandler.
     *   2. Once DisplayColorHal.ensureNormalMode returns, remove SurfaceView on mainHandler;
     *      removing the SurfaceView triggers the SurfaceFlinger commit that flushes IGC OFF
     *      to MDP hardware in the exact same VSync frame that the overlay disappears.
     */
    private fun deactivateAndStop() {
        val gen = generation.incrementAndGet()
        val restoreMode = AquosPrefs.getSavedNormalColorMode(this)
        colorHandler.post {
            DisplayColorHal.ensureNormalMode(restoreMode)
            mainHandler.post {
                if (gen != generation.get()) return@post
                removeSurface()
                stopSelf()
            }
        }
    }

    private fun ensureSurfaceAttached() {
        if (surfaceView != null) return
        val wm = windowManager ?: return

        val sv = SurfaceView(this).apply {
            setZOrderOnTop(true)
            holder.setFormat(PixelFormat.RGBA_8888)
            holder.addCallback(this@VeilViewService)
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_SECURE_SYSTEM_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "AquosVeilView"
            setTrustedOverlay()
        }

        try {
            wm.addView(sv, lp)
            surfaceView = sv
            Log.i(TAG, "VeilView SurfaceView attached")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to attach VeilView SurfaceView", t)
        }
    }

    private fun removeSurface() {
        surfaceReady = false
        surfaceWidth = 0
        surfaceHeight = 0
        lastRenderedPattern = -1
        lastRenderedRot = -1
        val sv = surfaceView ?: return
        surfaceView = null
        try {
            sv.holder.removeCallback(this)
            windowManager?.removeViewImmediate(sv)
            Log.i(TAG, "VeilView SurfaceView removed")
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to remove VeilView SurfaceView", t)
        }
    }

    private fun markTrustedOverlay() {
        val sc = surfaceView?.surfaceControl ?: return
        if (!sc.isValid) return
        try {
            SurfaceControl.Transaction()
                .setTrustedOverlay(sc, true)
                .apply()
            Log.i(TAG, "Marked VeilView SurfaceControl as TRUSTED_OVERLAY")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to mark VeilView SurfaceControl as TRUSTED_OVERLAY", t)
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        lastRenderedPattern = -1
        lastRenderedRot = -1
        markTrustedOverlay()
        if (AquosPrefs.isVeilViewEnabled(this)) {
            armHardwareAfterSurfaceCommit(forceRedraw = true)
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surfaceReady = true
        markTrustedOverlay()
        val sizeChanged = (width != surfaceWidth || height != surfaceHeight)
        surfaceWidth = width
        surfaceHeight = height
        val rot = currentRotation()
        if (AquosPrefs.isVeilViewEnabled(this) && (sizeChanged || rot != lastRenderedRot)) {
            lastRotation = rot
            renderPattern(force = true)
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        lastRenderedPattern = -1
        lastRenderedRot = -1
        // Safety invariant: NEVER leave MDP IGC LUT enabled when the 0xE4 overlay surface is gone
        generation.incrementAndGet()
        val restoreMode = AquosPrefs.getSavedNormalColorMode(this)
        colorHandler.post { DisplayColorHal.ensureNormalMode(restoreMode) }
    }

    private fun currentRotation(): Int {
        val d = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        return d?.rotation ?: 0
    }

    private fun loadPatternPixels(patternIdx: Int): Triple<IntArray, Int, Int>? {
        val customVer = if (patternIdx == AquosPrefs.PATTERN_CUSTOM) {
            AquosPrefs.getCustomVeilVersion(this)
        } else {
            -1L
        }
        if (cachedPatternIdx == patternIdx && cachedCustomVer == customVer && cachedPixels != null) {
            return Triple(cachedPixels!!, cachedPatW, cachedPatH)
        }
        val opts = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bmp: Bitmap? = null
        if (patternIdx == AquosPrefs.PATTERN_CUSTOM) {
            val file = AquosPrefs.customVeilPatternFile(this)
            if (file.exists() && file.length() > 0L) {
                bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
            }
            if (bmp == null) {
                Log.w(TAG, "Custom VeilView image unavailable; falling back to stock Pattern 1")
            }
        }
        if (bmp == null) {
            val resId = when (patternIdx) {
                1 -> R.raw.veil_pattern_02
                2 -> R.raw.veil_pattern_03
                3 -> R.raw.veil_pattern_04
                else -> R.raw.veil_pattern_01
            }
            bmp = resources.openRawResource(resId).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return null
        }

        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        bmp.recycle()

        cachedPatternIdx = patternIdx
        cachedCustomVer = customVer
        cachedPixels = pixels
        cachedPatW = w
        cachedPatH = h
        return Triple(pixels, w, h)
    }

    private fun renderPattern(force: Boolean): Boolean {
        val sv = surfaceView ?: return false
        val surface = sv.holder.surface
        if (surface == null || !surface.isValid) return false
        val patIdx = AquosPrefs.getVeilViewPattern(this)
        val customVer = if (patIdx == AquosPrefs.PATTERN_CUSTOM) {
            AquosPrefs.getCustomVeilVersion(this)
        } else {
            -1L
        }
        val rot = currentRotation()
        if (!force && patIdx == lastRenderedPattern && rot == lastRenderedRot && customVer == lastRenderedCustomVer) {
            return true
        }
        val (pixels, pw, ph) = loadPatternPixels(patIdx) ?: return false
        val ok = AquosNative.drawVeilViewSurface(surface, pixels, pw, ph, rot)
        if (ok) {
            lastRenderedPattern = patIdx
            lastRenderedRot = rot
            lastRenderedCustomVer = customVer
        }
        return ok
    }

    companion object {
        private const val TAG = "AquosVeilView"
        const val ACTION_ENABLE = "com.sharp.aquosparts.action.VEILVIEW_ENABLE"
        const val ACTION_DISABLE = "com.sharp.aquosparts.action.VEILVIEW_DISABLE"

        fun sync(context: Context) {
            val enabled = AquosPrefs.isVeilViewEnabled(context)
            val intent = Intent(context, VeilViewService::class.java).apply {
                action = if (enabled) ACTION_ENABLE else ACTION_DISABLE
            }
            context.startServiceAsUser(intent, UserHandle.CURRENT)
        }
    }
}
