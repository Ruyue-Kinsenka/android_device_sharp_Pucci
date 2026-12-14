#
# Copyright (C) 2026 Sharp AQUOS R2 Compact (Pucci) Open Source Project
#
# SPDX-License-Identifier: Apache-2.0
#

# Inherit standalone pure AOSP base
$(call inherit-product, device/sharp/Pucci/aosp_Pucci.mk)

# Enable Miku UI GMS (vendor/gapps)
MIKU_GAPPS := true

# Inherit Miku UI product configuration
$(call inherit-product, vendor/miku/build/product/miku_product_phone.mk)

PRODUCT_NAME := miku_Pucci
