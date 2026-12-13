package com.sharp.aquosparts

import android.os.HwBinder
import android.os.HwParcel
import android.os.IHwBinder
import android.util.Log

/**
 * Direct HIDL client for Qualcomm vendor.display.color@1.0::IDisplayColor/default.
 * Switches SDM845 MDP hardware QDCM color modes from /odm/etc/shpa/shpa.xml:
 *   ModeID  2 = Standard
 *   ModeID 20 = VeilViewStrong
 *   ModeID 21 = VeilViewMid
 *   ModeID 22 = VeilViewWeak
 *   ModeID 23 = VeilViewDark
 */
object DisplayColorHal {
    private const val TAG = "AquosDisplayColor"
    private const val INTERFACE = "vendor.display.color@1.0::IDisplayColor"
    private const val INSTANCE = "default"

    private const val TX_INIT = 1
    private const val TX_DEINIT = 2
    private const val TX_GET_ACTIVE_MODE_ID = 7
    private const val TX_SET_ACTIVE_MODE_ID = 8

    const val MODE_STANDARD = 2
    const val MODE_VEILVIEW_STRONG = 20
    const val MODE_VEILVIEW_MID = 21
    const val MODE_VEILVIEW_WEAK = 22
    const val MODE_VEILVIEW_DARK = 23

    private val lock = Any()

    fun isVeilViewMode(modeId: Int): Boolean =
        modeId in MODE_VEILVIEW_STRONG..MODE_VEILVIEW_DARK

    fun strengthToModeId(strength: Int): Int = when (strength) {
        0 -> MODE_VEILVIEW_WEAK
        2 -> MODE_VEILVIEW_STRONG
        else -> MODE_VEILVIEW_MID
    }

    private fun getBinder(): IHwBinder? {
        return try {
            HwBinder.getService(INTERFACE, INSTANCE, true)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to get $INTERFACE/$INSTANCE", t)
            null
        }
    }

    private fun initSession(binder: IHwBinder): Long {
        val req = HwParcel()
        val rep = HwParcel()
        return try {
            req.writeInterfaceToken(INTERFACE)
            req.writeInt32(0)
            binder.transact(TX_INIT, req, rep, 0)
            rep.verifySuccess()
            val res = rep.readInt32()
            val handle = rep.readInt64()
            if (res != 0) {
                Log.e(TAG, "IDisplayColor.init failed: res=$res")
                0L
            } else {
                handle
            }
        } catch (t: Throwable) {
            Log.e(TAG, "IDisplayColor.init exception", t)
            0L
        } finally {
            req.release()
            rep.release()
        }
    }

    private fun deInitSession(binder: IHwBinder, handle: Long) {
        if (handle == 0L) return
        val req = HwParcel()
        val rep = HwParcel()
        try {
            req.writeInterfaceToken(INTERFACE)
            req.writeInt64(handle)
            req.writeInt32(0)
            binder.transact(TX_DEINIT, req, rep, 0)
            rep.verifySuccess()
        } catch (t: Throwable) {
            Log.w(TAG, "IDisplayColor.deInit exception", t)
        } finally {
            req.release()
            rep.release()
        }
    }

    fun getActiveModeId(): Int = synchronized(lock) {
        val binder = getBinder() ?: return -1
        val handle = initSession(binder)
        if (handle == 0L) return -1
        val req = HwParcel()
        val rep = HwParcel()
        return try {
            req.writeInterfaceToken(INTERFACE)
            req.writeInt64(handle)
            req.writeInt32(0)
            binder.transact(TX_GET_ACTIVE_MODE_ID, req, rep, 0)
            rep.verifySuccess()
            val res = rep.readInt32()
            val modeId = rep.readInt32()
            if (res != 0) {
                Log.w(TAG, "getActiveModeId res=$res")
                -1
            } else {
                modeId
            }
        } catch (t: Throwable) {
            Log.e(TAG, "getActiveModeId exception", t)
            -1
        } finally {
            req.release()
            rep.release()
            deInitSession(binder, handle)
        }
    }

    private fun setActiveModeIdOnce(modeId: Int): Boolean {
        val binder = getBinder() ?: return false
        val handle = initSession(binder)
        if (handle == 0L) return false
        val req = HwParcel()
        val rep = HwParcel()
        return try {
            req.writeInterfaceToken(INTERFACE)
            req.writeInt64(handle)
            req.writeInt32(0)
            req.writeInt32(modeId)
            req.writeInt32(0)
            binder.transact(TX_SET_ACTIVE_MODE_ID, req, rep, 0)
            rep.verifySuccess()
            val res = rep.readInt32()
            if (res != 0) {
                Log.w(TAG, "setActiveModesId($modeId) failed: res=$res")
                false
            } else {
                Log.i(TAG, "setActiveModesId($modeId) ok")
                true
            }
        } catch (t: Throwable) {
            Log.e(TAG, "setActiveModesId($modeId) exception", t)
            false
        } finally {
            req.release()
            rep.release()
            deInitSession(binder, handle)
        }
    }

    fun setActiveModeId(modeId: Int): Boolean = synchronized(lock) {
        for (attempt in 1..3) {
            if (setActiveModeIdOnce(modeId)) return true
            if (attempt < 3) {
                try {
                    Thread.sleep(120L)
                } catch (_: InterruptedException) {
                    return false
                }
            }
        }
        Log.e(TAG, "setActiveModesId($modeId) failed after 3 attempts")
        false
    }

    /**
     * Ensures hardware is NOT left in a VeilView IGC mode (20..23).
     * Returns true if hardware was restored or already normal.
     */
    fun ensureNormalMode(preferredModeId: Int): Boolean = synchronized(lock) {
        val target = if (preferredModeId >= 0 && !isVeilViewMode(preferredModeId)) {
            preferredModeId
        } else {
            MODE_STANDARD
        }
        val cur = getActiveModeId()
        if (cur >= 0 && !isVeilViewMode(cur)) {
            return true
        }
        Log.i(TAG, "Restoring hardware mode from $cur -> $target")
        if (setActiveModeId(target)) return true
        if (target != MODE_STANDARD) {
            Log.w(TAG, "Restoring preferred mode $target failed; falling back to MODE_STANDARD")
            return setActiveModeId(MODE_STANDARD)
        }
        return false
    }
}
