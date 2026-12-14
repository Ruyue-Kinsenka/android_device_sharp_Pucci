package com.sharp.aquosparts;

import android.content.Context;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;

import com.android.internal.os.DeviceKeyHandler;

/**
 * LineageOS DeviceKeyHandler loaded by PhoneWindowManager to provide instant,
 * crisp haptic feedback on FPC1291 Home-key navigation gestures (uinput-fpc).
 *
 * Returns the original KeyEvent (pass-through) so PhoneWindowManager dispatches
 * BACK / HOME / APP_SWITCH / WAKEUP normally.
 */
public class HomeGestureKeyHandler implements DeviceKeyHandler {
    private static final String TAG = "AquosHomeKeyHandler";
    private static final String FPC_DEVICE_NAME = "uinput-fpc";
    private static final String FPC_WAKE_DEVICE_NAME = "fpc1020_wake";
    public static final String SETTING_HAPTIC_ENABLED = "aquos_home_gesture_haptic";

    private static final int SCANCODE_SWIPE_LEFT = 105;
    private static final int SCANCODE_SWIPE_RIGHT = 106;
    private static final int SCANCODE_SINGLE_TAP = 304;
    private static final int SCANCODE_HOLD = 305;
    private static final int SCANCODE_WAKEUP = 309;
    private static final int SCANCODE_WAKEUP_KERNEL = 143;

    // Distinct crisp durations (ms) tuned for PMI8998 linear vibrator
    private static final long VIBE_TAP_MS = 25L;
    private static final long VIBE_HOLD_MS = 38L;
    private static final long VIBE_SWIPE_MS = 28L;
    private static final long VIBE_WAKE_MS = 22L;

    private final Context mContext;
    private final Vibrator mVibrator;
    private final VibrationAttributes mTouchAttrs;
    private long mLastDownTime = -1L;
    private long mLastWakeVibeTime = -1L;

    public HomeGestureKeyHandler(Context context) {
        mContext = context;
        mVibrator = context.getSystemService(Vibrator.class);
        mTouchAttrs = new VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_TOUCH)
                .build();
        Log.i(TAG, "Initialized HomeGestureKeyHandler (hasVibrator="
                + (mVibrator != null && mVibrator.hasVibrator()) + ")");
    }

    @Override
    public KeyEvent handleKeyEvent(KeyEvent event) {
        if (event == null
                || event.getAction() != KeyEvent.ACTION_DOWN
                || event.getRepeatCount() != 0) {
            return event;
        }

        final InputDevice dev = event.getDevice();
        if (dev == null) {
            return event;
        }
        final String devName = dev.getName();
        if (!FPC_DEVICE_NAME.equals(devName) && !FPC_WAKE_DEVICE_NAME.equals(devName)) {
            return event;
        }

        final long durationMs;
        switch (event.getScanCode()) {
            case SCANCODE_SINGLE_TAP:
                durationMs = VIBE_TAP_MS;
                break;
            case SCANCODE_HOLD:
                durationMs = VIBE_HOLD_MS;
                break;
            case SCANCODE_SWIPE_LEFT:
            case SCANCODE_SWIPE_RIGHT:
                durationMs = VIBE_SWIPE_MS;
                break;
            case SCANCODE_WAKEUP:
            case SCANCODE_WAKEUP_KERNEL:
                durationMs = VIBE_WAKE_MS;
                break;
            default:
                return event;
        }

        // Deduplicate: PhoneWindowManager calls dispatchKeyToKeyHandlers in both
        // interceptKeyBeforeQueueing and interceptKeyBeforeDispatching.
        final long downTime = event.getDownTime();
        if (downTime == mLastDownTime) {
            return event;
        }
        mLastDownTime = downTime;
        final int scanCode = event.getScanCode();
        if (scanCode == SCANCODE_WAKEUP || scanCode == SCANCODE_WAKEUP_KERNEL) {
            if (mLastWakeVibeTime >= 0L && (downTime - mLastWakeVibeTime) < 500L) {
                return event;
            }
            mLastWakeVibeTime = downTime;
        }

        try {
            if (mVibrator != null && mVibrator.hasVibrator()) {
                final boolean enabled = Settings.System.getInt(
                        mContext.getContentResolver(), SETTING_HAPTIC_ENABLED, 1) != 0;
                if (enabled) {
                    mVibrator.vibrate(
                            VibrationEffect.createOneShot(
                                    durationMs, VibrationEffect.DEFAULT_AMPLITUDE),
                            mTouchAttrs);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to vibrate for Home gesture scancode=" + event.getScanCode(), t);
        }

        return event;
    }
}
