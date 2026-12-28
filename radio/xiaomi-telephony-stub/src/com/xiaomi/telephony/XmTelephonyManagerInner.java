/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.telephony;

import android.os.ResultReceiver;

/**
 * Stub of Xiaomi's framework class. The stock qcrilmsgtunnel app references it on its "Hyper AIDL"
 * paths; there is no Xiaomi telephony service here, so every call reports failure.
 */
public class XmTelephonyManagerInner {
    private static final XmTelephonyManagerInner sInstance = new XmTelephonyManagerInner();

    public static XmTelephonyManagerInner getDefault() {
        return sInstance;
    }

    public byte[] sendCommMsgSync(int phoneId, int type, byte[] data) {
        return null;
    }

    public boolean sendCommMsg(int phoneId, int type, byte[] data, ResultReceiver receiver) {
        return false;
    }

    public boolean registerCommMsgCallback(int phoneId, int msgId, CommMsgCallback callback) {
        return false;
    }

    public boolean unRegisterCommMsgCallback(int phoneId, int msgId, CommMsgCallback callback) {
        return false;
    }
}
