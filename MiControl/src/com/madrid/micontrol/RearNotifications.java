/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.madrid.micontrol;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

/** Reads the notifications for the rear screen; also what lets this app see media sessions. */
public class RearNotifications extends NotificationListenerService {
    private static final String TAG = "MiControlRear";

    private static volatile RearNotifications sInstance;

    static ComponentName component(Context context) {
        return new ComponentName(context, RearNotifications.class);
    }

    /** Gives this app notification access, once: nobody should have to find the switch. */
    static void ensureEnabled(Context context) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        ComponentName cn = component(context);
        if (!nm.isNotificationListenerAccessGranted(cn)) {
            nm.setNotificationListenerAccessGranted(cn, true);
        }
    }

    /** What the back may say about one notification. */
    static final class Message {
        final String app;
        /** Who it is from; null when the lock screen hides this notification's content. */
        final String sender;
        /** What it says; null when hidden. */
        final String text;

        Message(String app, String sender, String text) {
            this.app = app;
            this.sender = sender;
            this.text = text;
        }
    }

    /**
     * A notification that has just been posted, as the back may show it, or null with the
     * reason logged (never its content). Only what would also make a sound or a banner: not
     * ongoing, silent or media ones, and nothing Do Not Disturb holds back. The lock screen's
     * own rules decide what of it is shown, locked or not: hidden ("secret") ones not at
     * all, private ones without sender and text unless the owner allows sensitive content
     * on the lock screen.
     */
    private Message message(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        String why = null;
        Ranking r = new Ranking();
        RankingMap map = getCurrentRanking();
        boolean ranked = map != null && map.getRanking(sbn.getKey(), r);
        if (sbn.isOngoing()) why = "ongoing";
        else if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) why = "group summary";
        else if ("android".equals(sbn.getPackageName())) why = "system";
        else if (n.isMediaNotification() || Notification.CATEGORY_TRANSPORT.equals(n.category)) why = "media";
        else if (!ranked) why = "no ranking";
        else if (r.getImportance() < NotificationManager.IMPORTANCE_DEFAULT) why = "silent";
        else if (r.isSuspended()) why = "app suspended";
        else if (!r.matchesInterruptionFilter()) why = "do not disturb";
        if (why != null) {
            Log.i(TAG, "message not shown: " + why);
            return null;
        }
        // The back faces other people and the owner is not looking at it, so the lock screen's
        // rules apply whether or not the phone is locked at this moment. They are read for
        // the owner and for the notification's own user (a work profile, a private space):
        // both must allow it. A device policy that hides notifications on the lock screen
        // counts the same.
        boolean show = false, privateContent = false;
        try {
            int current = android.app.ActivityManager.getCurrentUser();
            int user = sbn.getUser().getIdentifier();
            if (user < 0) user = current;
            android.content.ContentResolver cr = getContentResolver();
            show = lockSetting(cr, android.provider.Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS, 1, current);
            privateContent = lockSetting(cr,
                    android.provider.Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, 0, current)
                    && lockSetting(cr,
                    android.provider.Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, 0, user);
            android.app.admin.DevicePolicyManager dpm =
                    getSystemService(android.app.admin.DevicePolicyManager.class);
            if (dpm != null) {
                int off = dpm.getKeyguardDisabledFeatures(null, current)
                        | dpm.getKeyguardDisabledFeatures(null, user);
                if ((off & android.app.admin.DevicePolicyManager.KEYGUARD_DISABLE_SECURE_NOTIFICATIONS) != 0) {
                    show = false;
                }
                if ((off & android.app.admin.DevicePolicyManager.KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS) != 0) {
                    privateContent = false;
                }
            }
        } catch (RuntimeException e) {
            // Unknown: nothing is allowed.
            show = false;
            privateContent = false;
        }
        if (!show) {
            Log.i(TAG, "message not shown: lock screen notifications are off");
            return null;
        }
        // The stricter of what the app asked for and what the owner set for it.
        int override = r.getLockscreenVisibilityOverride();
        if (n.visibility == Notification.VISIBILITY_SECRET || override == Notification.VISIBILITY_SECRET) {
            Log.i(TAG, "message not shown: hidden on the lock screen");
            return null;
        }
        boolean content = privateContent || (n.visibility == Notification.VISIBILITY_PUBLIC
                && override != Notification.VISIBILITY_PRIVATE);
        String app = label(this, sbn.getPackageName());
        if (!content) return new Message(app, null, null);
        CharSequence sender = n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        if (sender == null) sender = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        return new Message(app, sender == null ? null : sender.toString(),
                text == null ? null : text.toString());
    }

    private static boolean lockSetting(android.content.ContentResolver cr, String name, int def, int user) {
        return android.provider.Settings.Secure.getIntForUser(cr, name, def, user) != 0;
    }

    private static String label(Context context, String pkg) {
        try {
            return context.getPackageManager()
                    .getApplicationLabel(context.getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    @Override
    public void onListenerConnected() {
        sInstance = this;
    }

    @Override
    public void onListenerDisconnected() {
        sInstance = null;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        Message m;
        try {
            m = message(sbn);
        } catch (RuntimeException e) {
            Log.w(TAG, "message not shown: " + e.getClass().getSimpleName());
            return;
        }
        if (m != null) RearScreen.messagePosted(m);
    }
}
