#
# Copyright (C) 2026 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#

# Stage 1 bring-up: LineageOS builds system, system_ext and product only.
# vendor, odm, vendor_dlkm, system_dlkm, mi_ext and the whole boot chain
# (boot/init_boot/vendor_boot/dtbo) stay stock HyperOS 4 (Global OS4.0.5.0.XEOMIXM),
# repacked into super by scripts/build_super.sh. Same approach as NX809J.

# Virtual A/B (stock super: virtual_ab_device, 3 metadata slots)
$(call inherit-product, $(SRC_TARGET_DIR)/product/virtual_ab_ota/vabc_features.mk)

# Storage
$(call inherit-product, $(SRC_TARGET_DIR)/product/emulated_storage.mk)

# Dalvik heap (16 GB RAM class)
$(call inherit-product, frameworks/native/build/phone-xhdpi-6144-dalvik-heap.mk)

# Generic ramdisk (init_boot)
$(call inherit-product, $(SRC_TARGET_DIR)/product/generic_ramdisk.mk)

# Shipping API: stock is HyperOS 4 on Android 17, board API 202604
BOARD_SHIPPING_API_LEVEL := 202604
PRODUCT_SHIPPING_API_LEVEL := 37

# AAPT
PRODUCT_AAPT_CONFIG := normal
PRODUCT_AAPT_PREF_CONFIG := xxhdpi

# Characteristics
PRODUCT_CHARACTERISTICS := nosdcard

# Dynamic partitions
PRODUCT_USE_DYNAMIC_PARTITIONS := true

# Fastbootd
PRODUCT_PACKAGES += \
    fastbootd

# Overlays (in /product: this tree does not build vendor or odm)
PRODUCT_PACKAGES += \
    FrameworksResMadrid \
    SystemUIResMadrid \
    TelephonyResMadrid \
    CarrierConfigResMadrid

# Build-time overlay for lineage-sdk (charging control defaults)
DEVICE_PACKAGE_OVERLAYS += $(LOCAL_PATH)/overlay

# Charging control: limit mode over the kernel's smart_charge soc_limit node
PRODUCT_PACKAGES += \
    vendor.lineage.health-service.madrid \
    madrid_touchmodes

# Rear display touch orientation
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/idc/Xiaomi_Touch_Input_1.idc:$(TARGET_COPY_OUT_PRODUCT)/usr/idc/Xiaomi_Touch_Input_1.idc

# Side "AI" key: mapped to MACRO_1; a double press toggles the torch
# (persist.sys.side_key_torch overrides).
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/keylayout/gpio-keys.kl:$(TARGET_COPY_OUT_PRODUCT)/usr/keylayout/gpio-keys.kl
PRODUCT_PRODUCT_PROPERTIES += \
    ro.config.side_key_torch=true

# Soong namespaces
PRODUCT_SOONG_NAMESPACES += \
    $(LOCAL_PATH)

# Stock config files that live in /product; the import script also adds the rear panel's
# auto-brightness curve (configs/displayconfig/rear_autobrightness.diff)
# (scripts/import_stock_configs.sh)
$(call inherit-product-if-exists, vendor/xiaomi/madrid/madrid-vendor.mk)

# Rear display: the touch reader Mi Control uses for double tap while the panel is off
# (rear/input). The sysconfig and default-permission files copied further down still name the
# Magic Rear package of earlier test builds; they are inert and stay only so that this tree
# reproduces the released image.
PRODUCT_PACKAGES += \
    madrid_rear_input

# MADRID_GAPPS=true: the Google variant. MindTheGapps (vendor/gapps, not part of this tree)
# as its own makefile lists it; WITH_GMS stays off, so the LineageOS apps are kept.
ifeq ($(MADRID_GAPPS),true)
$(call inherit-product, vendor/gapps/arm64/arm64-vendor.mk)
endif

# MADRID_NO_MICONTROL=true: a private diagnostic image without Mi Control.
ifneq ($(MADRID_NO_MICONTROL),true)
PRODUCT_PACKAGES += \
    MiControl

# VoIP call recorder: its switches are in Mi Control, and it records nothing until one is
# turned on there.
PRODUCT_PACKAGES += \
    MadridVoipRecorder
endif

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/displayconfig/display_layout_configuration.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_layout_configuration.xml \
    $(LOCAL_PATH)/configs/sysconfig/magicrear.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/sysconfig/magicrear.xml

# Device init: ATEL-ready sender for incoming SMS (see the file)
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/init/init.madrid.rc:$(TARGET_COPY_OUT_PRODUCT)/etc/init/init.madrid.rc

# Test-only: pre-authorised adb. Set MADRID_TEST_ADB_KEYS to a file of adb public keys
# (one per line). /adb_keys is a symlink to /product/etc/security/adb_keys.
# NEVER publish an image built with this: every phone running it trusts those keys.
# MADRID_RELEASE=true marks a build meant for other people: it refuses the test-only switch.
ifeq ($(MADRID_RELEASE),true)
ifneq ($(MADRID_TEST_ADB_KEYS),)
$(error MADRID_RELEASE and MADRID_TEST_ADB_KEYS cannot be combined: a release must not carry adb keys)
endif
endif
ifneq ($(MADRID_TEST_ADB_KEYS),)
PRODUCT_COPY_FILES += \
    $(MADRID_TEST_ADB_KEYS):$(TARGET_COPY_OUT_PRODUCT)/etc/security/adb_keys \
    $(LOCAL_PATH)/configs/init/init.madrid.testadb.rc:$(TARGET_COPY_OUT_PRODUCT)/etc/init/init.madrid.testadb.rc
endif

# Stock product partition identifies itself as "miproduct"; the stock camera HAL reads this
PRODUCT_PRODUCT_PROPERTIES += \
    ro.product.product.device=miproduct

# LE Audio (LC3): show the A2DP <-> LE Audio switcher for dual-mode earbuds (same as NX809J).
# The LE Audio profiles are already enabled; without this the per-device policy stays forbidden.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.bluetooth.leaudio_switcher.supported=true

# Call audio + IMS
$(call inherit-product, device/xiaomi/madrid/radio.mk)


# Rear Display Service: runtime permission granted by default
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/rear/madrid-rear-default-permissions.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/default-permissions/madrid-rear-default-permissions.xml
