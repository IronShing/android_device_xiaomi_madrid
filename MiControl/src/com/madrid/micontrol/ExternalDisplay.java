/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.madrid.micontrol;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.util.Log;
import android.view.Display;
import android.view.IWindowManager;
import android.view.WindowManagerGlobal;

/**
 * UI size on external screens (a monitor or glasses on USB-C). Android sizes an external screen
 * by its physical pixel density, which draws everything small on a big monitor; one choice here
 * is applied to every screen that is connected.
 *
 * Only displays of TYPE_EXTERNAL are touched: the rear screen is an internal display.
 */
final class ExternalDisplay {
    private static final String TAG = "MiControl.ExtDisplay";

    /**
     * "auto" | dpi at 1080p ("120".."320"). Scaled by the screen's shorter side (1440p x1.33,
     * 4K x2) so one choice fits every monitor. Auto leaves the system's own value, and Settings'
     * per-monitor "Display size" slider, alone.
     */
    static final String PROP_DENSITY = "persist.sys.rm.dp.density";

    /** uniqueId -> dpi this app last forced on that monitor (see {@link #applyDensity}). */
    private static final String DENSITY_PREFS = "dp_density";

    /**
     * How long the display must be quiet before the size is applied. A connection is followed by
     * a burst of changes while the system builds the display; a density change fired into the
     * middle of that is lost or glitches.
     */
    private static final int SETTLE_MS = 3000;

    private static DisplayManager.DisplayListener sListener;
    private static Runnable sPending;

    private ExternalDisplay() {}

    /** Chosen dpi at 1080p, 0 = auto. */
    static int density1080p() {
        final String v = Prop.get(PROP_DENSITY, "auto");
        if (v == null || v.isEmpty() || "auto".equals(v)) return 0;
        try { return Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return 0; }
    }

    /** What a 1080p choice becomes on a screen with this shorter side. */
    static int scaledDensity(int dpiAt1080p, int shortSide) {
        return Math.max(dpiAt1080p * Math.max(shortSide, 1) / 1080, 100);
    }

    /**
     * Force (or clear) the chosen UI size on external displays.
     *
     * Two knobs write the same framework value: the choice here (a default for any screen) and
     * Settings' per-monitor "Display size" slider. The slider must win for its monitor. So a
     * screen is forced only when it has no override at all (base == initial dpi) or when the
     * override present is the one written here last time (recorded per monitor in
     * {@link #DENSITY_PREFS}); anything else is the slider's choice and is left alone.
     *
     * @param fromUser the choice was just changed: apply it to the connected screens regardless
     *                 of any per-monitor value, and with Auto drop any force present. Off for
     *                 the connection path, where Auto touches nothing.
     * @return the dpi forced on the first external display, 0 if none / auto.
     */
    static int applyDensity(Context ctx, boolean fromUser) {
        final DisplayManager dm = ctx.getSystemService(DisplayManager.class);
        if (dm == null) return 0;
        final int want = density1080p();
        if (want == 0 && !fromUser) return 0;
        final IWindowManager wm = WindowManagerGlobal.getWindowManagerService();
        if (wm == null) return 0;
        final int user = UserHandle.myUserId();
        final SharedPreferences ours = ctx.getSharedPreferences(DENSITY_PREFS, Context.MODE_PRIVATE);
        int first = 0;
        for (Display d : dm.getDisplays()) {
            if (d.getDisplayId() == Display.DEFAULT_DISPLAY || d.getType() != Display.TYPE_EXTERNAL) continue;
            final int id = d.getDisplayId();
            final Display.Mode m = d.getMode();
            final int target = want == 0 ? 0
                    : scaledDensity(want, Math.min(m.getPhysicalWidth(), m.getPhysicalHeight()));
            final String key = d.getUniqueId() != null ? d.getUniqueId() : "id:" + id;
            try {
                final int base = wm.getBaseDisplayDensity(id);
                final int mine = ours.getInt(key, 0);
                if (!fromUser) {
                    final boolean untouched = base == wm.getInitialDisplayDensity(id) && mine == 0;
                    if (!untouched && base != mine) {
                        Log.i(TAG, "display " + id + " dpi " + base + " set in Settings; leaving it");
                        continue;
                    }
                }
                if (target == 0) {
                    wm.clearForcedDisplayDensityForUser(id, user);
                    ours.edit().remove(key).apply();
                } else {
                    if (base != target) wm.setForcedDisplayDensityForUser(id, target, user);
                    ours.edit().putInt(key, target).apply();
                }
                if (first == 0) first = target;
            } catch (android.os.RemoteException | RuntimeException e) {
                Log.w(TAG, "density on display " + id + ": " + e);
            }
        }
        return first;
    }

    /** Apply the chosen size to every screen that is connected, once the connection has settled. */
    static void start(Context context) {
        if (sListener != null) return;
        final Context ctx = context.getApplicationContext();
        final DisplayManager dm = ctx.getSystemService(DisplayManager.class);
        if (dm == null) return;
        final Handler h = new Handler(Looper.getMainLooper());
        sListener = new DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int displayId) {
                if (isExternal(dm, displayId)) schedule(ctx, h);
            }

            // Nothing to undo: a scan that finds no external screen does nothing.
            @Override public void onDisplayRemoved(int displayId) { }

            @Override public void onDisplayChanged(int displayId) {
                // Still being set up: start the quiet period again, if one is running.
                if (sPending != null && isExternal(dm, displayId)) schedule(ctx, h);
            }
        };
        dm.registerDisplayListener(sListener, h);
        // A screen can already be attached when the app starts.
        schedule(ctx, h);
    }

    /** The rear screen and the viewfinder's virtual display come and go too; they are not this. */
    private static boolean isExternal(DisplayManager dm, int displayId) {
        final Display d = dm.getDisplay(displayId);
        return d != null && d.getType() == Display.TYPE_EXTERNAL;
    }

    private static void cancel(Handler h) {
        if (sPending != null) { h.removeCallbacks(sPending); sPending = null; }
    }

    private static void schedule(Context ctx, Handler h) {
        cancel(h);
        sPending = () -> {
            sPending = null;
            try {
                applyDensity(ctx, false);
            } catch (Throwable t) {
                Log.w(TAG, "density not applied", t);
            }
        };
        h.postDelayed(sPending, SETTLE_MS);
    }
}
