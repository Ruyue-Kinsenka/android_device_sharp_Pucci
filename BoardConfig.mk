#
# Copyright (C) 2024-2026 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#

# Inherit from sharp sdm845-common
include device/sharp/sdm845-common/BoardConfigCommon.mk

DEVICE_PATH := device/sharp/Pucci

# Bootloader
TARGET_BOOTLOADER_BOARD_NAME := Pucci

# Display
TARGET_SCREEN_DENSITY := 480

# Double-tap to wake (SHTPS LPWG)
TARGET_TAP_TO_WAKE_NODE := /sys/kernel/shtps/shtpsif/lpwg_double_tap_enable

# HIDL / VINTF
DEVICE_MANIFEST_FILE += $(DEVICE_PATH)/manifest.xml

# Kernel
TARGET_KERNEL_CONFIG := vendor/pucci_defconfig

# OTA assert
TARGET_OTA_ASSERT_DEVICE := Pucci

# Partitions (retrofit dynamic partitions carved from odm/product/system/vendor)
BOARD_SUPER_PARTITION_BLOCK_DEVICES := odm product system vendor
BOARD_SUPER_PARTITION_METADATA_DEVICE := system
BOARD_SUPER_PARTITION_ODM_DEVICE_SIZE := 536870912
BOARD_SUPER_PARTITION_PRODUCT_DEVICE_SIZE := 1610612736
BOARD_SUPER_PARTITION_SYSTEM_DEVICE_SIZE := 2684354560
BOARD_SUPER_PARTITION_VENDOR_DEVICE_SIZE := 1073741824
BOARD_SUPER_PARTITION_SIZE := 5905580032

BOARD_SUPER_PARTITION_GROUPS := sharp_dynamic_partitions
BOARD_SHARP_DYNAMIC_PARTITIONS_PARTITION_LIST := odm product system system_ext vendor
BOARD_SHARP_DYNAMIC_PARTITIONS_SIZE := 5901385728 # (BOARD_SUPER_PARTITION_SIZE - 4194304)

# Properties
TARGET_ODM_PROP += $(DEVICE_PATH)/odm.prop
TARGET_PRODUCT_PROP += $(DEVICE_PATH)/product.prop
TARGET_VENDOR_PROP += $(DEVICE_PATH)/vendor.prop

# Sepolicy
BOARD_VENDOR_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/vendor

# Inherit from the proprietary version
include vendor/sharp/Pucci/BoardConfigVendor.mk
