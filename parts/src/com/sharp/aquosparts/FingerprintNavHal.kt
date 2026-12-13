package com.sharp.aquosparts

import android.os.Handler
import android.os.HandlerThread
import android.os.HwBinder
import android.os.HwParcel
import android.os.IHwBinder
import android.util.Log

/**
 * Direct HIDL client for Sharp/FPC1291
 * com.fingerprints.extension@1.0::IFingerprintNavigation/default.
 *
 * Verified HIDL transaction codes from vendor/lib64/com.fingerprints.extension@1.0.so
 * and stock com.fingerprints.extension.jar:
 *   TX 1: setNavigation(bool enabled)
 *   TX 2: getNavigationConfig() -> NavigationConfig (48 bytes = 12 x int32)
 *   TX 3: setNavigationConfig(NavigationConfig)
 *   TX 4: isEnabled() -> bool
 *   TX 5: setTriggerEvent(NavigationEvent event, NavigationEvent triggerType)
 *
 * Verified uinput-fpc keycodes (with /vendor/usr/keylayout/uinput-fpc.kl):
 *   SINGLE_CLICK (1) -> key 304 -> BACK
 *   HOLD_CLICK   (2) -> key 305 -> HOME
 *   SLIDE_LEFT   (5) -> key 105 -> APP_SWITCH
 *   SLIDE_RIGHT  (6) -> key 106 -> APP_SWITCH
 *   Screen-off       -> key 309 -> WAKEUP
 */
object FingerprintNavHal {
    private const val TAG = "AquosFpcNav"
    private const val INTERFACE = "com.fingerprints.extension@1.0::IFingerprintNavigation"
    private const val INSTANCE = "default"

    private const val TX_SET_NAVIGATION = 1
    private const val TX_GET_NAVIGATION_CONFIG = 2
    private const val TX_IS_ENABLED = 4
    private const val TX_SET_TRIGGER_EVENT = 5

    // com.fingerprints.extension.V1_0.NavigationEvent
    const val EVENT_NONE = 0
    const val EVENT_SINGLE_CLICK = 1
    const val EVENT_HOLD_CLICK = 2
    const val EVENT_SLIDE_UP = 3
    const val EVENT_SLIDE_DOWN = 4
    const val EVENT_SLIDE_LEFT = 5
    const val EVENT_SLIDE_RIGHT = 6
    const val EVENT_DOUBLE_CLICK = 7

    private const val DEATH_COOKIE = 0x4650434EL

    private val workerThread = HandlerThread("AquosFpcNavWorker").apply { start() }
    private val workerHandler = Handler(workerThread.looper)

    @Volatile
    private var desiredEnabled: Boolean = true

    @Volatile
    private var linkedBinder: IHwBinder? = null

    private val deathRecipient = IHwBinder.DeathRecipient { cookie ->
        if (cookie == DEATH_COOKIE) {
            Log.w(TAG, "IFingerprintNavigation HAL died; scheduling re-apply (enabled=$desiredEnabled)")
            linkedBinder = null
            workerHandler.postDelayed({ applyInternal(desiredEnabled, 10) }, 1500L)
        }
    }

    private fun getBinder(): IHwBinder? {
        return try {
            val binder = HwBinder.getService(INTERFACE, INSTANCE, true)
            if (binder != null && binder !== linkedBinder) {
                try {
                    binder.linkToDeath(deathRecipient, DEATH_COOKIE)
                    linkedBinder = binder
                } catch (t: Throwable) {
                    Log.w(TAG, "linkToDeath failed", t)
                }
            }
            binder
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to get $INTERFACE/$INSTANCE: ${t.message}")
            null
        }
    }

    private fun transactSetNavigation(binder: IHwBinder, enabled: Boolean): Boolean {
        val req = HwParcel()
        val rep = HwParcel()
        return try {
            req.writeInterfaceToken(INTERFACE)
            req.writeBool(enabled)
            binder.transact(TX_SET_NAVIGATION, req, rep, 0)
            rep.verifySuccess()
            req.releaseTemporaryStorage()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "setNavigation($enabled) failed", t)
            false
        } finally {
            req.release()
            rep.release()
        }
    }

    private fun transactSetTriggerEvent(binder: IHwBinder, event: Int, triggerType: Int): Boolean {
        val req = HwParcel()
        val rep = HwParcel()
        return try {
            req.writeInterfaceToken(INTERFACE)
            req.writeInt32(event)
            req.writeInt32(triggerType)
            binder.transact(TX_SET_TRIGGER_EVENT, req, rep, 0)
            rep.verifySuccess()
            req.releaseTemporaryStorage()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "setTriggerEvent($event, $triggerType) failed", t)
            false
        } finally {
            req.release()
            rep.release()
        }
    }

    fun isEnabled(): Boolean {
        val binder = getBinder() ?: return false
        val req = HwParcel()
        val rep = HwParcel()
        return try {
            req.writeInterfaceToken(INTERFACE)
            binder.transact(TX_IS_ENABLED, req, rep, 0)
            rep.verifySuccess()
            req.releaseTemporaryStorage()
            rep.readBool()
        } catch (t: Throwable) {
            Log.w(TAG, "isEnabled() failed: ${t.message}")
            false
        } finally {
            req.release()
            rep.release()
        }
    }

    private fun logNavigationConfig(binder: IHwBinder) {
        val req = HwParcel()
        val rep = HwParcel()
        try {
            req.writeInterfaceToken(INTERFACE)
            binder.transact(TX_GET_NAVIGATION_CONFIG, req, rep, 0)
            rep.verifySuccess()
            req.releaseTemporaryStorage()
            val blob = rep.readBuffer(48L)
            val vals = IntArray(12) { i -> blob.getInt32((i * 4).toLong()) }
            Log.i(TAG, "FPC NavigationConfig=${vals.joinToString(",")}")
        } catch (t: Throwable) {
            Log.w(TAG, "getNavigationConfig() failed: ${t.message}")
        } finally {
            req.release()
            rep.release()
        }
    }

    fun apply(enabled: Boolean): Boolean {
        desiredEnabled = enabled
        val binder = getBinder() ?: return false
        return if (enabled) {
            var ok = true
            // Configure exact trigger map before enabling nav_loop:
            // Tap -> BACK (304), Hold -> HOME (305), Left/Right -> APP_SWITCH (105/106)
            ok = transactSetTriggerEvent(binder, EVENT_SINGLE_CLICK, EVENT_SINGLE_CLICK) && ok
            ok = transactSetTriggerEvent(binder, EVENT_HOLD_CLICK, EVENT_HOLD_CLICK) && ok
            ok = transactSetTriggerEvent(binder, EVENT_SLIDE_UP, EVENT_NONE) && ok
            ok = transactSetTriggerEvent(binder, EVENT_SLIDE_DOWN, EVENT_NONE) && ok
            ok = transactSetTriggerEvent(binder, EVENT_SLIDE_LEFT, EVENT_SLIDE_LEFT) && ok
            ok = transactSetTriggerEvent(binder, EVENT_SLIDE_RIGHT, EVENT_SLIDE_RIGHT) && ok
            ok = transactSetTriggerEvent(binder, EVENT_DOUBLE_CLICK, EVENT_NONE) && ok
            ok = transactSetNavigation(binder, true) && ok
            if (ok) {
                Log.i(TAG, "FPC1291 Home gestures ENABLED (tap=BACK, hold=HOME, swipeL/R=APP_SWITCH)")
                logNavigationConfig(binder)
            }
            ok
        } else {
            var ok = transactSetNavigation(binder, false)
            for (ev in EVENT_SINGLE_CLICK..EVENT_DOUBLE_CLICK) {
                ok = transactSetTriggerEvent(binder, ev, EVENT_NONE) && ok
            }
            Log.i(TAG, "FPC1291 Home gestures DISABLED (ok=$ok)")
            ok
        }
    }

    private fun applyInternal(enabled: Boolean, retriesLeft: Int) {
        if (enabled != desiredEnabled) return
        if (apply(enabled)) return
        if (retriesLeft > 0) {
            Log.w(TAG, "IFingerprintNavigation not ready yet; retrying ($retriesLeft left)")
            workerHandler.postDelayed({ applyInternal(enabled, retriesLeft - 1) }, 1000L)
        } else {
            Log.e(TAG, "Failed to apply FPC1291 Home gestures (enabled=$enabled) after retries")
        }
    }

    fun applyAsync(enabled: Boolean, maxRetries: Int = 8) {
        desiredEnabled = enabled
        workerHandler.removeCallbacksAndMessages(null)
        workerHandler.post { applyInternal(enabled, maxRetries) }
    }

    fun ensureSyncedAsync(expectedEnabled: Boolean) {
        desiredEnabled = expectedEnabled
        workerHandler.post {
            val current = isEnabled()
            if (current != expectedEnabled) {
                Log.i(TAG, "FPC nav state drift detected (current=$current, expected=$expectedEnabled); syncing")
                applyInternal(expectedEnabled, 3)
            }
        }
    }
}
