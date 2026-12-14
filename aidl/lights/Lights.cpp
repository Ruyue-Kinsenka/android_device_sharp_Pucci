/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "android.hardware.lights-service.sharp"

#include "Lights.h"

#include <android-base/file.h>
#include <android-base/logging.h>
#include <android-base/parseint.h>
#include <android-base/strings.h>
#include <unistd.h>

namespace aidl::android::hardware::light {

namespace {
constexpr const char* kPanelBacklightDir = "/sys/class/backlight/panel0-backlight";
constexpr const char* kFallbackBacklightDir = "/sys/class/leds/lcd-backlight";
constexpr const char* kLegacyBacklightDir = "/sys/class/backlight/backlight";
constexpr const char* kRedLedDir = "/sys/class/leds/red";
constexpr const char* kGreenLedDir = "/sys/class/leds/green";
constexpr const char* kBlueLedDir = "/sys/class/leds/blue";

constexpr int32_t kLightIdBacklight = static_cast<int32_t>(LightType::BACKLIGHT);
constexpr int32_t kLightIdBattery = static_cast<int32_t>(LightType::BATTERY);
constexpr int32_t kLightIdNotifications = static_cast<int32_t>(LightType::NOTIFICATIONS);
constexpr int32_t kLightIdAttention = static_cast<int32_t>(LightType::ATTENTION);
}  // namespace

Lights::Lights() : mMaxBrightness(255), mMaxBrightnessRead(false), mHasRgb(false) {
    if (access((std::string(kPanelBacklightDir) + "/brightness").c_str(), F_OK) == 0) {
        mBacklightPath = kPanelBacklightDir;
    } else if (access((std::string(kFallbackBacklightDir) + "/brightness").c_str(), F_OK) == 0) {
        mBacklightPath = kFallbackBacklightDir;
    } else if (access((std::string(kLegacyBacklightDir) + "/brightness").c_str(), F_OK) == 0) {
        mBacklightPath = kLegacyBacklightDir;
    }
    if (!mBacklightPath.empty()) {
        int val = readInt(mBacklightPath + "/max_brightness", -1);
        if (val > 0) {
            mMaxBrightness = val;
            mMaxBrightnessRead = true;
        }
    }
    mHasRgb = (access((std::string(kRedLedDir) + "/brightness").c_str(), F_OK) == 0 &&
               access((std::string(kGreenLedDir) + "/brightness").c_str(), F_OK) == 0 &&
               access((std::string(kBlueLedDir) + "/brightness").c_str(), F_OK) == 0);
    LOG(INFO) << "Sharp Lights AIDL initialized: backlight=" << mBacklightPath
              << " max=" << mMaxBrightness << " rgb=" << mHasRgb;
}

uint32_t Lights::rgbToBrightness(const HwLightState& state) {
    uint32_t color = static_cast<uint32_t>(state.color) & 0x00ffffff;
    return ((77 * ((color >> 16) & 0xff)) + (150 * ((color >> 8) & 0xff)) +
            (29 * (color & 0xff))) >> 8;
}

bool Lights::writeStr(const std::string& path, const std::string& val) {
    if (!::android::base::WriteStringToFile(val, path)) {
        PLOG(WARNING) << "Failed writing '" << val << "' to " << path;
        return false;
    }
    return true;
}

int Lights::readInt(const std::string& path, int fallback) {
    std::string content;
    if (!::android::base::ReadFileToString(path, &content)) {
        return fallback;
    }
    int value = fallback;
    if (!::android::base::ParseInt(::android::base::Trim(content), &value)) {
        return fallback;
    }
    return value;
}

void Lights::setBacklight(const HwLightState& state) {
    if (mBacklightPath.empty()) return;
    if (!mMaxBrightnessRead) {
        int val = readInt(mBacklightPath + "/max_brightness", -1);
        if (val > 0) {
            mMaxBrightness = val;
            mMaxBrightnessRead = true;
        }
    }
    uint32_t brightness = rgbToBrightness(state);
    uint32_t scaled = (brightness * static_cast<uint32_t>(mMaxBrightness)) / 255U;
    writeStr(mBacklightPath + "/brightness", std::to_string(scaled));
}

void Lights::setRgbLed(const HwLightState& state) {
    if (!mHasRgb) return;
    uint32_t color = static_cast<uint32_t>(state.color);
    uint32_t red = (color >> 16) & 0xff;
    uint32_t green = (color >> 8) & 0xff;
    uint32_t blue = color & 0xff;

    const bool blink = (state.flashMode == FlashMode::TIMED &&
                        state.flashOnMs > 0 && state.flashOffMs > 0);
    auto applyChannel = [blink](const char* dir, uint32_t val) {
        std::string blinkPath = std::string(dir) + "/blink";
        if (access(blinkPath.c_str(), W_OK) == 0) {
            writeStr(blinkPath, "0");
        }
        writeStr(std::string(dir) + "/brightness", std::to_string(val));
        if (blink && val > 0 && access(blinkPath.c_str(), W_OK) == 0) {
            writeStr(blinkPath, "1");
        }
    };
    applyChannel(kRedLedDir, red);
    applyChannel(kGreenLedDir, green);
    applyChannel(kBlueLedDir, blue);
}

void Lights::updateRgbLocked() {
    if (mAttentionState.color & 0x00ffffff) {
        setRgbLed(mAttentionState);
    } else if (mNotifState.color & 0x00ffffff) {
        setRgbLed(mNotifState);
    } else {
        setRgbLed(mBatteryState);
    }
}

ndk::ScopedAStatus Lights::setLightState(int32_t id, const HwLightState& state) {
    std::lock_guard<std::mutex> lock(mLock);
    switch (id) {
        case kLightIdBacklight:
            setBacklight(state);
            return ndk::ScopedAStatus::ok();
        case kLightIdBattery:
            mBatteryState = state;
            updateRgbLocked();
            return ndk::ScopedAStatus::ok();
        case kLightIdNotifications:
            mNotifState = state;
            updateRgbLocked();
            return ndk::ScopedAStatus::ok();
        case kLightIdAttention:
            mAttentionState = state;
            updateRgbLocked();
            return ndk::ScopedAStatus::ok();
        default:
            return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }
}

ndk::ScopedAStatus Lights::getLights(std::vector<HwLight>* types) {
    types->clear();
    if (!mBacklightPath.empty()) {
        types->push_back({.id = kLightIdBacklight, .ordinal = 0, .type = LightType::BACKLIGHT});
    }
    if (mHasRgb) {
        types->push_back({.id = kLightIdBattery, .ordinal = 0, .type = LightType::BATTERY});
        types->push_back({.id = kLightIdNotifications, .ordinal = 0, .type = LightType::NOTIFICATIONS});
        types->push_back({.id = kLightIdAttention, .ordinal = 0, .type = LightType::ATTENTION});
    }
    return ndk::ScopedAStatus::ok();
}

}  // namespace aidl::android::hardware::light
