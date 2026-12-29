package com.madrid.micontrol;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.net.NetworkPolicyManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

/**
 * Keeps Xiaomi's camera app off the network. The app is shipped unmodified, with its analytics,
 * push, cloud-config and self-update code inside; none of that is needed to take pictures. While
 * the switch is on (the default) the app's uid has the reject-all network policy and the
 * components that only exist to phone home are disabled. Off restores both.
 */
final class CameraOffline {
    static final String PKG = "com.android.camera";
    /** Settings.Secure, 1 = keep the camera offline (default). */
    static final String KEY = "mi_camera_offline";

    /** Leaf components only: nothing the capture or photo-processing path binds to. */
    private static final String[] COMPONENTS = {
        "com.android.camera.statistic.SettingUploadJobService",
        "com.miui.camerainfra.cloudconfig.push.global.FcmMessagingService",
        "com.google.firebase.messaging.FirebaseMessagingService",
        "com.google.firebase.iid.FirebaseInstanceIdReceiver",
        "com.miui.global.module_push.FirebaseMessagingService",
        "com.miui.global.module_push.jobservice.NotificationJobService",
        "com.miui.global.module_push.notification.NotificationCancelReceiver",
        "com.market.sdk.DownloadCompleteReceiver",
        "com.iqiyi.android.qigsaw.core.splitrequest.splitinfo.SplitUpdateService",
        "com.google.android.datatransport.runtime.scheduling.jobscheduling.JobInfoSchedulerService",
        "com.google.android.datatransport.runtime.scheduling.jobscheduling"
                + ".AlarmManagerSchedulerBroadcastReceiver",
    };

    static boolean wanted(Context c) {
        return Settings.Secure.getInt(c.getContentResolver(), KEY, 1) != 0;
    }

    static boolean installed(Context c) {
        try {
            c.getPackageManager().getApplicationInfo(PKG, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static void start(Context context) {
        final Context c = context.getApplicationContext();
        final ContentResolver cr = c.getContentResolver();
        cr.registerContentObserver(Settings.Secure.getUriFor(KEY), false,
                new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override public void onChange(boolean self) { apply(c); }
                });
        apply(c);
    }

    /** Idempotent; every step is on its own so one refusal does not skip the rest. */
    static void apply(Context c) {
        final boolean offline = wanted(c);
        final PackageManager pm = c.getPackageManager();
        final int uid;
        try {
            uid = pm.getApplicationInfo(PKG, 0).uid;
        } catch (Throwable t) {
            return; // not in this build
        }
        try {
            final NetworkPolicyManager npm = NetworkPolicyManager.from(c);
            final int have = npm.getUidPolicy(uid);
            final boolean set = (have & NetworkPolicyManager.POLICY_REJECT_ALL) != 0;
            if (offline && !set) {
                npm.addUidPolicy(uid, NetworkPolicyManager.POLICY_REJECT_ALL);
            } else if (!offline && set) {
                npm.removeUidPolicy(uid, NetworkPolicyManager.POLICY_REJECT_ALL);
            }
        } catch (Throwable t) {
            Log.e(MiApp.TAG, "camera network policy not changed", t);
        }
        final int state = offline
                ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                : PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
        for (String cls : COMPONENTS) {
            try {
                final ComponentName cn = new ComponentName(PKG, cls);
                if (pm.getComponentEnabledSetting(cn) != state) {
                    pm.setComponentEnabledSetting(cn, state, PackageManager.DONT_KILL_APP);
                }
            } catch (Throwable t) {
                Log.w(MiApp.TAG, "camera component not changed: " + cls + " " + t);
            }
        }
    }

    private CameraOffline() {}
}
