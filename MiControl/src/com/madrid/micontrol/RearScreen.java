/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.madrid.micontrol;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.display.DisplayManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.VirtualDisplay;
import android.hardware.input.InputManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.content.ComponentName;
import android.os.Handler;
import android.os.IPowerManager;
import android.os.PowerManager;
import android.os.ServiceManager;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The rear display, driven by this app alone: one full-screen window on it.
 *
 * Idle, it is a clock with the battery level, the newest notifications and the playing media.
 * While a back camera is open and the front is lit, it is the viewfinder instead, for the people
 * being photographed: the front display mirrored into a texture, cropped to where camera apps
 * keep their picture and flipped like a mirror.
 *
 * The rear display is its own display group, so it sleeps by its own timeout; it is woken with
 * the front, by a double tap on it, and by the camera, and put to sleep with the front.
 */
final class RearScreen {
    private static final String TAG = "MiControlRear";
    private static final String APERTURE = "org.lineageos.aperture";
    /** Covered this long, the back goes off. */
    private static final long COVER_MS = 2000;
    /** Camera clients that are not somebody taking a picture: face unlock and the system. */
    private static final Set<String> NOT_A_CAMERA_APP = Set.of(
            "android", "com.android.systemui", "co.aospa.sense", "org.lineageos.sense",
            "com.madrid.micontrol");

    private static RearScreen sInstance;

    private final Context mContext;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final DisplayManager mDisplays;
    private final RearTouchWake mTouchWake = new RearTouchWake(this::onDoubleTap);
    private final Set<String> mOpenCameras = new HashSet<>();
    private final Set<String> mFrontCameras = new HashSet<>();

    private Display mRear;
    private WindowManager mWm;
    private WindowManager.LayoutParams mParams;
    private FrameLayout mRoot;
    private LinearLayout mInfo;
    private TextureView mPreview;
    private TextView mTime, mDate, mNotifications, mMediaTitle;
    private LinearLayout mMediaRow;
    private TextView mPlayPause;
    private LinearLayout mShortcuts;
    private TextView mClose;
    private Sensor mRearProximity;
    private boolean mWatchingCover;
    private boolean mCovered;
    /** The video button on the back was used; holds until the cameras have stayed closed. */
    private boolean mFromBack;
    private final Runnable mVideoOver = () -> {
        if (mOpenCameras.isEmpty()) mFromBack = false;
    };
    /** The apps holding a back camera open. */
    private final Set<String> mCameraApps = new HashSet<>();
    /** The cross was tapped: nothing more of the front is shown until the camera has closed. */
    private boolean mClosing;
    private long mOpenedAt;
    /** One double tap does one thing: no sleep just after a wake, no wake just after a sleep. */
    private long mNoSleepUntil;
    private long mNoWakeUntil;
    /**
     * The built-in camera's mode, as it reports it (PHOTO, VIDEO, QR): see the madrid change in
     * packages/apps/Aperture CameraActivity. Null until it has said so once.
     */
    private String mApertureMode;
    private static final long SETTLE_MS = 400;
    private VirtualDisplay mMirror;
    private Surface mMirrorSurface;
    private MediaController mMedia;
    private int mBatteryLevel = -1;
    private boolean mCharging;
    private boolean mBootLogoCleared;
    private int mWakeRequests;

    static void start(Context context) {
        if (sInstance != null) return;
        sInstance = new RearScreen(context.getApplicationContext());
        sInstance.init();
    }

    /** From the notification listener's thread. */
    static void messagePosted(RearNotifications.Message m) {
        RearScreen self = sInstance;
        if (self != null) self.mHandler.post(() -> self.onMessage(m));
    }

    static void settingsChanged() {
        RearScreen self = sInstance;
        if (self != null) self.mHandler.post(self::applySettings);
    }

    private RearScreen(Context context) {
        mContext = context;
        mDisplays = context.getSystemService(DisplayManager.class);
    }

    private boolean pref(String key) {
        return Prefs.get(mContext, key);
    }

    // ---- set-up ---------------------------------------------------------------------------

    private void init() {
        mDisplays.registerDisplayListener(new DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int id) { attach(); }
            @Override public void onDisplayRemoved(int id) {
                if (mRear != null && mRear.getDisplayId() == id) detach();
            }
            @Override public void onDisplayChanged(int id) {
                if (mRear != null && mRear.getDisplayId() == id) rearStateChanged();
            }
        }, mHandler);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                String action = intent.getAction();
                if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    // The back stays off until it is asked for (a double tap, a photo), unless
                    // the owner switched "wake with the main screen" on.
                    if (pref(Prefs.REAR_WAKE_WITH_FRONT)) setRearAwake(true);
                    updatePreview();
                } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    updatePreview();
                    setRearAwake(false);
                } else if (Intent.ACTION_BATTERY_CHANGED.equals(action)) {
                    int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                    mBatteryLevel = level < 0 || scale <= 0 ? -1 : level * 100 / scale;
                    mCharging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
                    refreshClock();
                } else {
                    refreshClock();
                }
            }
        }, f);

        CameraManager cameras = mContext.getSystemService(CameraManager.class);
        try {
            for (String id : cameras.getCameraIdList()) {
                Integer facing = cameras.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) mFrontCameras.add(id);
            }
        } catch (Exception e) {
            Log.w(TAG, "camera list: " + e);
        }
        cameras.registerAvailabilityCallback(new CameraManager.AvailabilityCallback() {
            @Override public void onCameraOpened(String cameraId, String packageId) {
                if (mFrontCameras.contains(cameraId) || NOT_A_CAMERA_APP.contains(packageId)) return;
                if (mOpenCameras.isEmpty()) mOpenedAt = SystemClock.uptimeMillis();
                mOpenCameras.add(cameraId);
                mCameraApps.add(packageId);
                mHandler.removeCallbacks(mVideoOver);
                // A moment for the camera's own screen to be up: the picture on the back is
                // the front display, and must not be the screen the camera was opened from.
                mHandler.postDelayed(RearScreen.this::updatePreview, 450);
            }
            @Override public void onCameraClosed(String cameraId) {
                if (!mOpenCameras.remove(cameraId)) return;
                // A camera app closes and reopens the camera when it changes lens or mode.
                if (mOpenCameras.isEmpty()) {
                    mHandler.postDelayed(mVideoOver, 3000);
                    mCameraApps.clear();
                    mClosing = false;
                }
                updatePreview();
            }
        }, mHandler);

        // Only a holder of the camera permission can send it, and all it can do is hide the
        // picture or let the rules above decide.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String mode = i.getStringExtra("mode");
                if (mode == null || mode.equals(mApertureMode)) return;
                Log.i(TAG, "camera mode: " + mode);
                mApertureMode = mode;
                updatePreview();
            }
        }, new IntentFilter("com.madrid.micontrol.action.CAMERA_MODE"), android.Manifest.permission.CAMERA,
                mHandler, Context.RECEIVER_EXPORTED);

        try {
            android.app.ActivityTaskManager.getService().registerTaskStackListener(
                    new android.app.TaskStackListener() {
                        @Override public void onTaskStackChanged() {
                            mHandler.post(RearScreen.this::updatePreview);
                        }
                    });
        } catch (Exception e) {
            Log.w(TAG, "task listener: " + e);
        }

        try {
            mContext.getSystemService(android.media.AudioManager.class).registerAudioRecordingCallback(
                    new android.media.AudioManager.AudioRecordingCallback() {
                        @Override public void onRecordingConfigChanged(
                                List<android.media.AudioRecordingConfiguration> configs) {
                            updatePreview();
                        }
                    }, mHandler);
        } catch (Exception e) {
            Log.w(TAG, "recording callback: " + e);
        }

        try {
            MediaSessionManager sessions = mContext.getSystemService(MediaSessionManager.class);
            sessions.addOnActiveSessionsChangedListener(this::sessionsChanged,
                    RearNotifications.component(mContext), mHandler);
            sessionsChanged(sessions.getActiveSessions(RearNotifications.component(mContext)));
        } catch (Exception e) {
            Log.w(TAG, "media sessions: " + e);
        }

        attach();
    }

    /** The rear panel: the built-in display that is not the default one. */
    private Display findRear() {
        for (Display d : mDisplays.getDisplays()) {
            if (d.getDisplayId() != Display.DEFAULT_DISPLAY && d.getType() == Display.TYPE_INTERNAL) return d;
        }
        return null;
    }

    private void attach() {
        if (mRoot != null) return;
        Display rear = findRear();
        if (rear == null) return;
        mRear = rear;
        Context windowContext = mContext.createDisplayContext(rear)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        mWm = windowContext.getSystemService(WindowManager.class);
        buildViews(windowContext);

        mParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.OPAQUE);
        mParams.setTitle("MiControlRear");
        mParams.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        mParams.setFitInsetsTypes(0);
        mParams.privateFlags |= WindowManager.LayoutParams.SYSTEM_FLAG_SHOW_FOR_ALL_USERS;
        mWm.addView(mRoot, mParams);
        Log.i(TAG, "rear window on display " + rear.getDisplayId());

        applySettings();
        refreshClock();
        refreshNotifications();
        refreshMedia();
        rearStateChanged();
        updatePreview();
        clearBootLogo();
    }

    /**
     * The bootloader leaves its logo lit on the back panel, and Android starts with that display
     * recorded as off, so it never sends the panel an "off": the logo stays, backlight on, until
     * the first time the back is woken. One wake followed by a sleep, once per start of this
     * process, puts the panel in the state Android believes it is in. Skipped when the back is
     * already on, which is the case when this process is restarted while the back is in use.
     */
    private void clearBootLogo() {
        if (mBootLogoCleared || mRear == null) return;
        mBootLogoCleared = true;
        if (mRear.getState() == Display.STATE_ON) return;
        final int id = mRear.getDisplayId();
        final int wakesBefore = mWakeRequests;
        try {
            IPowerManager pm = IPowerManager.Stub.asInterface(ServiceManager.getService(Context.POWER_SERVICE));
            pm.wakeUpWithDisplayId(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_APPLICATION,
                    "MiControl:rear-init", mContext.getOpPackageName(), id);
            mHandler.postDelayed(() -> {
                // Leave it alone if something asked for the back in the meantime.
                if (mWakeRequests != wakesBefore) return;
                try {
                    pm.goToSleepWithDisplayId(id, SystemClock.uptimeMillis(),
                            PowerManager.GO_TO_SLEEP_REASON_APPLICATION, 0);
                } catch (Exception e) {
                    Log.w(TAG, "rear init sleep: " + e);
                }
            }, 1500);
        } catch (Exception e) {
            Log.w(TAG, "rear init wake: " + e);
        }
    }

    private void detach() {
        stopMirror();
        mTouchWake.stop();
        if (mRoot != null) {
            try { mWm.removeViewImmediate(mRoot); } catch (Exception ignored) { }
        }
        mRoot = null;
        mRear = null;
    }

    private void buildViews(Context c) {
        mRoot = new FrameLayout(c);
        mRoot.setBackgroundColor(Color.BLACK);

        mPreview = new TextureView(c);
        mPreview.setVisibility(View.GONE);
        mPreview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) { startMirror(st); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) { placeMirror(); }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) { stopMirror(); return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) { }
        });
        mRoot.addView(mPreview, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // The cameras sit in the display's cutout: everything written stays clear of it.
        DisplayCutout cutout = mRear.getCutout();
        int left = cutout == null ? 0 : cutout.getSafeInsetLeft();
        int right = cutout == null ? 0 : cutout.getSafeInsetRight();
        int top = cutout == null ? 0 : cutout.getSafeInsetTop();
        int bottom = cutout == null ? 0 : cutout.getSafeInsetBottom();
        int pad = dp(c, 14);

        mInfo = new LinearLayout(c);
        mInfo.setOrientation(LinearLayout.VERTICAL);
        mInfo.setGravity(Gravity.CENTER_VERTICAL);
        mInfo.setPadding(left + pad, top + pad, right + pad, bottom + pad);

        mTime = text(c, 54, Color.WHITE, true);
        mDate = text(c, 15, 0xFFB8B8B8, false);
        mNotifications = text(c, 14, 0xFFE0E0E0, false);
        mNotifications.setMaxLines(4);
        mNotifications.setEllipsize(TextUtils.TruncateAt.END);
        mNotifications.setPadding(0, dp(c, 8), 0, 0);
        mMediaTitle = text(c, 14, 0xFFE0E0E0, false);
        mMediaTitle.setSingleLine(true);
        mMediaTitle.setEllipsize(TextUtils.TruncateAt.END);
        mMediaTitle.setPadding(0, dp(c, 8), 0, 0);

        mMediaRow = new LinearLayout(c);
        mMediaRow.setOrientation(LinearLayout.HORIZONTAL);
        mMediaRow.addView(mediaButton(c, "\u23EE", () -> { if (mMedia != null) mMedia.getTransportControls().skipToPrevious(); }));
        mPlayPause = mediaButton(c, "\u23EF", this::playPause);
        mMediaRow.addView(mPlayPause);
        mMediaRow.addView(mediaButton(c, "\u23ED", () -> { if (mMedia != null) mMedia.getTransportControls().skipToNext(); }));

        mInfo.addView(mTime);
        mInfo.addView(mDate);
        mInfo.addView(mNotifications);
        mInfo.addView(mMediaTitle);
        mInfo.addView(mMediaRow);

        mShortcuts = new LinearLayout(c);
        mShortcuts.setOrientation(LinearLayout.HORIZONTAL);
        mShortcuts.setPadding(0, dp(c, 10), 0, 0);
        mShortcuts.addView(mediaButton(c, "\uD83D\uDCF7", () -> openCamera(false)));
        mShortcuts.addView(mediaButton(c, "\uD83C\uDFA5", () -> openCamera(true)));
        mInfo.addView(mShortcuts);
        mRoot.addView(mInfo, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Double tap the clock screen: off. The buttons take their own touches and the
        // viewfinder is another view, so neither can do this.
        android.view.GestureDetector sleepTaps = new android.view.GestureDetector(c,
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDown(android.view.MotionEvent e) { return true; }
                    @Override public boolean onDoubleTap(android.view.MotionEvent e) {
                        if (!pref(Prefs.REAR_DOUBLE_TAP)) return false;
                        if (SystemClock.uptimeMillis() < mNoSleepUntil) return true;
                        Log.i(TAG, "double tap: off");
                        // The finger is still on the glass: its lifting, or a third tap, is not
                        // a wake.
                        mNoWakeUntil = SystemClock.uptimeMillis() + 700;
                        mTouchWake.quiet(700);
                        setRearAwake(false);
                        return true;
                    }
                }, mHandler);
        mInfo.setOnTouchListener((v, e) -> sleepTaps.onTouchEvent(e));

        // On the viewfinder: a tap takes the picture (the camera key), the cross closes the
        // camera (home on the front). The cross sits in the corner away from the lenses.
        mPreview.setOnClickListener(v -> sendKey(Display.DEFAULT_DISPLAY, KeyEvent.KEYCODE_CAMERA));
        mClose = text(c, 22, Color.WHITE, false);
        mClose.setText("\u2715");
        mClose.setGravity(Gravity.CENTER);
        mClose.setBackgroundColor(0x99000000);
        mClose.setVisibility(View.GONE);
        mClose.setOnClickListener(v -> {
            // The picture goes before the camera does: what comes up on the front next (the
            // home screen, a notification) is not for the back.
            mClosing = true;
            updatePreview();
            sendKey(Display.DEFAULT_DISPLAY, KeyEvent.KEYCODE_HOME);
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(c, 44), dp(c, 44), Gravity.TOP | Gravity.END);
        lp.setMargins(0, top + dp(c, 8), right + dp(c, 8), 0);
        mRoot.addView(mClose, lp);
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static TextView text(Context c, int sp, int color, boolean light) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (light) t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView mediaButton(Context c, String glyph, Runnable action) {
        TextView b = text(c, 26, Color.WHITE, false);
        b.setText(glyph);
        b.setPadding(0, dp(c, 6), dp(c, 28), dp(c, 6));
        b.setOnClickListener(v -> {
            try { action.run(); } catch (Exception e) { Log.w(TAG, "media action: " + e); }
        });
        return b;
    }

    // ---- what is written ------------------------------------------------------------------

    private void applySettings() {
        if (mRoot == null) return;
        boolean clock = pref(Prefs.REAR_CLOCK);
        mTime.setVisibility(clock ? View.VISIBLE : View.GONE);
        mDate.setVisibility(clock ? View.VISIBLE : View.GONE);
        mShortcuts.setVisibility(pref(Prefs.REAR_CAMERA_BUTTONS) ? View.VISIBLE : View.GONE);
        refreshNotifications();
        refreshMedia();
        rearStateChanged();
        updatePreview();
    }

    private void refreshClock() {
        if (mRoot == null) return;
        Date now = new Date();
        mTime.setText(DateFormat.getTimeFormat(mContext).format(now));
        String date = DateFormat.format("EEE d MMM", now).toString();
        if (mBatteryLevel >= 0) date += "   " + mBatteryLevel + "%" + (mCharging ? " \u26A1" : "");
        mDate.setText(date);
    }

    // ---- messages: only face down, only uncovered ------------------------------------------

    /** Lying on its front this long, and not turning over in a hand. */
    private static final long FACE_DOWN_MS = 1000;
    /** How long a message stays on the back. */
    private static final long MESSAGE_MS = 8000;
    /** Gravity along the screen's normal, m/s2: below the first the front faces the table. */
    private static final float FACE_DOWN_Z = -7.5f, PICKED_UP_Z = -4f;

    private RearNotifications.Message mPending;
    private boolean mCheckingPose, mMessageShown;
    private int mPoseSamples;
    private boolean mPoseOk;
    /** 0 unknown, 1 clear, 2 covered: the rear proximity sensor during a message. */
    private int mBackState;
    private PowerManager.WakeLock mMessageLock;

    private final SensorEventListener mPoseListener = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent e) {
            if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
                float z = e.values[2];
                if (mCheckingPose) {
                    mPoseSamples++;
                    if (z > FACE_DOWN_Z) mPoseOk = false;
                } else if (mMessageShown && z > PICKED_UP_Z) {
                    endMessage("picked up");
                }
            } else {
                boolean covered = e.values[0] < Math.max(e.sensor.getMaximumRange(), 1f) * 0.5f;
                mBackState = covered ? 2 : 1;
                if (mMessageShown && covered) endMessage("covered");
            }
        }
        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
    };

    /**
     * A message lights the back only while the phone lies on its front with the back in the
     * open. In use, in a hand, in a pocket or a bag, or when that cannot be told: nothing.
     * The reason is logged, never the message.
     */
    private void onMessage(RearNotifications.Message m) {
        if (mRoot == null || mRear == null) return;
        String why = null;
        if (!pref(Prefs.REAR_NOTIFICATIONS)) why = "switched off";
        else if (mPreview.getVisibility() == View.VISIBLE) why = "viewfinder showing";
        if (why != null) {
            Log.i(TAG, "message not shown: " + why);
            return;
        }
        mPending = m;
        if (mMessageShown) {
            // Already lying there with one on show: the newer one takes its place.
            showMessage();
            return;
        }
        if (mCheckingPose) return;
        SensorManager sm = mContext.getSystemService(SensorManager.class);
        Sensor accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        Sensor back = rearProximity();
        if (accel == null || back == null) {
            Log.i(TAG, "message not shown: no " + (accel == null ? "accelerometer" : "rear proximity sensor"));
            mPending = null;
            return;
        }
        if (mMessageLock == null) {
            mMessageLock = mContext.getSystemService(PowerManager.class)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MiControl:message");
            mMessageLock.setReferenceCounted(false);
        }
        // The sensors are not wake-up ones: the processor has to stay up to hear them.
        mMessageLock.acquire(FACE_DOWN_MS + MESSAGE_MS + 2000);
        mCheckingPose = true;
        mPoseSamples = 0;
        mPoseOk = true;
        mBackState = 0;
        sm.registerListener(mPoseListener, accel, SensorManager.SENSOR_DELAY_GAME, mHandler);
        sm.registerListener(mPoseListener, back, SensorManager.SENSOR_DELAY_GAME, mHandler);
        mHandler.postDelayed(mPoseChecked, FACE_DOWN_MS);
    }

    private final Runnable mPoseChecked = () -> {
        mCheckingPose = false;
        String why = null;
        if (mPoseSamples < 5) why = "position unknown (" + mPoseSamples + " readings)";
        else if (!mPoseOk) why = "not face down";
        else if (mBackState == 2) why = "back covered";
        else if (mBackState == 0) why = "back sensor silent";
        else if (mPreview.getVisibility() == View.VISIBLE) why = "viewfinder showing";
        if (why != null) {
            Log.i(TAG, "message not shown: " + why);
            releaseMessage();
            return;
        }
        showMessage();
    };

    private void showMessage() {
        RearNotifications.Message m = mPending;
        if (m == null) return;
        boolean full = pref(Prefs.REAR_NOTIFICATION_TEXT);
        StringBuilder sb = new StringBuilder(m.app);
        if (m.sender == null) {
            sb.append('\n').append("New message");
        } else {
            sb.append('\n').append(m.sender);
            if (full && m.text != null && !m.text.isEmpty()) sb.append('\n').append(m.text);
        }
        mNotifications.setText(sb);
        mNotifications.setVisibility(View.VISIBLE);
        mMessageShown = true;
        mCovered = false;
        setRearAwake(true);
        Log.i(TAG, "message shown: face down, back clear, "
                + (m.sender == null ? "content hidden by the lock screen" : full ? "full" : "sender only"));
        mHandler.removeCallbacks(mMessageOver);
        mHandler.postDelayed(mMessageOver, MESSAGE_MS);
    }

    private final Runnable mMessageOver = () -> endMessage("time");

    private void endMessage(String why) {
        if (!mMessageShown) return;
        Log.i(TAG, "message off: " + why);
        mMessageShown = false;
        mHandler.removeCallbacks(mMessageOver);
        clearMessage();
        // Lit for the message alone: dark again.
        if (mPreview.getVisibility() != View.VISIBLE) setRearAwake(false);
        releaseMessage();
    }

    private void clearMessage() {
        if (mNotifications == null) return;
        mNotifications.setText("");
        mNotifications.setVisibility(View.GONE);
    }

    private void releaseMessage() {
        mPending = null;
        mContext.getSystemService(SensorManager.class).unregisterListener(mPoseListener);
        if (mMessageLock != null && mMessageLock.isHeld()) mMessageLock.release();
    }

    /** The clock page never lists notifications: a message is on the back only while it shows. */
    private void refreshNotifications() {
        if (mRoot == null) return;
        if (!mMessageShown) clearMessage();
    }

    private final MediaController.Callback mMediaCallback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { refreshMedia(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { refreshMedia(); }
        @Override public void onSessionDestroyed() { setMedia(null); }
    };

    private void sessionsChanged(List<MediaController> controllers) {
        MediaController pick = null;
        if (controllers != null) {
            for (MediaController c : controllers) {
                PlaybackState s = c.getPlaybackState();
                if (pick == null) pick = c;
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { pick = c; break; }
            }
        }
        setMedia(pick);
    }

    private void setMedia(MediaController controller) {
        if (mMedia != null) {
            try { mMedia.unregisterCallback(mMediaCallback); } catch (Exception ignored) { }
        }
        mMedia = controller;
        if (controller != null) controller.registerCallback(mMediaCallback, mHandler);
        refreshMedia();
    }

    private void refreshMedia() {
        if (mRoot == null) return;
        MediaController media = mMedia;
        MediaMetadata md = media == null ? null : media.getMetadata();
        PlaybackState state = media == null ? null : media.getPlaybackState();
        boolean active = state != null && (state.getState() == PlaybackState.STATE_PLAYING
                || state.getState() == PlaybackState.STATE_PAUSED
                || state.getState() == PlaybackState.STATE_BUFFERING);
        if (!pref(Prefs.REAR_MEDIA) || md == null || !active) {
            mMediaTitle.setVisibility(View.GONE);
            mMediaRow.setVisibility(View.GONE);
            return;
        }
        String title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
        String artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        mMediaTitle.setText(TextUtils.isEmpty(artist) ? title : title + " \u2014 " + artist);
        mMediaTitle.setVisibility(View.VISIBLE);
        mMediaRow.setVisibility(View.VISIBLE);
    }

    private void playPause() {
        if (mMedia == null) return;
        PlaybackState s = mMedia.getPlaybackState();
        if (s != null && s.getState() == PlaybackState.STATE_PLAYING) {
            mMedia.getTransportControls().pause();
        } else {
            mMedia.getTransportControls().play();
        }
    }

    // ---- the rear display's power ---------------------------------------------------------

    private boolean frontLit() {
        Display front = mDisplays.getDisplay(Display.DEFAULT_DISPLAY);
        return front != null && front.getState() == Display.STATE_ON;
    }

    /**
     * The rear display's power group alone, through the power manager's per-display calls. Not
     * a KEYCODE_SLEEP sent to that display: measured on this family of phones, that puts the
     * front to sleep whatever display it names.
     */
    private void setRearAwake(boolean awake) {
        if (mRear == null) return;
        if (awake && mCovered) return;
        if (awake) mWakeRequests++;
        int id = mRear.getDisplayId();
        long now = SystemClock.uptimeMillis();
        try {
            IPowerManager pm = IPowerManager.Stub.asInterface(ServiceManager.getService(Context.POWER_SERVICE));
            if (awake) {
                pm.wakeUpWithDisplayId(now, PowerManager.WAKE_REASON_APPLICATION, "MiControl:rear",
                        mContext.getOpPackageName(), id);
            } else {
                pm.goToSleepWithDisplayId(id, now, PowerManager.GO_TO_SLEEP_REASON_APPLICATION, 0);
            }
        } catch (Exception e) {
            Log.w(TAG, "rear " + (awake ? "wake" : "sleep") + ": " + e);
        }
    }

    private void sendKey(int displayId, int code) {
        InputManager im = mContext.getSystemService(InputManager.class);
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] { KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP }) {
            KeyEvent e = new KeyEvent(now, now, action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD);
            e.setDisplayId(displayId);
            try {
                im.injectInputEvent(e, InputManager.INJECT_INPUT_EVENT_MODE_ASYNC);
            } catch (Exception ex) {
                Log.w(TAG, "key " + code + ": " + ex);
            }
        }
    }

    // ---- covered: off ---------------------------------------------------------------------

    /** The proximity sensor on the back, by Xiaomi's name for it. */
    private Sensor rearProximity() {
        if (mRearProximity != null) return mRearProximity;
        SensorManager sm = mContext.getSystemService(SensorManager.class);
        Sensor pick = null;
        for (Sensor s : sm.getSensorList(Sensor.TYPE_ALL)) {
            String type = String.valueOf(s.getStringType());
            boolean back = "xiaomi.sensor.proxmity_back".equals(type)
                    || type.matches("(?i).*prox.*(back|rear|sub).*|.*(back|rear|sub).*prox.*");
            if (!back) continue;
            if (pick == null || (s.isWakeUpSensor() && !pick.isWakeUpSensor())) pick = s;
        }
        if (pick == null) Log.w(TAG, "no rear proximity sensor: covering the back does nothing");
        else Log.i(TAG, "rear proximity sensor: " + pick.getName());
        mRearProximity = pick;
        return pick;
    }

    private final Runnable mCoveredLongEnough = () -> {
        if (!mCovered || mRear == null || mRear.getState() != Display.STATE_ON) return;
        // Not during a photo: the sensor sits by the lenses, where fingers are.
        if (mPreview != null && mPreview.getVisibility() == View.VISIBLE) return;
        Log.i(TAG, "the back is covered: off");
        setRearAwake(false);
    };

    private final SensorEventListener mCoverListener = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent e) {
            boolean covered = e.values[0] < Math.max(e.sensor.getMaximumRange(), 1f) * 0.5f;
            if (covered == mCovered) return;
            mCovered = covered;
            mHandler.removeCallbacks(mCoveredLongEnough);
            if (covered) mHandler.postDelayed(mCoveredLongEnough, COVER_MS);
        }
        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
    };

    /** Watched only while the back is lit: off, there is nothing to switch off. */
    private void watchCover(boolean on) {
        if (on == mWatchingCover) return;
        Sensor s = rearProximity();
        if (s == null) return;
        SensorManager sm = mContext.getSystemService(SensorManager.class);
        mWatchingCover = on;
        if (on) {
            sm.registerListener(mCoverListener, s, SensorManager.SENSOR_DELAY_NORMAL, mHandler);
        } else {
            sm.unregisterListener(mCoverListener);
            mHandler.removeCallbacks(mCoveredLongEnough);
            mCovered = false;
        }
    }

    // ---- the camera, from the back --------------------------------------------------------

    /**
     * Opens the phone's camera on the front (over the lock screen if locked); its viewfinder
     * then shows on the back by itself. Video has no entry over a lock screen: locked, the
     * photo camera comes up.
     */
    private void openCamera(boolean video) {
        try {
            IPowerManager pm = IPowerManager.Stub.asInterface(ServiceManager.getService(Context.POWER_SERVICE));
            pm.wakeUpWithDisplayId(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_APPLICATION,
                    "MiControl:camera", mContext.getOpPackageName(), Display.DEFAULT_DISPLAY);
        } catch (Exception e) {
            Log.w(TAG, "front wake: " + e);
        }
        boolean locked = mContext.getSystemService(KeyguardManager.class).isKeyguardLocked();

        boolean aperture;
        try {
            mContext.getPackageManager().getApplicationInfo(APERTURE, 0);
            aperture = true;
        } catch (Exception e) {
            aperture = false;
        }
        // Started from the back, photo or video, the viewfinder shows. Video started on the
        // front does not (the owner, 2026-12-27).
        mHandler.removeCallbacks(mVideoOver);
        mFromBack = true;
        mClosing = false;
        mHandler.postDelayed(mVideoOver, 8000);
        Intent intent;
        if (video && !locked && aperture) {
            intent = new Intent().setComponent(new ComponentName(APERTURE, APERTURE + ".VideoCamera"));
        } else {
            intent = new Intent(locked ? "android.media.action.STILL_IMAGE_CAMERA_SECURE"
                    : "android.media.action.STILL_IMAGE_CAMERA");
            if (aperture) intent.setPackage(APERTURE);
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            mContext.startActivityAsUser(intent,
                    ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
                    android.os.UserHandle.CURRENT);
        } catch (Exception e) {
            Log.w(TAG, "camera launch: " + e);
        }
    }

    private void onDoubleTap() {
        mHandler.post(() -> {
            // Lit, its touches are ordinary ones and go to the views (see mSleepTaps).
            if (mRear == null || mRear.getState() == Display.STATE_ON) return;
            if (SystemClock.uptimeMillis() < mNoWakeUntil) return;
            mCovered = false;
            if (pref(Prefs.REAR_DOUBLE_TAP)) {
                mNoSleepUntil = SystemClock.uptimeMillis() + 500;
                setRearAwake(true);
            }
        });
    }

    /** Raw touches count only while the rear display is off: lit, it has its own. */
    private void rearStateChanged() {
        if (mRear == null) return;
        boolean off = mRear.getState() != Display.STATE_ON;
        if (pref(Prefs.REAR_DOUBLE_TAP)) mTouchWake.start();
        else mTouchWake.stop();
        mTouchWake.quiet(off ? 0 : 300);
        watchCover(!off && pref(Prefs.REAR_COVER_OFF));
        if (!off) {
            refreshClock();
            refreshNotifications();
        }
    }

    // ---- the viewfinder -------------------------------------------------------------------

    private boolean wantPreview() {
        String why = noPreviewReason();
        if (!java.util.Objects.equals(why, mNoPreviewWhy)) {
            mNoPreviewWhy = why;
            // Only while a camera is open: otherwise there is nothing to explain.
            if (why != null && !mOpenCameras.isEmpty()) Log.i(TAG, "no viewfinder: " + why);
        }
        return why == null;
    }
    private String mNoPreviewWhy = "";

    /** Why the back shows no viewfinder now; null when it should. */
    private String noPreviewReason() {
        if (!pref(Prefs.REAR_CAMERA)) return "switched off";
        if (mOpenCameras.isEmpty()) return "no camera open";
        if (mClosing) return "closing";
        if (!frontLit()) return "front screen off";
        if (SystemClock.uptimeMillis() - mOpenedAt < SETTLE_MS) return "camera just opened";
        ActivityManager.RunningTaskInfo top = topTask();
        // The picture on the back is the whole front display. It is shown only while the app
        // that holds the camera is what is on the front: never the home screen, never another app.
        if (top == null || top.topActivity == null
                || !mCameraApps.contains(top.topActivity.getPackageName())) {
            return "the camera app is not on the front";
        }
        // A keyboard on the front would be mirrored with whatever is typed.
        if (keyboardShown()) return "keyboard showing";
        if (mFromBack) return null;
        // Opened on the front: the back shows photos being taken, nothing else.
        if (APERTURE.equals(top.topActivity.getPackageName()) && mApertureMode != null) {
            return "PHOTO".equals(mApertureMode) ? null : "camera mode " + mApertureMode;
        }
        return takingVideo(top) ? "video" : null;
    }

    /**
     * Whether the keyboard is on the front display now, from that display's insets. (The
     * keyboard window's touch region will not do: it is not empty while the keyboard hides.)
     */
    private boolean keyboardShown() {
        try {
            android.view.InsetsState state = new android.view.InsetsState();
            android.view.WindowManagerGlobal.getWindowManagerService()
                    .getWindowInsets(Display.DEFAULT_DISPLAY, null, state);
            return state.isSourceOrDefaultVisible(android.view.InsetsSource.ID_IME,
                    android.view.WindowInsets.Type.ime());
        } catch (Exception e) {
            if (!mKeyboardUnknown) Log.w(TAG, "keyboard state unknown: " + e);
            mKeyboardUnknown = true;
            return false;
        }
    }
    private boolean mKeyboardUnknown;

    /**
     * While a camera is open the keyboard is looked for a few times a second: nothing tells an
     * app that another app's keyboard came up.
     */
    private final Runnable mWatchFront = new Runnable() {
        @Override public void run() {
            mWatchingFront = false;
            if (mOpenCameras.isEmpty() || !pref(Prefs.REAR_CAMERA)) return;
            updatePreview();
            watchFront();
        }
    };
    private boolean mWatchingFront;

    private void watchFront() {
        if (mWatchingFront || mOpenCameras.isEmpty()) return;
        mWatchingFront = true;
        mHandler.postDelayed(mWatchFront, 400);
    }

    /**
     * The viewfinder is the whole front display, mirrored. While it shows, the front must show
     * the camera app and nothing of anyone else's: no notification banners, no notification
     * shade, no quick settings. The status bar service drops the request by itself if this
     * process dies.
     */
    private void guardFront(boolean on) {
        if (on == mFrontGuarded) return;
        try {
            android.app.StatusBarManager sb = mContext.getSystemService(android.app.StatusBarManager.class);
            sb.disable(on ? android.app.StatusBarManager.DISABLE_EXPAND
                    | android.app.StatusBarManager.DISABLE_NOTIFICATION_ALERTS
                    : android.app.StatusBarManager.DISABLE_NONE);
            sb.disable2(on ? android.app.StatusBarManager.DISABLE2_NOTIFICATION_SHADE
                    | android.app.StatusBarManager.DISABLE2_QUICK_SETTINGS
                    : android.app.StatusBarManager.DISABLE2_NONE);
            mFrontGuarded = on;
        } catch (Exception e) {
            Log.w(TAG, "status bar guard: " + e);
        }
    }
    private boolean mFrontGuarded;

    private ActivityManager.RunningTaskInfo topTask() {
        try {
            List<ActivityManager.RunningTaskInfo> tasks =
                    mContext.getSystemService(ActivityManager.class).getRunningTasks(1);
            return tasks.isEmpty() ? null : tasks.get(0);
        } catch (Exception e) {
            Log.w(TAG, "top task: " + e);
            return null;
        }
    }

    /**
     * For a camera opened on the front: no viewfinder on the back for video. A camera app does
     * not say which mode it is in, so video is taken to be either of: the task was started as
     * the video camera, or sound is being recorded while a camera is open.
     */
    private boolean takingVideo(ActivityManager.RunningTaskInfo t) {
        // The video entry of a camera app is usually an alias of its one activity (Aperture:
        // .VideoCamera -> .CaptureActivity), so the top activity's name does not say "video":
        // the task's first intent does.
        if (saysVideo(t.topActivity) || saysVideo(t.origActivity)) return true;
        if (t.baseIntent != null) {
            if (saysVideo(t.baseIntent.getComponent())) return true;
            String action = String.valueOf(t.baseIntent.getAction());
            if (action.contains("VIDEO_CAMERA") || action.contains("VIDEO_CAPTURE")) return true;
        }
        try {
            return !mContext.getSystemService(android.media.AudioManager.class)
                    .getActiveRecordingConfigurations().isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean saysVideo(ComponentName c) {
        return c != null && c.getClassName().toLowerCase().contains("video");
    }

    private void updatePreview() {
        if (mRoot == null) return;
        watchFront();
        boolean want = wantPreview();
        boolean shown = mPreview.getVisibility() == View.VISIBLE;
        if (want == shown) return;
        if (want) {
            mInfo.setVisibility(View.GONE);
            mPreview.setVisibility(View.VISIBLE);
            mClose.setVisibility(View.VISIBLE);
            mParams.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            mWm.updateViewLayout(mRoot, mParams);
            setRearAwake(true);
            if (mPreview.isAvailable()) startMirror(mPreview.getSurfaceTexture());
            Log.i(TAG, "viewfinder on the back");
        } else {
            stopMirror();
            mPreview.setVisibility(View.GONE);
            mClose.setVisibility(View.GONE);
            mInfo.setVisibility(View.VISIBLE);
            mParams.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            mWm.updateViewLayout(mRoot, mParams);
            // The back was lit for the photo: off again with the camera, unless it is kept on
            // with the front.
            if (!frontLit() || !pref(Prefs.REAR_WAKE_WITH_FRONT)) setRearAwake(false);
        }
    }

    private Point frontSize() {
        Point p = new Point();
        mDisplays.getDisplay(Display.DEFAULT_DISPLAY).getRealSize(p);
        return p;
    }

    /** A virtual display that mirrors the front, drawn into the texture on the back. */
    private void startMirror(SurfaceTexture st) {
        if (mMirror != null || !wantPreview()) return;
        Point front = frontSize();
        st.setDefaultBufferSize(front.x, front.y);
        mMirrorSurface = new Surface(st);
        guardFront(true);
        if (!mFrontGuarded) {
            // Without the guard a banner could reach the back: no viewfinder then.
            mMirrorSurface.release();
            mMirrorSurface = null;
            return;
        }
        try {
            mMirror = mDisplays.createVirtualDisplay("MiControlViewfinder", front.x, front.y, 420,
                    mMirrorSurface, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR);
        } catch (Exception e) {
            Log.e(TAG, "no mirroring display", e);
        }
        if (mMirror == null) {
            mMirrorSurface.release();
            mMirrorSurface = null;
            guardFront(false);
            return;
        }
        placeMirror();
    }

    private void stopMirror() {
        if (mMirror != null) {
            try { mMirror.release(); } catch (Exception ignored) { }
            mMirror = null;
        }
        if (mMirrorSurface != null) {
            mMirrorSurface.release();
            mMirrorSurface = null;
        }
        guardFront(false);
    }

    /**
     * Crops the mirrored front to the viewfinder and scales it to cover the whole back, its
     * middle kept. The viewfinder's place is not something a camera app tells anybody: it is
     * taken as a 4:3 picture under a top bar, where most keep it.
     */
    private void placeMirror() {
        int w = mPreview.getWidth(), h = mPreview.getHeight();
        if (w == 0 || h == 0) return;
        Point front = frontSize();
        Rect view = front.y >= front.x
                ? new Rect(0, front.y * 9 / 100, front.x, front.y * 9 / 100 + front.x * 4 / 3)
                : new Rect(0, 0, front.x, front.y);
        float scale = Math.max(w / (float) view.width(), h / (float) view.height());
        boolean flip = pref(Prefs.REAR_CAMERA_MIRROR);
        // The texture is stretched over the view before this matrix: undo that, then place.
        float sx = scale * front.x / w, sy = scale * front.y / h;
        Matrix m = new Matrix();
        if (flip) {
            m.setScale(-sx, sy);
            m.postTranslate(w / 2f + scale * view.exactCenterX(), h / 2f - scale * view.exactCenterY());
        } else {
            m.setScale(sx, sy);
            m.postTranslate(w / 2f - scale * view.exactCenterX(), h / 2f - scale * view.exactCenterY());
        }
        mPreview.setTransform(m);
    }
}
