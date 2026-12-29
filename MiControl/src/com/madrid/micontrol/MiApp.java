/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.madrid.micontrol;

import android.app.Application;
import android.util.Log;

/** The persistent process: the system starts it at boot and starts it again if it dies. */
public class MiApp extends Application {
    static final String TAG = "MiControl";

    @Override
    public void onCreate() {
        super.onCreate();
        keepMainThreadAlive();
        try {
            RearNotifications.ensureEnabled(this);
        } catch (Throwable t) {
            Log.e(TAG, "notification access not granted", t);
        }
        try {
            LogCapture.start(this);
        } catch (Throwable t) {
            Log.e(TAG, "log capture not started", t);
        }
        try {
            RearScreen.start(this);
        } catch (Throwable t) {
            // Never take the process down at start: a persistent app that crashes in a loop
            // can send the phone to recovery.
            Log.e(TAG, "rear screen not started", t);
        }
        // After the rear screen, and each on its own: none of these may keep another, or the
        // process, from starting.
        try {
            PrivacyGuard.start(this);
        } catch (Throwable t) {
            Log.e(TAG, "privacy guard not started", t);
        }
        try {
            CarModeWatcher.start(this);
        } catch (Throwable t) {
            Log.e(TAG, "Android Auto not watched", t);
        }
        try {
            OtpSms.start(this);
        } catch (Throwable t) {
            Log.e(TAG, "SMS code detection not started", t);
        }
        try {
            AnimationDefaults.applyOnce(this);
        } catch (Throwable t) {
            Log.e(TAG, "animation default not applied", t);
        }
        try {
            CameraOffline.start(this);
        } catch (Throwable t) {
            Log.e(TAG, "camera network block not applied", t);
        }
        try {
            ExternalDisplay.start(this);
        } catch (Throwable t) {
            Log.e(TAG, "external display not watched", t);
        }
    }

    /**
     * A persistent system app that dies in a loop can send the phone to recovery. An exception
     * on the main thread is logged and the loop taken up again; after a few of them the process
     * is left to die after all, so a truly broken state does not spin forever unseen.
     */
    private void keepMainThreadAlive() {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            int failures = 0;
            while (true) {
                try {
                    android.os.Looper.loop();
                    return;
                } catch (Throwable t) {
                    Log.e(TAG, "main thread exception " + (++failures), t);
                    if (failures >= 20) throw new RuntimeException(t);
                }
            }
        });
    }
}
