#
# Copyright (C) 2024-2026 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#

# Inherit from those products. Most specific first.
$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base_telephony.mk)

# Inherit from Pucci device
$(call inherit-product, device/sharp/Pucci/device.mk)

# Inherit some common Lineage stuff.
$(call inherit-product, vendor/lineage/config/common_full_phone.mk)

PRODUCT_NAME := lineage_Pucci
PRODUCT_DEVICE := Pucci
PRODUCT_MANUFACTURER := SHARP
PRODUCT_BRAND := SHARP
PRODUCT_MODEL := AQUOS R2 compact

PRODUCT_GMS_CLIENTID_BASE := android-sharp
