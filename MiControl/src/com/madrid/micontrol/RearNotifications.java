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
     * own rules decide what of it is shown while the phone is locked: hidden ("secret") ones
     * not at all, private ones without sender and text unless the owner allows sensitive
     * content on the lock screen.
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
        boolean locked = true, showOnLock = false, privateOnLock = false;
        try {
            android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
            locked = km == null || km.isKeyguardLocked();
            android.content.ContentResolver cr = getContentResolver();
            showOnLock = android.provider.Settings.Secure.getInt(cr,
                    android.provider.Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS, 0) != 0;
            privateOnLock = android.provider.Settings.Secure.getInt(cr,
                    android.provider.Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, 0) != 0;
        } catch (RuntimeException e) {
            // Unknown state: treated as locked, with nothing allowed.
        }
        boolean content = true;
        if (locked) {
            if (!showOnLock) {
                Log.i(TAG, "message not shown: lock screen notifications are off");
                return null;
            }
            int visibility = r.getLockscreenVisibilityOverride() != Ranking.VISIBILITY_NO_OVERRIDE
                    ? r.getLockscreenVisibilityOverride() : n.visibility;
            if (visibility == Notification.VISIBILITY_SECRET) {
                Log.i(TAG, "message not shown: hidden on the lock screen");
                return null;
            }
            content = visibility == Notification.VISIBILITY_PUBLIC || privateOnLock;
        }
        String app = label(this, sbn.getPackageName());
        if (!content) return new Message(app, null, null);
        CharSequence sender = n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        if (sender == null) sender = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        return new Message(app, sender == null ? null : sender.toString(),
                text == null ? null : text.toString());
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
