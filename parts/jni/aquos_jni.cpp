#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <stdint.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

#include <mutex>
#include <vector>

#define LOG_TAG "AquosPartsJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// SHTPS /dev/shtpsif ioctls (include/sharp/shtps_dev_sy3000.h)
#define TPS_IOC_MAGIC                   0xE0
#define TPSDEV_LPWG_DOUBLE_TAP_ENABLE   _IOW(TPS_IOC_MAGIC, 69, int)
#define TPSDEV_SET_GLOVE_MODE           _IOW(TPS_IOC_MAGIC, 70, int)
#define TPSDEV_SET_HIGH_REPORT_MODE     _IOW(TPS_IOC_MAGIC, 71, int)

static std::mutex gCacheMutex;
static std::vector<uint32_t> gCachePixels;
static int32_t gCacheW = 0;
static int32_t gCacheH = 0;
static int32_t gCacheRot = -1;
static uint64_t gCacheHash = 0;

static jboolean callShtpsIoctl(unsigned long req, int val, const char* name) {
    int fd = open("/dev/shtpsif", O_RDWR | O_CLOEXEC);
    if (fd < 0) {
        LOGE("%s: open(/dev/shtpsif) failed: %s", name, strerror(errno));
        return JNI_FALSE;
    }
    int rc = ioctl(fd, req, val);
    int err = errno;
    close(fd);
    if (rc < 0) {
        LOGE("%s: ioctl(0x%lx, %d) failed: %s", name, req, val, strerror(err));
        return JNI_FALSE;
    }
    LOGI("%s(%d) ok", name, val);
    return JNI_TRUE;
}

static inline uint8_t encodeNm2Channel(int bit, int prevBit, int nextBit, int physY) {
    const bool oddRow = (physY & 1) != 0;
    const int subRow = physY & 3;
    const bool onEdge = (subRow == 0 && bit != prevBit) || (subRow == 3 && bit != nextBit);
    if (onEdge) {
        if (!oddRow) {
            return bit ? 0xE0 : 0xA0;
        } else {
            return bit ? 0xA0 : 0xE0;
        }
    }
    if (!oddRow) {
        return bit ? 0x20 : 0x00;
    } else {
        return bit ? 0x40 : 0x60;
    }
}

static uint64_t hashPattern(const jint* pat, int32_t patW, int32_t patH) {
    uint64_t h = 1469598103934665603ULL;
    h = (h ^ static_cast<uint64_t>(patW)) * 1099511628211ULL;
    h = (h ^ static_cast<uint64_t>(patH)) * 1099511628211ULL;
    const int32_t total = patW * patH;
    const int32_t step = (total > 2048) ? (total / 2048) : 1;
    for (int32_t i = 0; i < total; i += step) {
        h = (h ^ static_cast<uint32_t>(pat[i])) * 1099511628211ULL;
    }
    return h;
}

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_sharp_aquosparts_AquosNative_nativeSetTouchHighReport(
        JNIEnv*, jclass, jint enable) {
    return callShtpsIoctl(TPSDEV_SET_HIGH_REPORT_MODE, enable, "nativeSetTouchHighReport");
}

JNIEXPORT jboolean JNICALL
Java_com_sharp_aquosparts_AquosNative_nativeSetGloveMode(
        JNIEnv*, jclass, jint enable) {
    return callShtpsIoctl(TPSDEV_SET_GLOVE_MODE, enable, "nativeSetGloveMode");
}

JNIEXPORT jboolean JNICALL
Java_com_sharp_aquosparts_AquosNative_nativeSetDoubleTapWake(
        JNIEnv*, jclass, jint enable) {
    return callShtpsIoctl(TPSDEV_LPWG_DOUBLE_TAP_ENABLE, enable, "nativeSetDoubleTapWake");
}

JNIEXPORT jboolean JNICALL
Java_com_sharp_aquosparts_AquosNative_nativeDrawVeilViewSurface(
        JNIEnv* env, jclass, jobject surfaceObj, jintArray patternPixels,
        jint patW, jint patH, jint rotation) {
    if (!surfaceObj || !patternPixels || patW <= 0 || patH <= 0) {
        LOGE("nativeDrawVeilViewSurface: invalid args");
        return JNI_FALSE;
    }

    ANativeWindow* win = ANativeWindow_fromSurface(env, surfaceObj);
    if (!win) {
        LOGE("nativeDrawVeilViewSurface: ANativeWindow_fromSurface failed");
        return JNI_FALSE;
    }

    int32_t winW = ANativeWindow_getWidth(win);
    int32_t winH = ANativeWindow_getHeight(win);
    if (winW <= 0 || winH <= 0) {
        winW = patW * 4;
        winH = patH * 4;
    }

    int rc = ANativeWindow_setBuffersGeometry(win, winW, winH, WINDOW_FORMAT_RGBA_8888);
    if (rc != 0) {
        LOGE("nativeDrawVeilViewSurface: setBuffersGeometry(%d,%d) rc=%d", winW, winH, rc);
        ANativeWindow_release(win);
        return JNI_FALSE;
    }

    ANativeWindow_Buffer buf;
    rc = ANativeWindow_lock(win, &buf, nullptr);
    if (rc != 0 || !buf.bits) {
        LOGE("nativeDrawVeilViewSurface: lock failed rc=%d", rc);
        ANativeWindow_release(win);
        return JNI_FALSE;
    }

    jint* pat = env->GetIntArrayElements(patternPixels, nullptr);
    if (!pat) {
        ANativeWindow_unlockAndPost(win);
        ANativeWindow_release(win);
        return JNI_FALSE;
    }

    const int32_t w = buf.width;
    const int32_t h = buf.height;
    const int32_t stride = buf.stride;
    const uint64_t patHash = hashPattern(pat, patW, patH);

    {
        std::lock_guard<std::mutex> lock(gCacheMutex);
        if (gCacheW != w || gCacheH != h || gCacheRot != rotation ||
            gCacheHash != patHash ||
            gCachePixels.size() != static_cast<size_t>(w) * static_cast<size_t>(h)) {
            gCachePixels.resize(static_cast<size_t>(w) * static_cast<size_t>(h));
            for (int32_t y = 0; y < h; ++y) {
                uint32_t* dstRow = gCachePixels.data() + static_cast<size_t>(y) * w;
                for (int32_t x = 0; x < w; ++x) {
                    int32_t physY, px, py;
                    switch (rotation) {
                        case 1: // ROTATION_90 (CCW)
                            physY = (w - 1) - x;
                            px = static_cast<int32_t>((static_cast<int64_t>(y) * patW) / h);
                            py = static_cast<int32_t>((static_cast<int64_t>(physY) * patH) / w);
                            break;
                        case 2: // ROTATION_180
                            physY = (h - 1) - y;
                            px = static_cast<int32_t>((static_cast<int64_t>(w - 1 - x) * patW) / w);
                            py = static_cast<int32_t>((static_cast<int64_t>(physY) * patH) / h);
                            break;
                        case 3: // ROTATION_270 (CW)
                            physY = x;
                            px = static_cast<int32_t>((static_cast<int64_t>(h - 1 - y) * patW) / h);
                            py = static_cast<int32_t>((static_cast<int64_t>(physY) * patH) / w);
                            break;
                        default: // ROTATION_0 (portrait)
                            physY = y;
                            px = static_cast<int32_t>((static_cast<int64_t>(x) * patW) / w);
                            py = static_cast<int32_t>((static_cast<int64_t>(y) * patH) / h);
                            break;
                    }
                    if (px < 0) px = 0;
                    if (px >= patW) px = patW - 1;
                    if (py < 0) py = 0;
                    if (py >= patH) py = patH - 1;

                    const int32_t pyPrev = (py > 0) ? (py - 1) : 0;
                    const int32_t pyNext = (py + 1 < patH) ? (py + 1) : (patH - 1);

                    const uint32_t argb = static_cast<uint32_t>(pat[py * patW + px]);
                    const uint32_t argbPrev = static_cast<uint32_t>(pat[pyPrev * patW + px]);
                    const uint32_t argbNext = static_cast<uint32_t>(pat[pyNext * patW + px]);

                    const uint8_t r = encodeNm2Channel(
                            (argb >> 23) & 1, (argbPrev >> 23) & 1, (argbNext >> 23) & 1, physY);
                    const uint8_t g = encodeNm2Channel(
                            (argb >> 15) & 1, (argbPrev >> 15) & 1, (argbNext >> 15) & 1, physY);
                    const uint8_t b = encodeNm2Channel(
                            (argb >> 7) & 1, (argbPrev >> 7) & 1, (argbNext >> 7) & 1, physY);

                    dstRow[x] = 0xE4000000u |
                                (static_cast<uint32_t>(b) << 16) |
                                (static_cast<uint32_t>(g) << 8) |
                                static_cast<uint32_t>(r);
                }
            }
            gCacheW = w;
            gCacheH = h;
            gCacheRot = rotation;
            gCacheHash = patHash;
        }

        auto* base = static_cast<uint32_t*>(buf.bits);
        if (stride == w) {
            memcpy(base, gCachePixels.data(), static_cast<size_t>(w) * h * sizeof(uint32_t));
        } else {
            for (int32_t y = 0; y < h; ++y) {
                memcpy(base + static_cast<size_t>(y) * stride,
                       gCachePixels.data() + static_cast<size_t>(y) * w,
                       static_cast<size_t>(w) * sizeof(uint32_t));
            }
        }
    }

    env->ReleaseIntArrayElements(patternPixels, pat, JNI_ABORT);
    ANativeWindow_unlockAndPost(win);
    ANativeWindow_release(win);
    LOGI("nativeDrawVeilViewSurface(%dx%d, rot=%d) ok", w, h, rotation);
    return JNI_TRUE;
}

} // extern "C"
