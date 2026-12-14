#!/usr/bin/env -S PYTHONPATH=../../../tools/extract-utils python3
#
# SPDX-FileCopyrightText: 2024-2026 The LineageOS Project
# SPDX-License-Identifier: Apache-2.0
#

from extract_utils.fixups_blob import (
    blob_fixup,
    blob_fixups_user_type,
)
from extract_utils.fixups_lib import (
    lib_fixups,
    lib_fixups_user_type,
)
from extract_utils.main import (
    ExtractUtils,
    ExtractUtilsModule,
)

namespace_imports = [
    'device/sharp/sdm845-common',
    'hardware/qcom-caf/sdm845',
    'hardware/sharp',
    'vendor/sharp/sdm845-common',
]


def lib_fixup_odm_suffix(lib: str, partition: str, *args, **kwargs):
    return f'{lib}_{partition}' if partition in ('vendor', 'odm') else None


lib_fixups: lib_fixups_user_type = {
    **lib_fixups,
    (
        'libshdarea',
    ): lib_fixup_odm_suffix,
}

blob_fixups: blob_fixups_user_type = {
    'vendor/etc/init/android.hardware.biometrics.fingerprint@2.1-service.sharp.rc': blob_fixup()
        .regex_replace('@2.1-service\n', '@2.1-service.sharp\n'),
    (
        'vendor/lib64/camera/components/com.vidhance.node.processing.so',
        'vendor/lib64/hw/camera.qcom.so',
        'vendor/lib64/libvidhance.so',
    ): blob_fixup()
        .add_needed('libcamera_shim_sharp.so'),
}  # fmt: skip

module = ExtractUtilsModule(
    'Pucci',
    'sharp',
    blob_fixups=blob_fixups,
    lib_fixups=lib_fixups,
    namespace_imports=namespace_imports,
)

if __name__ == '__main__':
    utils = ExtractUtils.device_with_common(
        module, 'sdm845-common', module.vendor
    )
    utils.run()
