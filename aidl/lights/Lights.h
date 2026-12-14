/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <aidl/android/hardware/light/BnLights.h>
#include <mutex>
#include <string>
#include <vector>

namespace aidl::android::hardware::light {

class Lights : public BnLights {
  public:
    Lights();

    ndk::ScopedAStatus setLightState(int32_t id, const HwLightState& state) override;
    ndk::ScopedAStatus getLights(std::vector<HwLight>* types) override;

  private:
    void setBacklight(const HwLightState& state);
    void setRgbLed(const HwLightState& state);
    void updateRgbLocked();
    static uint32_t rgbToBrightness(const HwLightState& state);
    static bool writeStr(const std::string& path, const std::string& val);
    static int readInt(const std::string& path, int fallback);

    std::mutex mLock;
    std::string mBacklightPath;
    int mMaxBrightness;
    bool mMaxBrightnessRead;
    bool mHasRgb;

    HwLightState mBatteryState{};
    HwLightState mNotifState{};
    HwLightState mAttentionState{};
};

}  // namespace aidl::android::hardware::light
