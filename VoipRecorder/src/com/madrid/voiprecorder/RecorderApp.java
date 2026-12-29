/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.madrid.voiprecorder;

import android.app.Application;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

/**
 * The app's process is marked android:persistent in the manifest, so the system keeps it
 * resident with no notification, no foreground service and no per-notification wake-ups.
 *
 * Nothing runs while idle. Detection is a single AppOps active-mic callback that fires only
 * when some app starts or stops using the microphone (see CallDetector), and only once the
 * user has turned recording on. A persistent process is also exempt from the limits on
 * starting a foreground service and using the microphone from the background, so the
 * recording service can be started straight from that callback. Only an actual call raises a
 * microphone foreground service and its notification, and only for its duration.
 *
 * The switches are in Mi Control; they arrive here as Settings.Secure changes.
 */
public class RecorderApp extends Application {
    private static final String TAG = "VoipRecorder";

    @Override public void onCreate() {
        super.onCreate();
        // A persistent app that crashes at start in a loop can send the phone to recovery:
        // nothing here may throw.
        try {
            CallDetector.get(this).sync();   // arms the watcher only if the user enabled recording
            final ContentObserver obs = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override public void onChange(boolean self, Uri uri) {
                    try {
                        CallDetector.get(RecorderApp.this).sync();
                    } catch (Throwable t) {
                        Log.e(TAG, "detector sync failed", t);
                    }
                }
            };
            getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor(Prefs.SECURE_ENABLED), false, obs);
        } catch (Throwable t) {
            Log.e(TAG, "detector init failed", t);
        }
    }
}
