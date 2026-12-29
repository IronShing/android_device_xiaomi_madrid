#
# Copyright (C) 2026 Evolution X (adapted from the LineageOS madrid device config)
#
# SPDX-License-Identifier: Apache-2.0
#
# Evolution X product for madrid, next to lineage_madrid.mk. Modelled on NX809J.

# Inherit from products. Most specific first.
$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit_only.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base_telephony.mk)

# Inherit from madrid device.
$(call inherit-product, device/xiaomi/madrid/device.mk)

# GApps variant, as on NX809J (NAMING TRAP: "Minimal" still ships Play Store + GMS Core + GSF):
#   MADRID_MINIMAL=true (default) -> MinimalGApps;  MADRID_MINIMAL=false -> FullGApps (Pixel tier)
MADRID_MINIMAL ?= true
# MADRID_MICROG=true -> de-Googled base + microG (microg.mk), no Google apps. Takes precedence
# over MADRID_MINIMAL, as on NX809J.
MADRID_MICROG ?= false
ifeq ($(MADRID_MICROG),true)
WITH_GMS := false
TARGET_USES_MINI_GAPPS := false
EVO_VERSION_SUFFIX := microG
else ifeq ($(MADRID_MINIMAL),true)
WITH_GMS := false
TARGET_USES_MINI_GAPPS := false
EVO_VERSION_SUFFIX := MinimalGApps
else
TARGET_USES_MINI_GAPPS := false
EVO_VERSION_SUFFIX := FullGApps
endif

# The three microG APKs are upstream release binaries and are not in the repository (GmsCore
# is over GitHub's file limit). microg/Android.bp names them for every variant, so stop here
# with instructions rather than with Soong's "source path does not exist".
ifeq ($(wildcard device/xiaomi/madrid/microg/prebuilt/MicroGGmsCore.apk),)
$(error madrid: microg/prebuilt/*.apk absent. Download the three microG APKs listed in device/xiaomi/madrid/microg/prebuilt/README.md (sha256 pinned there) before building any variant)
endif

# The owner's build leaves Basic Call Recorder out: the Dialer records calls itself (as on NX809J).
# Must be set before the common configuration is inherited.
ifeq ($(MADRID_PERSONAL),true)
TARGET_INCLUDE_BCR := false
# bcr.mk also relaxed the <uses-library> check, which the GMS prebuilts need.
RELAX_USES_LIBRARY_CHECK := true
endif

# Extras kept outside this repository (vendor/madrid-personal/extras.mk): Google's
# swipe-typing library, a PDF viewer and the Xiaomi stock camera. Every variant gets them
# when that directory is present; without it the build is plain and keeps Lineage Camelot.
MADRID_EXTRAS := false
ifneq ($(wildcard vendor/madrid-personal/extras.mk),)
MADRID_EXTRAS := true
# Camelot is replaced by that PDF viewer. Must be set before the common configuration.
TARGET_EXCLUDES_CAMELOT := true
endif

# Inherit the common configuration (EvoX keeps it under vendor/lineage).
$(call inherit-product, vendor/lineage/config/common_full_phone.mk)

ifeq ($(MADRID_MICROG),true)
# microG replaces GmsCore / GSF / Play Store entirely.
$(call inherit-product, device/xiaomi/madrid/microg.mk)
PRODUCT_PACKAGES += \
    Launcher3QuickStep \
    webview \
    Contacts \
    messaging \
    Etar \
    DeskClock \
    LatinIME \
    Dialer
else
# Google variants only: name Google's Speech Services as the on-device recognizer, so voice
# search in Maps / Waze works once the user installs it (harmless when it is absent).
PRODUCT_PACKAGE_OVERLAYS += device/xiaomi/madrid/overlay-gms
endif

ifeq ($(MADRID_MINIMAL)$(MADRID_MICROG),truefalse)
# MADRID_NOGAPPS=true leaves Google out altogether (the first test image was built that way).
ifneq ($(MADRID_NOGAPPS),true)
$(call inherit-product, device/xiaomi/madrid/gms_core.mk)
endif
PRODUCT_PACKAGES += \
    Launcher3QuickStep \
    webview \
    Contacts \
    messaging \
    Etar \
    DeskClock \
    LatinIME \
    Dialer
endif

## Device identifier
PRODUCT_DEVICE := madrid
PRODUCT_NAME := evolution_madrid
PRODUCT_BRAND := Xiaomi
PRODUCT_MODEL := 2611FPNFAG
PRODUCT_MANUFACTURER := Xiaomi

PRODUCT_BUILD_PROP_OVERRIDES += \
    DeviceProduct=madrid \
    SystemName=madrid \
    SystemDevice=madrid

PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.product.marketname=Xiaomi 18 Pro Max

BUILD_FINGERPRINT := Xiaomi/madrid_global/madrid:17/CP2A.260605.016/OS4.0.5.0.XEOMIXM:user/release-keys

# GMS
PRODUCT_GMS_CLIENTID_BASE := android-xiaomi

# MADRID_PERSONAL=true: the owner's own variant, Minimal plus the extras in
# vendor/madrid-personal (private, not part of this tree; see personal.mk there).
ifeq ($(MADRID_EXTRAS),true)
$(call inherit-product, vendor/madrid-personal/extras.mk)
endif

ifeq ($(MADRID_PERSONAL)$(MADRID_MICROG),truetrue)
$(error MADRID_PERSONAL and MADRID_MICROG cannot be combined)
endif
ifeq ($(MADRID_PERSONAL),true)
ifneq ($(wildcard vendor/madrid-personal/personal.mk),)
$(call inherit-product, vendor/madrid-personal/personal.mk)
PRODUCT_PACKAGES := $(filter-out Jelly, $(PRODUCT_PACKAGES))
EVO_VERSION_SUFFIX := Personal
else
$(error MADRID_PERSONAL=true needs vendor/madrid-personal)
endif
endif
