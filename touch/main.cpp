/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

// The stock framework tells the touch HAL which modes to run through
// vendor.xiaomi.hw.touchfeature.ITouchFeature. LineageOS has no such client, and two of the
// modes are needed for the phone to work as expected:
//   mode 10, Touch_Fod_Enable: the panel reports the finger-down event the under-display
//            fingerprint sensor waits for
//   mode 14, Touch_Doubletap_Mode: double tap sends KEY_WAKEUP
// The interface is not built here (the HAL comes from the stock vendor image), so this sends
// the one call it needs by number: transaction 9 = setModeValue(touchId, mode, value).

#define LOG_TAG "madrid_touchmodes"

#include <android-base/logging.h>
#include <android/binder_ibinder.h>
#include <android/binder_manager.h>
#include <android/binder_parcel.h>

namespace {

const char* const kInstance = "vendor.xiaomi.hw.touchfeature.ITouchFeature/default";
const char* const kDescriptor = "vendor.xiaomi.hw.touchfeature.ITouchFeature";
const transaction_code_t kSetModeValue = 9;
const int32_t kPrimaryTouch = 0;
const int32_t kModeFodEnable = 10;
const int32_t kModeDoubleTap = 14;

void* onCreate(void*) {
    return nullptr;
}
void onDestroy(void*) {}
binder_status_t onTransact(AIBinder*, transaction_code_t, const AParcel*, AParcel*) {
    return STATUS_UNKNOWN_TRANSACTION;
}

bool setMode(AIBinder* hal, int32_t mode, int32_t value) {
    AParcel* in = nullptr;
    binder_status_t status = AIBinder_prepareTransaction(hal, &in);
    if (status != STATUS_OK) {
        LOG(ERROR) << "prepare failed for mode " << mode << ": " << status;
        return false;
    }
    AParcel_writeInt32(in, kPrimaryTouch);
    AParcel_writeInt32(in, mode);
    AParcel_writeInt32(in, value);
    AParcel* out = nullptr;
    status = AIBinder_transact(hal, kSetModeValue, &in, &out, 0);
    AParcel_delete(out);
    if (status != STATUS_OK) {
        LOG(ERROR) << "setModeValue(" << mode << ", " << value << ") failed: " << status;
        return false;
    }
    LOG(INFO) << "touch mode " << mode << " = " << value;
    return true;
}

}  // namespace

int main() {
    AIBinder* hal = AServiceManager_waitForService(kInstance);
    if (hal == nullptr) {
        LOG(ERROR) << kInstance << " not found";
        return 1;
    }
    AIBinder_Class* clazz = AIBinder_Class_define(kDescriptor, onCreate, onDestroy, onTransact);
    if (clazz == nullptr || !AIBinder_associateClass(hal, clazz)) {
        LOG(ERROR) << "the service is not a " << kDescriptor;
        return 1;
    }
    bool ok = setMode(hal, kModeFodEnable, 1);
    ok = setMode(hal, kModeDoubleTap, 1) && ok;
    AIBinder_decStrong(hal);
    return ok ? 0 : 1;
}
