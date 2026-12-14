#
# Copyright (C) 2024 The Android Open Source Project
#
# SPDX-License-Identifier: Apache-2.0
#

DEVICE_PATH := device/sharp/Pucci

# Inherit from the proprietary version
include vendor/sharp/Pucci/BoardConfigVendor.mk

ALLOW_MISSING_DEPENDENCIES=true

# APEX
#OVERRIDE_TARGET_FLATTEN_APEX := true

# Bluetooth
BOARD_HAVE_BLUETOOTH_QCOM := true
#QCOM_BT_READ_ADDR_FROM_PROP := true

# Architecture
TARGET_ARCH := arm64
TARGET_ARCH_VARIANT := armv8-a
TARGET_CPU_ABI := arm64-v8a
TARGET_CPU_ABI2 :=
TARGET_CPU_VARIANT := generic
TARGET_CPU_VARIANT_RUNTIME := kryo385

TARGET_2ND_ARCH := arm
TARGET_2ND_ARCH_VARIANT := armv8-a
TARGET_2ND_CPU_ABI := armeabi-v7a
TARGET_2ND_CPU_ABI2 := armeabi
TARGET_2ND_CPU_VARIANT := generic
TARGET_2ND_CPU_VARIANT_RUNTIME := kryo385


# Bootloader
TARGET_BOOTLOADER_BOARD_NAME := Pucci
TARGET_NO_BOOTLOADER := true

# Dtbo
BOARD_KERNEL_SEPARATED_DTBO := true

# Display
TARGET_SCREEN_DENSITY := 480

# DRM
TARGET_ENABLE_MEDIADRM_64 := true

# Graphics
TARGET_USES_GRALLOC1 := true
TARGET_USES_HWC2 := true
TARGET_USES_ION := true
NUM_FRAMEBUFFER_SURFACE_BUFFERS := 3

# Kernel
BOARD_KERNEL_CMDLINE := \
	androidboot.configfs=true \
	androidboot.console=ttyMSM0 \
	androidboot.hardware=qcom \
	androidboot.selinux=permissive \
	androidboot.usbcontroller=a600000.dwc3 \
	ehci-hcd.park=3 \
	loop.max_part=7 \
	lpm_levels.sleep_disabled=1 \
	msm_rtb.filter=0x237 \
	service_locator.enable=1 \
	swiotlb=2048 \
	video=vfb:640x400,bpp=32,memsize=3072000 \
	androidboot.boot_devices=soc/1d84000.ufshc \
	androidboot.init_fatal_reboot_target=recovery \
	pucci_reboot_log=1

BOARD_KERNEL_BASE := 0x00000000
BOARD_KERNEL_PAGESIZE := 4096
BOARD_KERNEL_TAGS_OFFSET := 0x00000100
BOARD_RAMDISK_OFFSET := 0x01000000

BOARD_BOOTIMG_HEADER_VERSION := 1
BOARD_MKBOOTIMG_ARGS += --header_version $(BOARD_BOOTIMG_HEADER_VERSION)

BOARD_KERNEL_IMAGE_NAME := Image.gz-dtb
TARGET_KERNEL_ARCH := arm64
TARGET_KERNEL_VERSION := 4.19
TARGET_KERNEL_CONFIG := vendor/pucci_defconfig
TARGET_KERNEL_SOURCE := kernel/sharp/sdm845-4.19

TARGET_KERNEL_CLANG_COMPILE := true
TARGET_KERNEL_CLANG_PATH := $(abspath .)/prebuilts/clang/kernel/linux-x86/clang-r416183b
TARGET_KERNEL_ADDITIONAL_FLAGS := \
	HOST_LOADLIBES=-fuse-ld=lld \
	LD=ld.lld AR=llvm-ar NM=llvm-nm \
	OBJCOPY=llvm-objcopy OBJDUMP=llvm-objdump STRIP=llvm-strip

# OTA assert
TARGET_OTA_ASSERT_DEVICE := Pucci

# Partitions
BOARD_FLASH_BLOCK_SIZE := 262144 # (BOARD_KERNEL_PAGESIZE * 64)

BOARD_BOOTIMAGE_PARTITION_SIZE := 67108864
BOARD_DTBOIMG_PARTITION_SIZE := 8388608
BOARD_VBMETAIMAGE_PARTITION_SIZE := 65536

BOARD_PUCCI_PARTITION_LIST := odm product system vendor
BOARD_PARTITION_LIST := $(call to-upper, $(BOARD_PUCCI_PARTITION_LIST))
$(foreach p, $(BOARD_PARTITION_LIST), $(eval BOARD_$(p)IMAGE_FILE_SYSTEM_TYPE := ext4))
BOARD_SYSTEM_EXTIMAGE_FILE_SYSTEM_TYPE := ext4

# Dynamic partitions (retrofit) — super is carved out of the existing
# odm/product/system/vendor physical partitions, GPT stays untouched.
BOARD_SUPER_PARTITION_BLOCK_DEVICES := odm product system vendor
BOARD_SUPER_PARTITION_METADATA_DEVICE := system
BOARD_SUPER_PARTITION_ODM_DEVICE_SIZE := 536870912
BOARD_SUPER_PARTITION_PRODUCT_DEVICE_SIZE := 1610612736
BOARD_SUPER_PARTITION_SYSTEM_DEVICE_SIZE := 2684354560
BOARD_SUPER_PARTITION_VENDOR_DEVICE_SIZE := 1073741824
BOARD_SUPER_PARTITION_SIZE := 5905580032

BOARD_SUPER_PARTITION_GROUPS := sharp_dynamic_partitions
BOARD_SHARP_DYNAMIC_PARTITIONS_PARTITION_LIST := odm product system system_ext vendor
BOARD_SHARP_DYNAMIC_PARTITIONS_SIZE := 5901385728 # (BOARD_SUPER_PARTITION_SIZE - 4194304) 4MiB overhead

BOARD_USES_METADATA_PARTITION := true

TARGET_COPY_OUT_ODM := odm
TARGET_COPY_OUT_PRODUCT := product
TARGET_COPY_OUT_SYSTEM_EXT := system_ext
TARGET_COPY_OUT_VENDOR := vendor

# Prebuilt vendor
#BOARD_PREBUILT_VENDORIMAGE := device/sharp/Pucci-prebuilt/vendor.img
#BOARD_PREBUILT_ODMIMAGE := device/sharp/Pucci-prebuilt/odm.img

# Platform
TARGET_BOARD_PLATFORM := sdm845
TARGET_BOARD_PLATFORM_GPU := qcom-adreno630

# QCOM
BOARD_USES_QCOM_HARDWARE := true

# Recovery
BOARD_USES_RECOVERY_AS_BOOT := true
TARGET_NO_RECOVERY := true
TARGET_RECOVERY_FSTAB := $(DEVICE_PATH)/rootdir/etc/fstab.recovery
TARGET_RAMDISK_DEVICE_FSTAB := $(DEVICE_PATH)/rootdir/etc/fstab.qcom
TARGET_RECOVERY_PIXEL_FORMAT := BGRA_8888
TARGET_USERIMAGES_USE_EXT4 := true

# RenderScript

# Security patch level
VENDOR_SECURITY_PATCH := 2021-09-01

# Treble
BOARD_VNDK_VERSION := current
BOARD_VENDOR := sharp

# Verified Boot
BOARD_AVB_ENABLE := true
BOARD_AVB_MAKE_VBMETA_IMAGE_ARGS += --flags 3
BOARD_AVB_RECOVERY_KEY_PATH := external/avb/test/data/testkey_rsa2048.pem
BOARD_AVB_RECOVERY_ALGORITHM := SHA256_RSA2048
BOARD_AVB_RECOVERY_ROLLBACK_INDEX := $(PLATFORM_SECURITY_PATCH_TIMESTAMP)
BOARD_AVB_RECOVERY_ROLLBACK_INDEX_LOCATION := 2

# Properties
TARGET_ODM_PROP += $(DEVICE_PATH)/prop/odm.prop
TARGET_VENDOR_PROP += $(DEVICE_PATH)/prop/vendor.prop
TARGET_SYSTEM_EXT_PROP += $(DEVICE_PATH)/prop/system_ext.prop
TARGET_PRODUCT_PROP += $(DEVICE_PATH)/prop/product.prop

# HIDL
DEVICE_FRAMEWORK_COMPATIBILITY_MATRIX_FILE += \
    hardware/qcom-caf/common/vendor_framework_compatibility_matrix.xml \
    hardware/qcom-caf/common/vendor_framework_compatibility_matrix_legacy.xml \
    $(DEVICE_PATH)/device_framework_matrix.xml
DEVICE_MANIFEST_FILE := $(DEVICE_PATH)/manifest.xml
DEVICE_MATRIX_FILE := $(DEVICE_PATH)/compatibility_matrix.xml

# ANT+
BOARD_ANT_WIRELESS_DEVICE := "qualcomm-hidl"

# Audio
AUDIO_FEATURE_ENABLED_EXTENDED_COMPRESS_FORMAT := true
AUDIO_FEATURE_ENABLED_GEF_SUPPORT := true
BOARD_SUPPORTS_SOUND_TRIGGER := true
BOARD_USES_ALSA_AUDIO := true

# GPS
BOARD_VENDOR_QCOM_GPS_LOC_API_HARDWARE := default
BOARD_VENDOR_QCOM_LOC_PDK_FEATURE_SET := true

# Graphics
TARGET_USES_GRALLOC1 := true
TARGET_USES_HWC2 := true
TARGET_USES_ION := true

# QCOM
BOARD_USES_QCOM_HARDWARE := true
TARGET_FWK_SUPPORTS_FULL_VALUEADDS := true

# RIL
ENABLE_VENDOR_RIL_SERVICE := true

# SELinux
include device/qcom/sepolicy_vndr/SEPolicy.mk
SELINUX_IGNORE_NEVERALLOWS := true
BOARD_VENDOR_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/vendor
PRODUCT_PRIVATE_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/private
PRODUCT_PUBLIC_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/public

# Ignore overriding commands errors
BUILD_BROKEN_ELF_PREBUILT_PRODUCT_COPY_FILES := true
BUILD_BROKEN_DUP_RULES := true
BUILD_BROKEN_VENDOR_PROPERTY_NAMESPACE := true

# Double-tap to wake (SHTPS LPWG)
TARGET_TAP_TO_WAKE_NODE := /sys/kernel/shtps/shtpsif/lpwg_double_tap_enable

# Vendor AIDs (including vendor_nfc_uim for odm/bin/uimd)
TARGET_FS_CONFIG_GEN := $(DEVICE_PATH)/config.fs
