LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)

LOCAL_SRC_FILES := libshim.cpp
LOCAL_C_INCLUDES += bionic/libc/kernel/uapi 
LOCAL_C_INCLUDES += bionic/libc/kernel/uapi/asm-arm64

LOCAL_CFLAGS += -Wall -O3 -fno-strict-aliasing
LOCAL_LDFLAGS += -Wl,--no-undefined

LOCAL_SHARED_LIBRARIES := liblog libutils
LOCAL_MODULE := libshim
LOCAL_MODULE_TAGS := optional
LOCAL_PROPRIETARY_MODULE := true
LOCAL_MULTILIB := both

LOCAL_ARM_MODE := arm
LOCAL_ARM_NEON := true 

include $(BUILD_SHARED_LIBRARY)