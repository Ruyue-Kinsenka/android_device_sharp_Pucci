#
# Copyright (C) 2026 Sharp AQUOS R2 Compact (Pucci) Open Source Project
#
# SPDX-License-Identifier: Apache-2.0
#

# Standalone pure AOSP target (zero custom ROM dependencies)
$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base_telephony.mk)
$(call inherit-product, device/sharp/Pucci/device.mk)

PRODUCT_DEVICE := Pucci
PRODUCT_NAME := aosp_Pucci
PRODUCT_BRAND := SHARP
PRODUCT_MODEL := 803SH
PRODUCT_MANUFACTURER := SHARP

PRODUCT_GMS_CLIENTID_BASE := android-sharp
