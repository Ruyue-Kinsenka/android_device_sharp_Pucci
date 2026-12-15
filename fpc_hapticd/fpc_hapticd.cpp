//
// Copyright (C) 2026 Sharp AQUOS R2 Compact (Pucci) Open Source Project
//
// SPDX-License-Identifier: Apache-2.0
//

#define LOG_TAG "fpc_hapticd"

#include <aidl/android/hardware/vibrator/IVibrator.h>
#include <android-base/file.h>
#include <android-base/properties.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <log/log.h>
#include <sys/epoll.h>
#include <sys/inotify.h>
#include <sys/ioctl.h>
#include <time.h>
#include <unistd.h>

#include <cstring>
#include <memory>
#include <string>
#include <unordered_map>

namespace {

using aidl::android::hardware::vibrator::IVibrator;

constexpr const char* kInputDir = "/dev/input";
constexpr const char* kVibratorService = "android.hardware.vibrator.IVibrator/default";
constexpr const char* kPropHapticEnabled = "persist.vendor.aquos.home_haptic";

// FPC1291 Home-key gesture scancodes (uinput-fpc.kl + kernel fpc1020_wake)
constexpr uint16_t kCodeSwipeLeft = 105;
constexpr uint16_t kCodeSwipeRight = 106;
constexpr uint16_t kCodeSingleTap = 304;
constexpr uint16_t kCodeHold = 305;
constexpr uint16_t kCodeWakeup = 309;
constexpr uint16_t kCodeWakeupKernel = 143;

// Crisp durations (ms) tuned for PMI8998 linear vibrator
constexpr int32_t kVibeTapMs = 25;
constexpr int32_t kVibeHoldMs = 38;
constexpr int32_t kVibeSwipeMs = 28;
constexpr int32_t kVibeWakeMs = 22;
constexpr int64_t kWakeDedupMs = 500;

int64_t nowMs() {
    struct timespec ts {};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<int64_t>(ts.tv_sec) * 1000LL + ts.tv_nsec / 1000000LL;
}

bool isTargetInputName(const std::string& name) {
    return name == "uinput-fpc" || name == "fpc1020_wake";
}

int32_t durationForCode(uint16_t code) {
    switch (code) {
        case kCodeSingleTap:
            return kVibeTapMs;
        case kCodeHold:
            return kVibeHoldMs;
        case kCodeSwipeLeft:
        case kCodeSwipeRight:
            return kVibeSwipeMs;
        case kCodeWakeup:
        case kCodeWakeupKernel:
            return kVibeWakeMs;
        default:
            return 0;
    }
}

class VibratorClient {
  public:
    void vibrate(int32_t durationMs) {
        if (durationMs <= 0) return;

        if (!mVib) {
            ndk::SpAIBinder binder(AServiceManager_checkService(kVibratorService));
            if (binder.get() != nullptr) {
                mVib = IVibrator::fromBinder(binder);
            }
        }
        if (mVib) {
            auto status = mVib->on(durationMs, nullptr);
            if (status.isOk()) {
                return;
            }
            ALOGW("IVibrator::on(%d) failed: %s; reconnecting/falling back",
                  durationMs, status.getDescription().c_str());
            mVib.reset();
        }

        // Sysfs fallback for QTI transient LED vibrator (/sys/class/leds/vibrator)
        (void)android::base::WriteStringToFile("1", "/sys/class/leds/vibrator/state");
        (void)android::base::WriteStringToFile(std::to_string(durationMs),
                                               "/sys/class/leds/vibrator/duration");
        if (!android::base::WriteStringToFile("1", "/sys/class/leds/vibrator/activate")) {
            ALOGW("Sysfs vibrator fallback failed: %s", strerror(errno));
        }
    }

  private:
    std::shared_ptr<IVibrator> mVib;
};

class InputWatcher {
  public:
    InputWatcher() : mEpollFd(-1), mInotifyFd(-1), mLastWakeMs(-1) {}

    ~InputWatcher() {
        for (const auto& kv : mTrackedFds) {
            close(kv.first);
        }
        if (mInotifyFd >= 0) close(mInotifyFd);
        if (mEpollFd >= 0) close(mEpollFd);
    }

    bool init() {
        mEpollFd = epoll_create1(EPOLL_CLOEXEC);
        if (mEpollFd < 0) {
            ALOGE("epoll_create1 failed: %s", strerror(errno));
            return false;
        }

        mInotifyFd = inotify_init1(IN_NONBLOCK | IN_CLOEXEC);
        if (mInotifyFd < 0) {
            ALOGE("inotify_init1 failed: %s", strerror(errno));
            return false;
        }

        if (inotify_add_watch(mInotifyFd, kInputDir, IN_CREATE | IN_ATTRIB) < 0) {
            ALOGE("inotify_add_watch(%s) failed: %s", kInputDir, strerror(errno));
            return false;
        }

        struct epoll_event ev {};
        ev.events = EPOLLIN;
        ev.data.fd = mInotifyFd;
        if (epoll_ctl(mEpollFd, EPOLL_CTL_ADD, mInotifyFd, &ev) < 0) {
            ALOGE("epoll_ctl(inotify) failed: %s", strerror(errno));
            return false;
        }

        scanInputDir();
        return true;
    }

    void run() {
        struct epoll_event events[8];
        while (true) {
            int n = epoll_wait(mEpollFd, events, 8, -1);
            if (n < 0) {
                if (errno == EINTR) continue;
                ALOGE("epoll_wait failed: %s", strerror(errno));
                sleep(1);
                continue;
            }
            for (int i = 0; i < n; ++i) {
                int fd = events[i].data.fd;
                if (fd == mInotifyFd) {
                    drainInotify();
                    scanInputDir();
                } else if (events[i].events & (EPOLLERR | EPOLLHUP)) {
                    detachFd(fd);
                } else if (events[i].events & EPOLLIN) {
                    handleInputFd(fd);
                }
            }
        }
    }

  private:
    void drainInotify() {
        alignas(struct inotify_event) char buf[1024];
        while (read(mInotifyFd, buf, sizeof(buf)) > 0) {
        }
    }

    bool isPathTracked(const std::string& path) const {
        for (const auto& kv : mTrackedFds) {
            if (kv.second == path) return true;
        }
        return false;
    }

    void scanInputDir() {
        DIR* dir = opendir(kInputDir);
        if (!dir) return;
        struct dirent* ent = nullptr;
        while ((ent = readdir(dir)) != nullptr) {
            if (strncmp(ent->d_name, "event", 5) != 0) continue;
            std::string path = std::string(kInputDir) + "/" + ent->d_name;
            if (isPathTracked(path)) continue;

            int fd = open(path.c_str(), O_RDONLY | O_NONBLOCK | O_CLOEXEC);
            if (fd < 0) continue;

            char nameBuf[128] = {};
            if (ioctl(fd, EVIOCGNAME(sizeof(nameBuf) - 1), nameBuf) >= 0) {
                std::string devName(nameBuf);
                if (isTargetInputName(devName)) {
                    struct epoll_event ev {};
                    ev.events = EPOLLIN;
                    ev.data.fd = fd;
                    if (epoll_ctl(mEpollFd, EPOLL_CTL_ADD, fd, &ev) == 0) {
                        mTrackedFds[fd] = path;
                        ALOGI("Attached to %s (%s)", path.c_str(), devName.c_str());
                        continue;
                    }
                }
            }
            close(fd);
        }
        closedir(dir);
    }

    void detachFd(int fd) {
        auto it = mTrackedFds.find(fd);
        if (it != mTrackedFds.end()) {
            ALOGI("Detached from %s", it->second.c_str());
            mTrackedFds.erase(it);
        }
        epoll_ctl(mEpollFd, EPOLL_CTL_DEL, fd, nullptr);
        close(fd);
    }

    void handleInputFd(int fd) {
        struct input_event ev {};
        while (true) {
            ssize_t r = read(fd, &ev, sizeof(ev));
            if (r < 0) {
                if (errno == EAGAIN || errno == EWOULDBLOCK) break;
                if (errno == EINTR) continue;
                detachFd(fd);
                break;
            }
            if (r != static_cast<ssize_t>(sizeof(ev))) break;

            if (ev.type == EV_KEY && ev.value == 1) {
                int32_t ms = durationForCode(ev.code);
                if (ms <= 0) continue;

                if (ev.code == kCodeWakeup || ev.code == kCodeWakeupKernel) {
                    int64_t now = nowMs();
                    if (mLastWakeMs >= 0 && (now - mLastWakeMs) < kWakeDedupMs) {
                        continue;
                    }
                    mLastWakeMs = now;
                }

                if (android::base::GetBoolProperty(kPropHapticEnabled, true)) {
                    mVibrator.vibrate(ms);
                }
            }
        }
    }

    int mEpollFd;
    int mInotifyFd;
    int64_t mLastWakeMs;
    std::unordered_map<int, std::string> mTrackedFds;
    VibratorClient mVibrator;
};

}  // namespace

int main() {
    ABinderProcess_setThreadPoolMaxThreadCount(0);
    InputWatcher watcher;
    if (!watcher.init()) {
        return 1;
    }
    ALOGI("fpc_hapticd started");
    watcher.run();
    return 0;
}
