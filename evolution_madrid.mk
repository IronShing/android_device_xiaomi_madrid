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
ifeq ($(MADRID_MINIMAL),true)
WITH_GMS := false
TARGET_USES_MINI_GAPPS := false
EVO_VERSION_SUFFIX := MinimalGApps
else
TARGET_USES_MINI_GAPPS := false
EVO_VERSION_SUFFIX := FullGApps
endif

# The owner's build leaves Basic Call Recorder out: the Dialer records calls itself (as on NX809J).
# Must be set before the common configuration is inherited.
ifeq ($(MADRID_PERSONAL),true)
TARGET_INCLUDE_BCR := false
# bcr.mk also relaxed the <uses-library> check, which the GMS prebuilts need.
RELAX_USES_LIBRARY_CHECK := true
# ... and Lineage Camelot, replaced by the PDF viewer in vendor/madrid-personal.
TARGET_EXCLUDES_CAMELOT := true
endif

# Inherit the common configuration (EvoX keeps it under vendor/lineage).
$(call inherit-product, vendor/lineage/config/common_full_phone.mk)

ifeq ($(MADRID_MINIMAL),true)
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
ifeq ($(MADRID_PERSONAL),true)
ifneq ($(wildcard vendor/madrid-personal/personal.mk),)
$(call inherit-product, vendor/madrid-personal/personal.mk)
PRODUCT_PACKAGES := $(filter-out Jelly, $(PRODUCT_PACKAGES))
EVO_VERSION_SUFFIX := Personal
else
$(error MADRID_PERSONAL=true needs vendor/madrid-personal)
endif
endif
