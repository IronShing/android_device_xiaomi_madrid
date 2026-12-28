/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.madrid.micontrol;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Double tap to wake on the rear screen. While that display is off the system delivers none of
 * its touches, so they are read raw: the init service madrid_rear_input runs getevent on the
 * rear touch panel and hands the lines over /dev/socket/rear_input (see rear/input/main.cpp).
 * Read all the time the feature is on, not only while the display is off: starting the reader
 * when the display went off lost the taps of the first moments (2026-12-27).
 */
final class RearTouchWake {
    private static final String TAG = "MiControlTouch";
    private static final String SOCKET = "rear_input";
    /** The rear panel's touch device, by name: event numbers move between boots. */
    private static final String DEVICE_NAME = "Xiaomi_Touch_Input_1";
    private static final long DOUBLE_TAP_MS = 400;
    /** Closer together than this is one touch bouncing or a second finger, not two taps. */
    private static final long BOUNCE_MS = 40;

    private final Runnable mOnDoubleTap;
    private volatile Thread mThread;
    private volatile LocalSocket mSocket;
    private volatile long mLastDown;
    private volatile long mIgnoreUntil;

    /** Forget a first tap and take none for a while: the display has just gone on or off. */
    void quiet(long ms) {
        mLastDown = 0;
        mIgnoreUntil = Math.max(mIgnoreUntil, SystemClock.uptimeMillis() + ms);
    }

    RearTouchWake(Runnable onDoubleTap) {
        mOnDoubleTap = onDoubleTap;
    }

    synchronized void start() {
        if (mThread != null) return;
        Thread t = new Thread(this::run, "rear-touch-wake");
        t.setDaemon(true);
        mThread = t;
        t.start();
    }

    synchronized void stop() {
        Thread t = mThread;
        mThread = null;
        LocalSocket s = mSocket;
        mSocket = null;
        if (s != null) {
            try { s.close(); } catch (Exception ignored) { }
        }
        if (t != null) t.interrupt();
    }

    private LocalSocket open(String request) throws java.io.IOException {
        LocalSocket s = new LocalSocket();
        s.connect(new LocalSocketAddress(SOCKET, LocalSocketAddress.Namespace.RESERVED));
        s.getOutputStream().write((request + "\n").getBytes(StandardCharsets.US_ASCII));
        s.getOutputStream().flush();
        return s;
    }

    private String findDevice() throws java.io.IOException {
        try (LocalSocket s = open("list");
             BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream()))) {
            String path = null;
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("add device")) {
                    int i = line.indexOf("/dev/input/event");
                    path = i < 0 ? null : line.substring(i).trim();
                } else if (path != null && line.contains("name:") && line.contains(DEVICE_NAME)) {
                    return path;
                }
            }
        }
        return null;
    }

    private void run() {
        long wait = 2000;
        while (mThread == Thread.currentThread()) {
            try {
                String device = findDevice();
                if (device == null) {
                    Log.w(TAG, "no rear touch device");
                } else {
                    read(device);
                    wait = 2000;
                }
            } catch (Exception e) {
                if (mThread != Thread.currentThread()) return;
                Log.w(TAG, "rear touch reader: " + e);
                wait = Math.min(wait * 2, 60000);
            }
            try { Thread.sleep(wait); } catch (InterruptedException e) { return; }
        }
    }

    /** getevent's lines are "type code value" in hex; a finger going down is a new tracking id. */
    private void read(String device) throws java.io.IOException {
        LocalSocket s = open("read " + device);
        mSocket = s;
        mLastDown = 0;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream()))) {
            String line;
            while (mThread == Thread.currentThread() && (line = r.readLine()) != null) {
                String[] f = line.trim().split("\\s+");
                if (f.length != 3) continue;
                // EV_ABS (3), ABS_MT_TRACKING_ID (0x39), not the "finger up" value
                if (!"0003".equals(f[0]) || !"0039".equals(f[1]) || "ffffffff".equals(f[2])) continue;
                long now = SystemClock.uptimeMillis();
                if (now < mIgnoreUntil) continue;
                long last = mLastDown;
                long gap = now - last;
                Log.d(TAG, "tap, " + (last == 0 ? "first" : gap + " ms after the last"));
                if (last != 0 && gap < BOUNCE_MS) continue;
                if (last != 0 && gap <= DOUBLE_TAP_MS) {
                    mLastDown = 0;
                    mOnDoubleTap.run();
                } else {
                    mLastDown = now;
                }
            }
        } finally {
            try { s.close(); } catch (Exception ignored) { }
        }
    }
}
