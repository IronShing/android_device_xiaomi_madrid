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

import java.util.ArrayList;
import java.util.List;

/** Reads the notifications for the rear screen; also what lets this app see media sessions. */
public class RearNotifications extends NotificationListenerService {
    /** One line of the rear screen. */
    static final class Line {
        final String app;
        final String title;

        Line(String app, String title) {
            this.app = app;
            this.title = title;
        }
    }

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

    /** The newest notifications worth a line, newest first; empty while not connected. */
    static List<Line> lines(Context context, int max) {
        List<Line> out = new ArrayList<>();
        RearNotifications self = sInstance;
        if (self == null) return out;
        StatusBarNotification[] all;
        try {
            all = self.getActiveNotifications();
        } catch (RuntimeException e) {
            return out;
        }
        if (all == null) return out;
        java.util.Arrays.sort(all, (a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
        for (StatusBarNotification sbn : all) {
            if (out.size() >= max) break;
            Notification n = sbn.getNotification();
            if (sbn.isOngoing() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            if ("android".equals(sbn.getPackageName())) continue;
            CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
            out.add(new Line(label(context, sbn.getPackageName()), title == null ? "" : title.toString()));
        }
        return out;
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
        RearScreen.notificationsChanged(false);
    }

    @Override
    public void onListenerDisconnected() {
        sInstance = null;
        RearScreen.notificationsChanged(false);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        RearScreen.notificationsChanged(!sbn.isOngoing());
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        RearScreen.notificationsChanged(false);
    }
}
