/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

// Charging control for the Xiaomi 18 Pro Max (madrid): LIMIT mode only.
//
// The kernel's smart_charge driver holds the battery at soc_limit by itself (a plain
// percentage, 0 = no limit; found and proven on the phone 2026-12-26), so this service only
// writes the number. The node forgets it at every boot; LineageOS' health service sets the
// limit again once it has started.

#define LOG_TAG "vendor.lineage.health-service.madrid"

#include <aidl/vendor/lineage/health/BnChargingControl.h>
#include <aidl/vendor/lineage/health/ChargingControlSupportedMode.h>
#include <aidl/vendor/lineage/health/ChargingLimitInfo.h>
#include <android-base/file.h>
#include <android-base/logging.h>
#include <android-base/parseint.h>
#include <android-base/strings.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>

#include <mutex>
#include <string>

namespace aidl::vendor::lineage::health {

static constexpr const char* kLimitNode = "/sys/devices/platform/soc/soc:smart_charge/soc_limit";

struct ChargingControl : public BnChargingControl {
    ndk::ScopedAStatus getChargingEnabled(bool* /* _aidl_return */) override {
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }

    ndk::ScopedAStatus setChargingEnabled(bool /* enabled */) override {
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }

    ndk::ScopedAStatus setChargingDeadline(int64_t /* deadline */) override {
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }

    ndk::ScopedAStatus getChargingDeadline(int64_t* /* _aidl_return */) override {
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }

    ndk::ScopedAStatus getSupportedMode(int* _aidl_return) override {
        *_aidl_return = static_cast<int>(ChargingControlSupportedMode::LIMIT);
        return ndk::ScopedAStatus::ok();
    }

    ndk::ScopedAStatus getChargingLimit(ChargingLimitInfo* _aidl_return) override {
        std::lock_guard<std::mutex> lock(mLock);
        std::string content;
        int value = 0;
        if (!android::base::ReadFileToString(kLimitNode, &content, true) ||
            !android::base::ParseInt(android::base::Trim(content), &value)) {
            LOG(ERROR) << "Failed to read " << kLimitNode << ": " << strerror(errno);
            return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
        }
        // 0 is the kernel's "no limit".
        if (value <= 0 || value >= 100) {
            _aidl_return->min = 0;
            _aidl_return->max = 100;
        } else {
            _aidl_return->max = value;
            _aidl_return->min = mMin >= 0 && mMin <= value ? mMin : value;
        }
        return ndk::ScopedAStatus::ok();
    }

    ndk::ScopedAStatus setChargingLimit(const ChargingLimitInfo& limit) override {
        std::lock_guard<std::mutex> lock(mLock);
        const int value = limit.max >= 100 || limit.max <= 0 ? 0 : static_cast<int>(limit.max);
        if (!android::base::WriteStringToFile(std::to_string(value), kLimitNode, true)) {
            LOG(ERROR) << "Failed to write " << value << " to " << kLimitNode << ": "
                       << strerror(errno);
            return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
        }
        // The kernel picks its own point to resume at; the lower bound is only remembered.
        mMin = static_cast<int>(limit.min);
        LOG(INFO) << "charge limit set to " << value << (value == 0 ? " (off)" : "%");
        return ndk::ScopedAStatus::ok();
    }

  private:
    std::mutex mLock;
    int mMin = -1;
};

}  // namespace aidl::vendor::lineage::health

using ::aidl::vendor::lineage::health::ChargingControl;

int main() {
    ABinderProcess_setThreadPoolMaxThreadCount(0);
    std::shared_ptr<ChargingControl> cc = ndk::SharedRefBase::make<ChargingControl>();

    const std::string instance = std::string() + ChargingControl::descriptor + "/default";
    binder_status_t status = AServiceManager_addService(cc->asBinder().get(), instance.c_str());
    CHECK_EQ(status, STATUS_OK);

    ABinderProcess_joinThreadPool();
    return EXIT_FAILURE;  // should not reach
}
