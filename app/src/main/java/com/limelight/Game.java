package com.limelight;


import com.limelight.binding.PlatformBinding;
import com.limelight.binding.audio.AndroidAudioRenderer;
import com.limelight.binding.input.ControllerHandler;
import com.limelight.binding.input.DualSenseBattery;
import com.limelight.binding.input.DualSenseBluetoothOutput;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.binding.input.SimHubDsxUdpReceiver;
import com.limelight.binding.input.capture.InputCaptureManager;
import com.limelight.binding.input.capture.InputCaptureProvider;
import com.limelight.binding.input.touch.AbsoluteTouchContext;
import com.limelight.binding.input.touch.RelativeTouchContext;
import com.limelight.binding.input.driver.UsbDriverService;
import com.limelight.binding.input.evdev.EvdevListener;
import com.limelight.binding.input.touch.TouchContext;
import com.limelight.binding.input.virtual_controller.VirtualController;
import com.limelight.binding.video.CrashListener;
import com.limelight.binding.video.MediaCodecDecoderRenderer;
import com.limelight.binding.video.MediaCodecHelper;
import com.limelight.binding.video.PerfOverlayListener;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.NvConnectionListener;
import com.limelight.nvstream.StreamConfiguration;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.input.ControllerPacket;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.preferences.GlPreferences;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.QuickStreamSettings;
import com.limelight.ui.GameGestures;
import com.limelight.ui.QuickMenuLayout;
import com.limelight.ui.QuickMenuSection;
import com.limelight.ui.StreamView;
import com.limelight.utils.Dialog;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.ShortcutHelper;
import com.limelight.utils.SpinnerDialog;
import com.limelight.utils.UiHelper;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.TrafficStats;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.Manifest;
import android.os.Handler;
import android.os.IBinder;
import android.util.Rational;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.View.OnGenericMotionListener;
import android.view.View.OnSystemUiVisibilityChangeListener;
import android.view.View.OnTouchListener;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;
import android.widget.Toast;
import android.preference.PreferenceManager;

import java.io.ByteArrayInputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;


public class Game extends Activity implements SurfaceHolder.Callback,
        OnGenericMotionListener, OnTouchListener, NvConnectionListener, EvdevListener,
        OnSystemUiVisibilityChangeListener, GameGestures, StreamView.InputCallbacks,
        PerfOverlayListener, UsbDriverService.UsbDriverStateListener, View.OnKeyListener {
    private static final int REQUEST_BLUETOOTH_CONNECT = 4107;
    private DualSenseBluetoothOutput dualSenseOutput;
    private AndroidAudioRenderer audioRenderer;
    private SimHubDsxUdpReceiver simHubDsxReceiver;
    private View blackScreenOverlay;
    private ImageButton quickMenuButton;
    private ImageButton keyboardButton;
    private boolean blackScreenActive;
    private boolean magnifierEnabled;
    private boolean pinchZoomEnabled;
    private boolean zoomFollowsMouse;
    private float mouseX = 0.5f;
    private float mouseY = 0.5f;
    private boolean keyboardAfterDialog;
    private boolean zoomGestureActive;
    private boolean zoomGestureBlocked;
    private boolean fourFingerKeyboardCandidate;
    private long fourFingerDownTime;
    private float zoomLevel = 1.5f;
    private float zoomTranslateX;
    private float zoomTranslateY;
    private float lastZoomDistance;
    private float lastZoomCenterX;
    private float lastZoomCenterY;
    private float touchpadMouseSensitivity = 1.0f;
    private boolean gamepadOverlayEnabled = true;
    private boolean statsOverlayEnabled;
    private boolean leftTriggerHeld;
    private boolean rightTriggerHeld;
    private static final long QUICK_MENU_HOLD_MS = 650;
    private AlertDialog quickMenuDialog;
    private final Set<String> expandedQuickMenuSections = new HashSet<>();
    private KeyEvent quickMenuKeyDown;
    private boolean dualSenseTouchpadMouseSuppressed;
    private boolean lastPointerWasDualSense;
    private final int[] streamWindowLocation = new int[2];
    private static final String FLOATING_KEYBOARD_PREF = "quick_menu_floating_keyboard";
    private static final int SUNSHINE_MONITOR_COUNT = 12;
    private static final String[] QUICK_MENU_ITEMS = {
            QuickMenuLayout.BLACKOUT, "stream_settings", QuickMenuLayout.MONITOR,
            "magnifier", "zoom_controls", "pinch_zoom", "zoom_mouse",
            "triggers", "trigger_threshold", "trigger_strength", "rumble_haptics", "audio_haptics",
            "haptic_quality", "gamepad", "stats", "touch_sensitivity"
    };
    private static final int[] QUICK_MENU_LABELS = {
            R.string.quick_menu_screen_off, R.string.quick_stream_settings_title, R.string.quick_menu_monitor_switch,
            R.string.quick_menu_magnifier, R.string.quick_menu_zoom_level, R.string.quick_menu_pinch_zoom,
            R.string.quick_menu_zoom_mouse, R.string.quick_menu_trigger_vibration, R.string.quick_menu_trigger_threshold,
            R.string.quick_menu_trigger_strength, R.string.quick_menu_rumble_haptics, R.string.quick_menu_audio_haptics,
            R.string.quick_menu_haptic_buffer, R.string.quick_menu_gamepad, R.string.quick_menu_stats,
            R.string.quick_menu_touch_sensitivity
    };
    private static final String QUICK_MENU_ORDER_PREF = "quick_menu_order";
    private static final String QUICK_MENU_VISIBLE_PREF = "quick_menu_visible";
    private static final String HAPTIC_BUFFERING_MODE_PREF = "quick_menu_haptic_buffering_mode";
    private String decoderPerformanceText = "";
    private long previousRxBytes = -1;
    private long previousRxSampleMs;
    private float liveReceiveMbps;
    private final Handler bitrateHandler = new Handler();
    private final Runnable bitrateUpdater = new Runnable() {
        @Override public void run() {
            long now = System.currentTimeMillis();
            long bytes = TrafficStats.getUidRxBytes(android.os.Process.myUid());
            if (bytes >= 0 && previousRxBytes >= 0 && now > previousRxSampleMs) {
                liveReceiveMbps = (bytes - previousRxBytes) * 8.0f / (now - previousRxSampleMs) / 1000.0f;
            }
            previousRxBytes = bytes;
            previousRxSampleMs = now;
            refreshPerformanceOverlayText();
            if (connected && !isFinishing()) bitrateHandler.postDelayed(this, 1000);
        }
    };
    private int lastButtonState = 0;

    // Only 2 touches are supported
    private final TouchContext[] touchContextMap = new TouchContext[2];
    private long threeFingerDownTime = 0;

    private static final int REFERENCE_HORIZ_RES = 1280;
    private static final int REFERENCE_VERT_RES = 720;

    private static final int STYLUS_DOWN_DEAD_ZONE_DELAY = 100;
    private static final int STYLUS_DOWN_DEAD_ZONE_RADIUS = 20;

    private static final int STYLUS_UP_DEAD_ZONE_DELAY = 150;
    private static final int STYLUS_UP_DEAD_ZONE_RADIUS = 50;

    private static final int THREE_FINGER_TAP_THRESHOLD = 300;

    private ControllerHandler controllerHandler;
    private KeyboardTranslator keyboardTranslator;
    private VirtualController virtualController;

    private PreferenceConfiguration prefConfig;
    private SharedPreferences tombstonePrefs;

    private NvConnection conn;
    private SpinnerDialog spinner;
    private boolean displayedFailureDialog = false;
    private static final String STATE_RESUME_ONLY = "resume_only";
    private boolean reconnectRequested;
    private boolean resumeOnly;
    private boolean connecting = false;
    private boolean connected = false;
    private boolean autoEnterPip = false;
    private boolean surfaceCreated = false;
    private boolean attemptedConnection = false;
    private int suppressPipRefCount = 0;
    private String pcName;
    private String appName;
    private NvApp app;
    private float desiredRefreshRate;

    private InputCaptureProvider inputCaptureProvider;
    private int modifierFlags = 0;
    private boolean grabbedInput = true;
    private boolean cursorVisible = false;
    private boolean waitingForAllModifiersUp = false;
    private int specialKeyCode = KeyEvent.KEYCODE_UNKNOWN;
    private StreamView streamView;
    private long lastAbsTouchUpTime = 0;
    private long lastAbsTouchDownTime = 0;
    private float lastAbsTouchUpX, lastAbsTouchUpY;
    private float lastAbsTouchDownX, lastAbsTouchDownY;

    private boolean isHidingOverlays;
    private TextView notificationOverlayView;
    private int requestedNotificationOverlayVisibility = View.GONE;
    private TextView performanceOverlayView;

    private MediaCodecDecoderRenderer decoderRenderer;
    private boolean reportedCrash;

    private WifiManager.WifiLock highPerfWifiLock;
    private WifiManager.WifiLock lowLatencyWifiLock;

    private boolean connectedToUsbDriverService = false;
    private ServiceConnection usbDriverServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            UsbDriverService.UsbDriverBinder binder = (UsbDriverService.UsbDriverBinder) iBinder;
            binder.setListener(controllerHandler);
            binder.setStateListener(Game.this);
            binder.start();
            connectedToUsbDriverService = true;
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            connectedToUsbDriverService = false;
        }
    };

    public static final String EXTRA_HOST = "Host";
    public static final String EXTRA_PORT = "Port";
    public static final String EXTRA_HTTPS_PORT = "HttpsPort";
    public static final String EXTRA_APP_NAME = "AppName";
    public static final String EXTRA_APP_ID = "AppId";
    public static final String EXTRA_UNIQUEID = "UniqueId";
    public static final String EXTRA_PC_UUID = "UUID";
    public static final String EXTRA_PC_NAME = "PcName";
    public static final String EXTRA_APP_HDR = "HDR";
    public static final String EXTRA_SERVER_CERT = "ServerCert";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        resumeOnly = savedInstanceState != null && savedInstanceState.getBoolean(STATE_RESUME_ONLY);

        UiHelper.setLocale(this);

        // We don't want a title bar
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        // Full-screen
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);

        // If we're going to use immersive mode, we want to have
        // the entire screen
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);

        // Listen for UI visibility events
        getWindow().getDecorView().setOnSystemUiVisibilityChangeListener(this);

        // Change volume button behavior
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        // Inflate the content
        setContentView(R.layout.activity_game);

        // Start the spinner
        spinner = SpinnerDialog.displayDialog(this, getResources().getString(R.string.conn_establishing_title),
                getResources().getString(R.string.conn_establishing_msg), true);

        // Read the stream preferences
        prefConfig = PreferenceConfiguration.readPreferences(this);
        tombstonePrefs = Game.this.getSharedPreferences("DecoderTombstone", 0);
        initializeDualSenseOutput();

        // Choose the stream orientation before the video surface is created.
        setPreferredOrientationForCurrentDisplay();

        if (prefConfig.stretchVideo || shouldIgnoreInsetsForResolution(prefConfig.width, prefConfig.height)) {
            // Allow the activity to layout under notches if the fill-screen option
            // was turned on by the user or it's a full-screen native resolution
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                getWindow().getAttributes().layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            }
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                getWindow().getAttributes().layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
        }

        // Listen for non-touch events on the game surface
        streamView = findViewById(R.id.surfaceView);
        streamView.setOnGenericMotionListener(this);
        streamView.setOnKeyListener(this);
        streamView.setInputCallbacks(this);

        // Listen for touch events on the background touch view to enable trackpad mode
        // to work on areas outside of the StreamView itself. We use a separate View
        // for this rather than just handling it at the Activity level, because that
        // allows proper touch splitting, which the OSC relies upon.
        View backgroundTouchView = findViewById(R.id.backgroundTouchView);
        backgroundTouchView.setOnTouchListener(this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Request unbuffered input event dispatching for all input classes we handle here.
            // Without this, input events are buffered to be delivered in lock-step with VBlank,
            // artificially increasing input latency while streaming.
            streamView.requestUnbufferedDispatch(
                    InputDevice.SOURCE_CLASS_BUTTON | // Keyboards
                    InputDevice.SOURCE_CLASS_JOYSTICK | // Gamepads
                    InputDevice.SOURCE_CLASS_POINTER | // Touchscreens and mice (w/o pointer capture)
                    InputDevice.SOURCE_CLASS_POSITION | // Touchpads
                    InputDevice.SOURCE_CLASS_TRACKBALL // Mice (pointer capture)
            );
            backgroundTouchView.requestUnbufferedDispatch(
                    InputDevice.SOURCE_CLASS_BUTTON | // Keyboards
                    InputDevice.SOURCE_CLASS_JOYSTICK | // Gamepads
                    InputDevice.SOURCE_CLASS_POINTER | // Touchscreens and mice (w/o pointer capture)
                    InputDevice.SOURCE_CLASS_POSITION | // Touchpads
                    InputDevice.SOURCE_CLASS_TRACKBALL // Mice (pointer capture)
            );
        }

        notificationOverlayView = findViewById(R.id.notificationOverlay);
        blackScreenOverlay = findViewById(R.id.blackScreenOverlay);
        quickMenuButton = findViewById(R.id.quickMenuButton);
        keyboardButton = findViewById(R.id.keyboardButton);
        keyboardButton.setOnClickListener(v -> toggleKeyboard());
        quickMenuButton.setVisibility(View.GONE);
        quickMenuButton.setOnClickListener(v -> showQuickMenu());
        SharedPreferences quickPrefs = PreferenceManager.getDefaultSharedPreferences(this);
        gamepadOverlayEnabled = quickPrefs.getBoolean("quick_menu_gamepad_overlay", prefConfig.onscreenController);
        statsOverlayEnabled = quickPrefs.getBoolean("quick_menu_stats_overlay", prefConfig.enablePerfOverlay);
        touchpadMouseSensitivity = quickPrefs.getInt("quick_menu_touch_sensitivity", 60) / 100.0f;
        pinchZoomEnabled = quickPrefs.getBoolean("quick_menu_pinch_zoom", false);
        zoomFollowsMouse = quickPrefs.getBoolean("quick_menu_zoom_follows_mouse", false);
        zoomLevel = Math.min(maxZoomLevel(), quickPrefs.getFloat(zoomLevelPreference(),
                quickPrefs.getFloat("quick_menu_zoom_level", 1.5f)));
        magnifierEnabled = quickPrefs.getBoolean("quick_menu_magnifier_enabled", zoomFollowsMouse);
        streamView.addOnLayoutChangeListener((view, left, top, right, bottom,
                                             oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                if (zoomFollowsMouse) centerZoomOnMouse();
                else applyZoomTransform();
            }
        });

        performanceOverlayView = findViewById(R.id.performanceOverlay);

        inputCaptureProvider = InputCaptureManager.getInputCaptureProvider(this, this,
                isTelevisionMode() && prefConfig.gamepadTouchpadAsMouse);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            streamView.setOnCapturedPointerListener(new View.OnCapturedPointerListener() {
                @Override
                public boolean onCapturedPointer(View view, MotionEvent motionEvent) {
                    return handleMotionEvent(view, motionEvent);
                }
            });
        }

        // Warn the user if they're on a metered connection
        ConnectivityManager connMgr = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connMgr.isActiveNetworkMetered()) {
            displayTransientMessage(getResources().getString(R.string.conn_metered));
        }

        // Make sure Wi-Fi is fully powered up
        WifiManager wifiMgr = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        try {
            highPerfWifiLock = wifiMgr.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Moonlight High Perf Lock");
            highPerfWifiLock.setReferenceCounted(false);
            highPerfWifiLock.acquire();

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                lowLatencyWifiLock = wifiMgr.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "Moonlight Low Latency Lock");
                lowLatencyWifiLock.setReferenceCounted(false);
                lowLatencyWifiLock.acquire();
            }
        } catch (SecurityException e) {
            // Some Samsung Galaxy S10+/S10e devices throw a SecurityException from
            // WifiLock.acquire() even though we have android.permission.WAKE_LOCK in our manifest.
            e.printStackTrace();
        }

        appName = Game.this.getIntent().getStringExtra(EXTRA_APP_NAME);
        pcName = Game.this.getIntent().getStringExtra(EXTRA_PC_NAME);

        String host = Game.this.getIntent().getStringExtra(EXTRA_HOST);
        int port = Game.this.getIntent().getIntExtra(EXTRA_PORT, NvHTTP.DEFAULT_HTTP_PORT);
        int httpsPort = Game.this.getIntent().getIntExtra(EXTRA_HTTPS_PORT, 0); // 0 is treated as unknown
        int appId = Game.this.getIntent().getIntExtra(EXTRA_APP_ID, StreamConfiguration.INVALID_APP_ID);
        String uniqueId = Game.this.getIntent().getStringExtra(EXTRA_UNIQUEID);
        boolean appSupportsHdr = Game.this.getIntent().getBooleanExtra(EXTRA_APP_HDR, false);
        byte[] derCertData = Game.this.getIntent().getByteArrayExtra(EXTRA_SERVER_CERT);

        app = new NvApp(appName != null ? appName : "app", appId, appSupportsHdr);

        X509Certificate serverCert = null;
        try {
            if (derCertData != null) {
                serverCert = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(derCertData));
            }
        } catch (CertificateException e) {
            e.printStackTrace();
        }

        if (appId == StreamConfiguration.INVALID_APP_ID) {
            finish();
            return;
        }

        // Initialize the MediaCodec helper before creating the decoder
        GlPreferences glPrefs = GlPreferences.readPreferences(this);
        MediaCodecHelper.initialize(this, glPrefs.glRenderer);

        // Check if the user has enabled HDR
        boolean willStreamHdr = false;
        if (prefConfig.enableHdr) {
            // Start our HDR checklist
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                Display display = getWindowManager().getDefaultDisplay();
                Display.HdrCapabilities hdrCaps = display.getHdrCapabilities();

                // We must now ensure our display is compatible with HDR10
                if (hdrCaps != null) {
                    // getHdrCapabilities() returns null on Lenovo Lenovo Mirage Solo (vega), Android 8.0
                    for (int hdrType : hdrCaps.getSupportedHdrTypes()) {
                        if (hdrType == Display.HdrCapabilities.HDR_TYPE_HDR10) {
                            willStreamHdr = true;
                            break;
                        }
                    }
                }

                if (!willStreamHdr) {
                    // Nope, no HDR for us :(
                    Toast.makeText(this, "Display does not support HDR10", Toast.LENGTH_LONG).show();
                }
            }
            else {
                Toast.makeText(this, "HDR requires Android 7.0 or later", Toast.LENGTH_LONG).show();
            }
        }

        // Check if the user has enabled performance stats overlay
        if (statsOverlayEnabled) {
            performanceOverlayView.setVisibility(View.VISIBLE);
        }

        decoderRenderer = new MediaCodecDecoderRenderer(
                this,
                prefConfig,
                new CrashListener() {
                    @Override
                    public void notifyCrash(Exception e) {
                        // The MediaCodec instance is going down due to a crash
                        // let's tell the user something when they open the app again

                        // We must use commit because the app will crash when we return from this function
                        tombstonePrefs.edit().putInt("CrashCount", tombstonePrefs.getInt("CrashCount", 0) + 1).commit();
                        reportedCrash = true;
                    }
                },
                tombstonePrefs.getInt("CrashCount", 0),
                connMgr.isActiveNetworkMetered(),
                willStreamHdr,
                glPrefs.glRenderer,
                this);

        // Don't stream HDR if the decoder can't support it
        if (willStreamHdr && !decoderRenderer.isHevcMain10Hdr10Supported() && !decoderRenderer.isAv1Main10Supported()) {
            willStreamHdr = false;
            Toast.makeText(this, "Decoder does not support HDR10 profile", Toast.LENGTH_LONG).show();
        }

        // Display a message to the user if HEVC was forced on but we still didn't find a decoder
        if (prefConfig.videoFormat == PreferenceConfiguration.FormatOption.FORCE_HEVC && !decoderRenderer.isHevcSupported()) {
            Toast.makeText(this, "No HEVC decoder found", Toast.LENGTH_LONG).show();
        }

        // Display a message to the user if AV1 was forced on but we still didn't find a decoder
        if (prefConfig.videoFormat == PreferenceConfiguration.FormatOption.FORCE_AV1 && !decoderRenderer.isAv1Supported()) {
            Toast.makeText(this, "No AV1 decoder found", Toast.LENGTH_LONG).show();
        }

        // H.264 is always supported
        int supportedVideoFormats = MoonBridge.VIDEO_FORMAT_H264;
        if (decoderRenderer.isHevcSupported()) {
            supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_H265;
            if (willStreamHdr && decoderRenderer.isHevcMain10Hdr10Supported()) {
                supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_H265_MAIN10;
            }
        }
        if (decoderRenderer.isAv1Supported()) {
            supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_AV1_MAIN8;
            if (willStreamHdr && decoderRenderer.isAv1Main10Supported()) {
                supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_AV1_MAIN10;
            }
        }

        int gamepadMask = ControllerHandler.getAttachedControllerMask(this);
        if (!prefConfig.multiController) {
            // Always set gamepad 1 present for when multi-controller is
            // disabled for games that don't properly support detection
            // of gamepads removed and replugged at runtime.
            gamepadMask = 1;
        }
        if (prefConfig.onscreenController) {
            // If we're using OSC, always set at least gamepad 1.
            gamepadMask |= 1;
        }

        // Set to the optimal mode for streaming
        float displayRefreshRate = prepareDisplayForRendering();
        LimeLog.info("Display refresh rate: "+displayRefreshRate);

        // If the user requested frame pacing using a capped FPS, we will need to change our
        // desired FPS setting here in accordance with the active display refresh rate.
        int roundedRefreshRate = Math.round(displayRefreshRate);
        int chosenFrameRate = prefConfig.fps;
        if (prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_CAP_FPS) {
            if (prefConfig.fps >= roundedRefreshRate) {
                if (prefConfig.fps > roundedRefreshRate + 3) {
                    // Use frame drops when rendering above the screen frame rate
                    prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                    LimeLog.info("Using drop mode for FPS > Hz");
                } else if (roundedRefreshRate <= 49) {
                    // Let's avoid clearly bogus refresh rates and fall back to legacy rendering
                    prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                    LimeLog.info("Bogus refresh rate: " + roundedRefreshRate);
                }
                else {
                    chosenFrameRate = roundedRefreshRate - 1;
                    LimeLog.info("Adjusting FPS target for screen to " + chosenFrameRate);
                }
            }
        }

        StreamConfiguration config = new StreamConfiguration.Builder()
                .setResolution(prefConfig.width, prefConfig.height)
                .setLaunchRefreshRate(prefConfig.fps)
                .setRefreshRate(chosenFrameRate)
                .setApp(app)
                .setBitrate(prefConfig.bitrate)
                .setEnableSops(prefConfig.enableSops)
                .enableLocalAudioPlayback(prefConfig.playHostAudio)
                .setMaxPacketSize(1392)
                .setRemoteConfiguration(StreamConfiguration.STREAM_CFG_AUTO) // NvConnection will perform LAN and VPN detection
                .setSupportedVideoFormats(supportedVideoFormats)
                .setAttachedGamepadMask(gamepadMask)
                .setClientRefreshRateX100((int)(displayRefreshRate * 100))
                .setAudioConfiguration(prefConfig.audioConfiguration)
                .setColorSpace(decoderRenderer.getPreferredColorSpace())
                .setColorRange(decoderRenderer.getPreferredColorRange())
                .setPersistGamepadsAfterDisconnect(!prefConfig.multiController)
                .build();

        // Initialize the connection
        conn = new NvConnection(getApplicationContext(),
                new ComputerDetails.AddressTuple(host, port),
                httpsPort, uniqueId, config,
                PlatformBinding.getCryptoProvider(this), serverCert, resumeOnly);
        conn.setMouseMotionListener((x, y, width, height, absolute) ->
                runOnUiThread(() -> trackMouseMotion(x, y, width, height, absolute)));
        controllerHandler = new ControllerHandler(this, conn, this, prefConfig);
        controllerHandler.setDualSenseBluetoothOutput(dualSenseOutput);
        keyboardTranslator = new KeyboardTranslator();

        InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
        inputManager.registerInputDeviceListener(keyboardTranslator, null);

        // Initialize touch contexts
        for (int i = 0; i < touchContextMap.length; i++) {
            if (!prefConfig.touchscreenTrackpad) {
                touchContextMap[i] = new AbsoluteTouchContext(conn, i, streamView);
            }
            else {
                touchContextMap[i] = new RelativeTouchContext(conn, i,
                        REFERENCE_HORIZ_RES, REFERENCE_VERT_RES,
                        streamView, prefConfig);
            }
        }

        if (prefConfig.onscreenController) {
            // create virtual onscreen controller
            virtualController = new VirtualController(controllerHandler,
                    (FrameLayout)streamView.getParent(),
                    this);
            virtualController.refreshLayout();
            if (gamepadOverlayEnabled) virtualController.show();
        }

        if (prefConfig.usbDriver) {
            // Start the USB driver
            bindService(new Intent(this, UsbDriverService.class),
                    usbDriverServiceConnection, Service.BIND_AUTO_CREATE);
        }

        if (!decoderRenderer.isAvcSupported()) {
            if (spinner != null) {
                spinner.dismiss();
                spinner = null;
            }

            // If we can't find an AVC decoder, we can't proceed
            Dialog.displayDialog(this, getResources().getString(R.string.conn_error_title),
                    "This device or ROM doesn't support hardware accelerated H.264 playback.", true);
            return;
        }

        // The connection will be started when the surface gets created
        streamView.getHolder().addCallback(this);
    }

    private void setPreferredOrientationForCurrentDisplay() {
        Display display = getWindowManager().getDefaultDisplay();

        if (usePortraitStream()) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
            return;
        }

        // For semi-square displays, we use more complex logic to determine which orientation to use (if any)
        if (PreferenceConfiguration.isSquarishScreen(display)) {
            int desiredOrientation = Configuration.ORIENTATION_UNDEFINED;

            // OSC doesn't properly support portrait displays, so don't use it in portrait mode by default
            if (prefConfig.onscreenController) {
                desiredOrientation = Configuration.ORIENTATION_LANDSCAPE;
            }

            // For native resolution, we will lock the orientation to the one that matches the specified resolution
            if (PreferenceConfiguration.isNativeResolution(prefConfig.width, prefConfig.height)) {
                if (prefConfig.width > prefConfig.height) {
                    desiredOrientation = Configuration.ORIENTATION_LANDSCAPE;
                }
                else {
                    desiredOrientation = Configuration.ORIENTATION_PORTRAIT;
                }
            }

            if (desiredOrientation == Configuration.ORIENTATION_LANDSCAPE) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
            }
            else if (desiredOrientation == Configuration.ORIENTATION_PORTRAIT) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
            }
            else {
                // If we don't have a reason to lock to portrait or landscape, allow any orientation
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
            }
        }
        else {
            // For regular displays, we always request landscape
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
        }
    }

    private boolean usePortraitStream() {
        return prefConfig.portraitStream && PreferenceConfiguration.supportsPortraitStream(this);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // Set requested orientation for possible new screen size
        setPreferredOrientationForCurrentDisplay();

        if (virtualController != null) {
            // Refresh layout of OSC for possible new screen size
            virtualController.refreshLayout();
        }

        // Hide on-screen overlays in PiP mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (isInPictureInPictureMode()) {
                isHidingOverlays = true;

                if (virtualController != null) {
                    virtualController.hide();
                }

                performanceOverlayView.setVisibility(View.GONE);
                notificationOverlayView.setVisibility(View.GONE);

                // Disable sensors while in PiP mode
                controllerHandler.disableSensors();

                // Update GameManager state to indicate we're in PiP (still gaming, but interruptible)
                UiHelper.notifyStreamEnteringPiP(this);
            }
            else {
                isHidingOverlays = false;

                // Restore overlays to previous state when leaving PiP

                if (virtualController != null && gamepadOverlayEnabled) {
                    virtualController.show();
                }

                if (statsOverlayEnabled) {
                    performanceOverlayView.setVisibility(View.VISIBLE);
                }

                notificationOverlayView.setVisibility(requestedNotificationOverlayVisibility);

                // Enable sensors again after exiting PiP
                controllerHandler.enableSensors();

                // Update GameManager state to indicate we're out of PiP (gaming, non-interruptible)
                UiHelper.notifyStreamExitingPiP(this);
            }
        }
    }

    @TargetApi(Build.VERSION_CODES.O)
    private PictureInPictureParams getPictureInPictureParams(boolean autoEnter) {
        PictureInPictureParams.Builder builder =
                new PictureInPictureParams.Builder()
                        .setAspectRatio(new Rational(prefConfig.width, prefConfig.height))
                        .setSourceRectHint(new Rect(
                                streamView.getLeft(), streamView.getTop(),
                                streamView.getRight(), streamView.getBottom()));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter);
            builder.setSeamlessResizeEnabled(true);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (appName != null) {
                builder.setTitle(appName);
                if (pcName != null) {
                    builder.setSubtitle(pcName);
                }
            }
            else if (pcName != null) {
                builder.setTitle(pcName);
            }
        }

        return builder.build();
    }

    private void updatePipAutoEnter() {
        if (!prefConfig.enablePip) {
            return;
        }

        boolean autoEnter = connected && suppressPipRefCount == 0;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setPictureInPictureParams(getPictureInPictureParams(autoEnter));
        }
        else {
            autoEnterPip = autoEnter;
        }
    }

    public void setMetaKeyCaptureState(boolean enabled) {
        // Android has native keyboard capture support starting in API 36.1
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
            WindowManager.LayoutParams windowLayoutParams = getWindow().getAttributes();
            windowLayoutParams.setKeyboardCaptureEnabled(enabled);
            getWindow().setAttributes(windowLayoutParams);
        }
        else {
            // This uses custom APIs present on some Samsung devices to allow capture of
            // meta key events while streaming.
            try {
                Class<?> semWindowManager = Class.forName("com.samsung.android.view.SemWindowManager");
                Method getInstanceMethod = semWindowManager.getMethod("getInstance");
                Object manager = getInstanceMethod.invoke(null);

                if (manager != null) {
                    Class<?>[] parameterTypes = new Class<?>[2];
                    parameterTypes[0] = ComponentName.class;
                    parameterTypes[1] = boolean.class;
                    Method requestMetaKeyEventMethod = semWindowManager.getDeclaredMethod("requestMetaKeyEvent", parameterTypes);
                    requestMetaKeyEventMethod.invoke(manager, this.getComponentName(), enabled);
                }
                else {
                    LimeLog.warning("SemWindowManager.getInstance() returned null");
                }
            } catch (ClassNotFoundException ignored) {
            } catch (NoSuchMethodException e) {
                e.printStackTrace();
            } catch (InvocationTargetException e) {
                e.printStackTrace();
            } catch (IllegalAccessException e) {
                e.printStackTrace();
            }
        }
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();

        // PiP is only supported on Oreo and later, and we don't need to manually enter PiP on
        // Android S and later. On Android R, we will use onPictureInPictureRequested() instead.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (autoEnterPip) {
                try {
                    // This has thrown all sorts of weird exceptions on Samsung devices
                    // running Oreo. Just eat them and close gracefully on leave, rather
                    // than crashing.
                    enterPictureInPictureMode(getPictureInPictureParams(false));
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }
    }

    @Override
    @TargetApi(Build.VERSION_CODES.R)
    public boolean onPictureInPictureRequested() {
        // Enter PiP when requested unless we're on Android 12 which supports auto-enter.
        if (autoEnterPip && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            enterPictureInPictureMode(getPictureInPictureParams(false));
        }
        return true;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        if (!hasFocus) quickMenuKeyDown = null;

        // We can't guarantee the state of modifiers keys which may have
        // lifted while focus was not on us. Clear the modifier state.
        this.modifierFlags = 0;

        // With Android native pointer capture, capture is lost when focus is lost,
        // so it must be requested again when focus is regained.
        inputCaptureProvider.onWindowFocusChanged(hasFocus);
        if (hasFocus && keyboardAfterDialog) {
            streamView.post(this::openKeyboardAfterDialog);
        }
    }

    private boolean isRefreshRateEqualMatch(float refreshRate) {
        return refreshRate >= prefConfig.fps &&
                refreshRate <= prefConfig.fps + 3;
    }

    private boolean isRefreshRateGoodMatch(float refreshRate) {
        return refreshRate >= prefConfig.fps &&
                Math.round(refreshRate) % prefConfig.fps <= 3;
    }

    private boolean shouldIgnoreInsetsForResolution(int width, int height) {
        // Never ignore insets for non-native resolutions
        if (!PreferenceConfiguration.isNativeResolution(width, height)) {
            return false;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display display = getWindowManager().getDefaultDisplay();
            for (Display.Mode candidate : display.getSupportedModes()) {
                // Ignore insets if this is an exact match for the display resolution
                if ((width == candidate.getPhysicalWidth() && height == candidate.getPhysicalHeight()) ||
                        (height == candidate.getPhysicalWidth() && width == candidate.getPhysicalHeight())) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean mayReduceRefreshRate() {
        return prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_CAP_FPS ||
                prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_MAX_SMOOTHNESS ||
                (prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_BALANCED && prefConfig.reduceRefreshRate);
    }

    private float prepareDisplayForRendering() {
        Display display = getWindowManager().getDefaultDisplay();
        WindowManager.LayoutParams windowLayoutParams = getWindow().getAttributes();
        float displayRefreshRate;

        // On M, we can explicitly set the optimal display mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display.Mode bestMode = display.getMode();
            boolean isNativeResolutionStream = PreferenceConfiguration.isNativeResolution(prefConfig.width, prefConfig.height);
            boolean refreshRateIsGood = isRefreshRateGoodMatch(bestMode.getRefreshRate());
            boolean refreshRateIsEqual = isRefreshRateEqualMatch(bestMode.getRefreshRate());

            LimeLog.info("Current display mode: "+bestMode.getPhysicalWidth()+"x"+
                    bestMode.getPhysicalHeight()+"x"+bestMode.getRefreshRate());

            for (Display.Mode candidate : display.getSupportedModes()) {
                boolean refreshRateReduced = candidate.getRefreshRate() < bestMode.getRefreshRate();
                boolean resolutionReduced = candidate.getPhysicalWidth() < bestMode.getPhysicalWidth() ||
                        candidate.getPhysicalHeight() < bestMode.getPhysicalHeight();
                boolean resolutionFitsStream = candidate.getPhysicalWidth() >= prefConfig.width &&
                        candidate.getPhysicalHeight() >= prefConfig.height;

                LimeLog.info("Examining display mode: "+candidate.getPhysicalWidth()+"x"+
                        candidate.getPhysicalHeight()+"x"+candidate.getRefreshRate());

                if (candidate.getPhysicalWidth() > 4096 && prefConfig.width <= 4096) {
                    // Avoid resolutions options above 4K to be safe
                    continue;
                }

                // On non-4K streams, we force the resolution to never change unless it's above
                // 60 FPS, which may require a resolution reduction due to HDMI bandwidth limitations,
                // or it's a native resolution stream.
                if (prefConfig.width < 3840 && prefConfig.fps <= 60 && !isNativeResolutionStream) {
                    if (display.getMode().getPhysicalWidth() != candidate.getPhysicalWidth() ||
                            display.getMode().getPhysicalHeight() != candidate.getPhysicalHeight()) {
                        continue;
                    }
                }

                // Make sure the resolution doesn't regress unless if it's over 60 FPS
                // where we may need to reduce resolution to achieve the desired refresh rate.
                if (resolutionReduced && !(prefConfig.fps > 60 && resolutionFitsStream)) {
                    continue;
                }

                if (mayReduceRefreshRate() && refreshRateIsEqual && !isRefreshRateEqualMatch(candidate.getRefreshRate())) {
                    // If we had an equal refresh rate and this one is not, skip it. In min latency
                    // mode, we want to always prefer the highest frame rate even though it may cause
                    // microstuttering.
                    continue;
                }
                else if (refreshRateIsGood) {
                    // We've already got a good match, so if this one isn't also good, it's not
                    // worth considering at all.
                    if (!isRefreshRateGoodMatch(candidate.getRefreshRate())) {
                        continue;
                    }

                    if (mayReduceRefreshRate()) {
                        // User asked for the lowest possible refresh rate, so don't raise it if we
                        // have a good match already
                        if (candidate.getRefreshRate() > bestMode.getRefreshRate()) {
                            continue;
                        }
                    }
                    else {
                        // User asked for the highest possible refresh rate, so don't reduce it if we
                        // have a good match already
                        if (refreshRateReduced) {
                            continue;
                        }
                    }
                }
                else if (!isRefreshRateGoodMatch(candidate.getRefreshRate())) {
                    // We didn't have a good match and this match isn't good either, so just don't
                    // reduce the refresh rate.
                    if (refreshRateReduced) {
                        continue;
                    }
                } else {
                    // We didn't have a good match and this match is good. Prefer this refresh rate
                    // even if it reduces the refresh rate. Lowering the refresh rate can be beneficial
                    // when streaming a 60 FPS stream on a 90 Hz device. We want to select 60 Hz to
                    // match the frame rate even if the active display mode is 90 Hz.
                }

                bestMode = candidate;
                refreshRateIsGood = isRefreshRateGoodMatch(candidate.getRefreshRate());
                refreshRateIsEqual = isRefreshRateEqualMatch(candidate.getRefreshRate());
            }

            LimeLog.info("Best display mode: "+bestMode.getPhysicalWidth()+"x"+
                    bestMode.getPhysicalHeight()+"x"+bestMode.getRefreshRate());

            // Only apply new window layout parameters if we've actually changed the display mode
            if (display.getMode().getModeId() != bestMode.getModeId()) {
                // If we only changed refresh rate and we're on an OS that supports Surface.setFrameRate()
                // use that instead of using preferredDisplayModeId to avoid the possibility of triggering
                // bugs that can cause the system to switch from 4K60 to 4K24 on Chromecast 4K.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                        display.getMode().getPhysicalWidth() != bestMode.getPhysicalWidth() ||
                        display.getMode().getPhysicalHeight() != bestMode.getPhysicalHeight()) {
                    // Apply the display mode change
                    windowLayoutParams.preferredDisplayModeId = bestMode.getModeId();
                    getWindow().setAttributes(windowLayoutParams);
                }
                else {
                    LimeLog.info("Using setFrameRate() instead of preferredDisplayModeId due to matching resolution");
                }
            }
            else {
                LimeLog.info("Current display mode is already the best display mode");
            }

            displayRefreshRate = bestMode.getRefreshRate();
        }
        // On L, we can at least tell the OS that we want a refresh rate
        else {
            float bestRefreshRate = display.getRefreshRate();
            for (float candidate : display.getSupportedRefreshRates()) {
                LimeLog.info("Examining refresh rate: "+candidate);

                if (candidate > bestRefreshRate) {
                    // Ensure the frame rate stays around 60 Hz for <= 60 FPS streams
                    if (prefConfig.fps <= 60) {
                        if (candidate >= 63) {
                            continue;
                        }
                    }

                    bestRefreshRate = candidate;
                }
            }

            LimeLog.info("Selected refresh rate: "+bestRefreshRate);
            windowLayoutParams.preferredRefreshRate = bestRefreshRate;
            displayRefreshRate = bestRefreshRate;

            // Apply the refresh rate change
            getWindow().setAttributes(windowLayoutParams);
        }

        // Until Marshmallow, we can't ask for a 4K display mode, so we'll
        // need to hint the OS to provide one.
        boolean aspectRatioMatch = false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            // We'll calculate whether we need to scale by aspect ratio. If not, we'll use
            // setFixedSize so we can handle 4K properly. The only known devices that have
            // >= 4K screens have exactly 4K screens, so we'll be able to hit this good path
            // on these devices. On Marshmallow, we can start changing to 4K manually but no
            // 4K devices run 6.0 at the moment.
            Point screenSize = new Point(0, 0);
            display.getSize(screenSize);

            double screenAspectRatio = ((double)screenSize.y) / screenSize.x;
            double streamAspectRatio = ((double)prefConfig.height) / prefConfig.width;
            if (Math.abs(screenAspectRatio - streamAspectRatio) < 0.001) {
                LimeLog.info("Stream has compatible aspect ratio with output display");
                aspectRatioMatch = true;
            }
        }

        // Keep a landscape source proportional inside the portrait window.
        boolean fitLandscapeInPortrait = usePortraitStream() && prefConfig.width > prefConfig.height;
        if (!fitLandscapeInPortrait && (prefConfig.stretchVideo || aspectRatioMatch)) {
            // Set the surface to the size of the video
            streamView.getHolder().setFixedSize(prefConfig.width, prefConfig.height);
        }
        else {
            // Set the surface to scale based on the aspect ratio of the stream
            streamView.setDesiredAspectRatio((double)prefConfig.width / (double)prefConfig.height);
        }

        // Set the desired refresh rate that will get passed into setFrameRate() later
        desiredRefreshRate = displayRefreshRate;

        if (getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
                getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)) {
            // TVs may take a few moments to switch refresh rates, and we can probably assume
            // it will be eventually activated.
            // TODO: Improve this
            return displayRefreshRate;
        }
        else {
            // Use the lower of the current refresh rate and the selected refresh rate.
            // The preferred refresh rate may not actually be applied (ex: Battery Saver mode).
            return Math.min(getWindowManager().getDefaultDisplay().getRefreshRate(), displayRefreshRate);
        }
    }

    @SuppressLint("InlinedApi")
    private final Runnable hideSystemUi = new Runnable() {
            @Override
            public void run() {
                // TODO: Do we want to use WindowInsetsController here on R+ instead of
                // SYSTEM_UI_FLAG_IMMERSIVE_STICKY? They seem to do the same thing as of S...

                // In multi-window mode on N+, we need to drop our layout flags or we'll
                // be drawing underneath the system UI.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInMultiWindowMode()) {
                    Game.this.getWindow().getDecorView().setSystemUiVisibility(
                            View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
                }
                else {
                    // Use immersive mode
                    Game.this.getWindow().getDecorView().setSystemUiVisibility(
                            View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                            View.SYSTEM_UI_FLAG_FULLSCREEN |
                            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
                }
            }
    };

    private void hideSystemUi(int delay) {
        Handler h = getWindow().getDecorView().getHandler();
        if (h != null) {
            h.removeCallbacks(hideSystemUi);
            h.postDelayed(hideSystemUi, delay);
        }
    }

    @Override
    @TargetApi(Build.VERSION_CODES.N)
    public void onMultiWindowModeChanged(boolean isInMultiWindowMode) {
        super.onMultiWindowModeChanged(isInMultiWindowMode);

        // In multi-window, we don't want to use the full-screen layout
        // flag. It will cause us to collide with the system UI.
        // This function will also be called for PiP so we can cover
        // that case here too.
        if (isInMultiWindowMode) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            decoderRenderer.notifyVideoBackground();
        }
        else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            decoderRenderer.notifyVideoForeground();
        }

        // Correct the system UI visibility flags
        hideSystemUi(50);
    }

    @Override
    protected void onDestroy() {
        if (conn != null) conn.setMouseMotionListener(null);
        super.onDestroy();
        bitrateHandler.removeCallbacks(bitrateUpdater);

        if (simHubDsxReceiver != null) {
            simHubDsxReceiver.close();
            simHubDsxReceiver = null;
        }
        if (dualSenseOutput != null) {
            dualSenseOutput.shutdown();
            dualSenseOutput = null;
        }

        if (controllerHandler != null) {
            controllerHandler.destroy();
        }
        if (keyboardTranslator != null) {
            InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
            inputManager.unregisterInputDeviceListener(keyboardTranslator);
        }

        if (lowLatencyWifiLock != null) {
            lowLatencyWifiLock.release();
        }
        if (highPerfWifiLock != null) {
            highPerfWifiLock.release();
        }

        if (connectedToUsbDriverService) {
            // Unbind from the discovery service
            unbindService(usbDriverServiceConnection);
        }

        // Destroy the capture provider
        inputCaptureProvider.destroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_RESUME_ONLY, reconnectRequested || resumeOnly);
    }

    private void reconnectToCurrentSession() {
        if (!connected || reconnectRequested || isFinishing() || isDestroyed()) return;

        reconnectRequested = true;
        setInputGrabState(false);
        stopConnection();
        // Recreate the decoder, audio renderer and input using the saved preferences.
        // NvConnection serializes the new connection with the old one's teardown.
        recreate();
    }

    @Override
    protected void onPause() {
        if (isFinishing()) {
            // Stop any further input device notifications before we lose focus (and pointer capture)
            if (controllerHandler != null) {
                controllerHandler.stop();
            }

            // Ungrab input to prevent further input device notifications
            setInputGrabState(false);
        }

        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        bitrateHandler.removeCallbacks(bitrateUpdater);

        SpinnerDialog.closeDialogs(this);
        Dialog.closeDialogs();

        if (virtualController != null) {
            virtualController.hide();
        }

        if (conn != null) {
            int videoFormat = decoderRenderer.getActiveVideoFormat();

            displayedFailureDialog = true;
            stopConnection();

            if (prefConfig.enableLatencyToast) {
                int averageEndToEndLat = decoderRenderer.getAverageEndToEndLatency();
                int averageDecoderLat = decoderRenderer.getAverageDecoderLatency();
                String message = null;
                if (averageEndToEndLat > 0) {
                    message = getResources().getString(R.string.conn_client_latency)+" "+averageEndToEndLat+" ms";
                    if (averageDecoderLat > 0) {
                        message += " ("+getResources().getString(R.string.conn_client_latency_hw)+" "+averageDecoderLat+" ms)";
                    }
                }
                else if (averageDecoderLat > 0) {
                    message = getResources().getString(R.string.conn_hardware_latency)+" "+averageDecoderLat+" ms";
                }

                // Add the video codec to the post-stream toast
                if (message != null) {
                    message += " [";

                    if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H264) != 0) {
                        message += "H.264";
                    }
                    else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H265) != 0) {
                        message += "HEVC";
                    }
                    else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_AV1) != 0) {
                        message += "AV1";
                    }
                    else {
                        message += "UNKNOWN";
                    }

                    if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_10BIT) != 0) {
                        message += " HDR";
                    }

                    message += "]";
                }

                if (message != null) {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                }
            }

            // Clear the tombstone count if we terminated normally
            if (!reportedCrash && tombstonePrefs.getInt("CrashCount", 0) != 0) {
                tombstonePrefs.edit()
                        .putInt("CrashCount", 0)
                        .putInt("LastNotifiedCrashCount", 0)
                        .apply();
            }
        }

        if (!reconnectRequested) {
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        if (blackScreenActive) {
            restoreFromBlackScreen();
            return;
        }
        super.onBackPressed();
    }

    private void showQuickMenu() {
        if (isFinishing() || isDestroyed() || (quickMenuDialog != null && quickMenuDialog.isShowing())) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPaddingRelative(quickMenuDp(16), quickMenuDp(4), quickMenuDp(16), quickMenuDp(8));
        ScrollView scroll = new ScrollView(this);
        scroll.setScrollbarFadingEnabled(!isTelevisionMode());
        scroll.addView(content);

        if (isTelevisionMode()) {
            CheckBox touchpadMouse = quickMenuCheckBox(R.string.quick_menu_dualsense_touchpad_mouse);
            touchpadMouse.setChecked(prefConfig.gamepadTouchpadAsMouse);
            touchpadMouse.setOnCheckedChangeListener((button, checked) -> setDualSenseTouchpadMouseEnabled(checked));
            content.addView(touchpadMouse);
        }

        Set<String> visible = getVisibleQuickMenuItems(prefs);
        List<String> order = getQuickMenuOrder(prefs);
        List<String> previousOrder = Arrays.asList(
                prefs.getString(QUICK_MENU_ORDER_PREF, "").split(","));
        if (prefs.contains(QUICK_MENU_VISIBLE_PREF) &&
                (!previousOrder.contains("stream_settings") || !previousOrder.contains(QuickMenuLayout.MONITOR))) {
            if (!previousOrder.contains("stream_settings")) visible.add("stream_settings");
            if (!previousOrder.contains(QuickMenuLayout.MONITOR)) visible.add(QuickMenuLayout.MONITOR);
            prefs.edit()
                    .putString(QUICK_MENU_VISIBLE_PREF, android.text.TextUtils.join(",", visible))
                    .putString(QUICK_MENU_ORDER_PREF, android.text.TextUtils.join(",", order))
                    .apply();
        }
        for (Map.Entry<String, List<String>> section : QuickMenuLayout.sections(order, visible).entrySet()) {
            String key = section.getKey();
            switch (key) {
                case QuickMenuLayout.ZOOM:
                    addQuickZoomOptions(addQuickMenuSection(content, key), section.getValue(), prefs);
                    break;
                case QuickMenuLayout.TRIGGER:
                    LinearLayout triggerControls = addQuickMenuSection(content, key).getControls();
                    for (String item : section.getValue()) addQuickMenuItem(triggerControls, item, prefs);
                    break;
                case "haptic_quality":
                    addHapticBufferModes(addQuickMenuSection(content, key), prefs);
                    break;
                case "touch_sensitivity":
                    addTouchpadSpeed(addQuickMenuSection(content, key), prefs);
                    break;
                default:
                    addQuickMenuItem(content, key, prefs);
                    break;
            }
        }

        TextView battery = new TextView(this);
        AlertDialog menu = new AlertDialog.Builder(this).setCustomTitle(createQuickMenuHeader(battery, visible))
                .setView(scroll).setNegativeButton(R.string.quick_menu_close, null).create();
        quickMenuDialog = menu;
        menu.setOnKeyListener((dialog, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BUTTON_B) {
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) dialog.dismiss();
                return true;
            }
            View focused = menu.getCurrentFocus();
            if (keyCode == KeyEvent.KEYCODE_BUTTON_A && focused != null && focused.isEnabled() && focused.isClickable()) {
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                    boolean held = event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout();
                    if (!held || !focused.isLongClickable() || !focused.performLongClick()) focused.performClick();
                }
                return true;
            }
            return false;
        });
        menu.show();
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            Window window = menu.getWindow();
            if (window != null) {
                int width = Math.min(quickMenuDp(400),
                        getWindow().getDecorView().getWidth() * 2 / 3);
                if (width > 0) window.setLayout(width, WindowManager.LayoutParams.MATCH_PARENT);
                window.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
                window.setDimAmount(0.25f);
            }
        }
        if (isTelevisionMode() && content.getChildCount() != 0) content.requestFocus(View.FOCUS_DOWN);
        refreshQuickMenuBattery(menu, battery);
    }

    private void refreshQuickMenuBattery(AlertDialog menu, TextView battery) {
        if (controllerHandler == null || quickMenuDialog != menu || !menu.isShowing()) return;
        controllerHandler.readDualSenseBatteryLevels(levels -> {
            if (quickMenuDialog != menu || !menu.isShowing()) return;
            java.util.List<String> values = new java.util.ArrayList<>();
            java.util.List<String> labels = new java.util.ArrayList<>();
            for (DualSenseBattery.Level level : levels) {
                values.add(getString(R.string.quick_menu_percent, level.percent));
                labels.add(getString(R.string.dualsense_test_battery_level, level.controllerNumber, level.percent));
            }
            battery.setText(android.text.TextUtils.join(" · ", values));
            battery.setContentDescription(android.text.TextUtils.join(", ", labels));
            battery.setVisibility(levels.isEmpty() ? View.GONE : View.VISIBLE);
            // Schedule on the dialog decor because the battery view can be hidden.
            battery.getRootView().postDelayed(() -> refreshQuickMenuBattery(menu, battery), 10000);
        });
    }

    private View createQuickMenuHeader(TextView battery, Set<String> visible) {
        int pad = quickMenuDp(16);
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPaddingRelative(pad, quickMenuDp(4), pad, quickMenuDp(6));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(titleRow);

        TextView title = new TextView(this);
        title.setText(R.string.quick_menu_title);
        title.setTextAppearance(this, android.R.style.TextAppearance_Material_Title);
        titleRow.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        battery.setTextAppearance(this, android.R.style.TextAppearance_Material_Body2);
        battery.setMaxWidth(quickMenuDp(100));
        battery.setSingleLine(true);
        battery.setEllipsize(android.text.TextUtils.TruncateAt.END);
        battery.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_controller_battery, 0, 0, 0);
        battery.setCompoundDrawablePadding(pad / 4);
        battery.setVisibility(View.GONE);
        titleRow.addView(battery, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        ImageButton keyboard = addQuickMenuHeaderIcon(titleRow, R.drawable.ic_keyboard_white_24,
                R.string.quick_menu_open_keyboard);
        keyboard.setOnClickListener(v -> {
            keyboardAfterDialog = true;
            quickMenuDialog.dismiss();
            streamView.post(this::openKeyboardAfterDialog);
        });
        ImageButton options = addQuickMenuHeaderIcon(titleRow, R.drawable.ic_quick_menu_more, R.string.quick_menu_options);
        options.setOnClickListener(this::showQuickMenuOptions);

        LinearLayout actions = new LinearLayout(this);
        if (visible.contains(QuickMenuLayout.BLACKOUT)) {
            addQuickMenuShortcut(actions, R.string.quick_menu_blackout, R.string.quick_menu_blackout_help,
                    R.drawable.ic_screen_dim, () -> {
                        quickMenuDialog.dismiss();
                        activateBlackScreen();
                    });
        }
        if (visible.contains(QuickMenuLayout.MONITOR)) {
            addQuickMenuShortcut(actions, R.string.quick_menu_monitor, R.string.quick_menu_monitor_help,
                    R.drawable.ic_quick_menu_monitor, () -> {
                        quickMenuDialog.dismiss();
                        showMonitorPicker();
                    });
        }
        if (actions.getChildCount() > 0) {
            LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            actionParams.topMargin = quickMenuDp(4);
            header.addView(actions, actionParams);
        }
        return header;
    }

    private ImageButton addQuickMenuHeaderIcon(LinearLayout row, int icon, int label) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(icon);
        button.setScaleType(ImageButton.ScaleType.CENTER);
        android.util.TypedValue background = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, background, true);
        button.setBackgroundResource(background.resourceId);
        button.setContentDescription(getString(label));
        button.setOnLongClickListener(v -> showQuickMenuHelp(label));
        row.addView(button, new LinearLayout.LayoutParams(quickMenuDp(48), quickMenuDp(48)));
        return button;
    }

    private void addQuickMenuShortcut(LinearLayout row, int label, int help, int icon, Runnable action) {
        Button button = quickMenuButton(label);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        button.setCompoundDrawablePadding(quickMenuDp(8));
        button.setOnClickListener(v -> action.run());
        button.setOnLongClickListener(v -> showQuickMenuHelp(help));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        if (row.getChildCount() > 0) params.setMarginStart(quickMenuDp(8));
        row.addView(button, params);
    }

    private boolean showQuickMenuHelp(int text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
        return true;
    }

    private void showQuickMenuOptions(View anchor) {
        PopupMenu options = new PopupMenu(this, anchor, Gravity.END);
        options.getMenu().add(0, R.string.quick_menu_customize, 0, R.string.quick_menu_customize);
        options.getMenu().add(0, R.string.quick_menu_reorder, 1, R.string.quick_menu_reorder);
        options.setOnMenuItemClickListener(item -> {
            quickMenuDialog.dismiss();
            if (item.getItemId() == R.string.quick_menu_customize) showQuickMenuCustomize();
            else showQuickMenuOrderEditor();
            return true;
        });
        options.show();
    }

    private void openKeyboardAfterDialog() {
        if (keyboardAfterDialog && hasWindowFocus() && !isFinishing()) {
            keyboardAfterDialog = false;
            streamView.requestFocus();
            toggleKeyboard();
        }
    }

    private List<String> getQuickMenuOrder(SharedPreferences prefs) {
        String defaults = android.text.TextUtils.join(",", QUICK_MENU_ITEMS);
        List<String> order = new ArrayList<>(Arrays.asList(
                prefs.getString(QUICK_MENU_ORDER_PREF, defaults).split(",")));
        // Older versions saved explicit lists before the stream settings item existed.
        if (!order.contains("stream_settings")) {
            order.add(Math.min(1, order.size()), "stream_settings");
        }
        if (!order.contains(QuickMenuLayout.MONITOR)) {
            order.add(order.indexOf("stream_settings") + 1, QuickMenuLayout.MONITOR);
        }
        for (String item : QUICK_MENU_ITEMS) {
            if (!order.contains(item)) order.add(item);
        }
        return order;
    }

    private Set<String> getVisibleQuickMenuItems(SharedPreferences prefs) {
        String defaults = android.text.TextUtils.join(",", QUICK_MENU_ITEMS);
        return new HashSet<>(Arrays.asList(
                prefs.getString(QUICK_MENU_VISIBLE_PREF, defaults).split(",")));
    }

    private void showMonitorPicker() {
        String[] monitors = new String[SUNSHINE_MONITOR_COUNT];
        for (int i = 0; i < monitors.length; i++) {
            monitors[i] = getString(R.string.quick_menu_monitor_number, i + 1);
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.quick_menu_monitor_switch)
                .setItems(monitors, (dialog, index) -> requestMonitorSwitch(index))
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> showQuickMenu())
                .setOnCancelListener(dialog -> showQuickMenu())
                .show();
    }

    private void requestMonitorSwitch(int index) {
        if (!connected || conn.isStopRequested()) return;

        int[] keys = {KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_ALT_LEFT,
                KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_F1 + index};
        byte[] modifiers = {KeyboardPacket.MODIFIER_CTRL, KeyboardPacket.MODIFIER_ALT,
                KeyboardPacket.MODIFIER_SHIFT, 0};

        // Send explicit down and up events in order. Sunshine recognizes the
        // monitor shortcut using its own tracked modifier state.
        short[] translated = new short[keys.length];
        for (int i = 0; i < keys.length; i++) {
            translated[i] = keyboardTranslator.translate(keys[i], -1);
            if (translated[i] == 0) return;
        }
        byte held = 0;
        for (int i = 0; i < translated.length; i++) {
            conn.sendKeyboardInput(translated[i], KeyboardPacket.KEY_DOWN, held, (byte) 0);
            held |= modifiers[i];
        }
        for (int i = translated.length - 1; i >= 0; i--) {
            held &= ~modifiers[i];
            conn.sendKeyboardInput(translated[i], KeyboardPacket.KEY_UP, held, (byte) 0);
        }
    }

    private int quickMenuSectionLabel(String key) {
        return switch (key) {
            case QuickMenuLayout.ZOOM -> R.string.quick_menu_zoom_section;
            case QuickMenuLayout.TRIGGER -> R.string.quick_menu_trigger_section;
            case "haptic_quality" -> R.string.quick_menu_buffer_section;
            case "touch_sensitivity" -> R.string.quick_menu_touchpad_section;
            default -> QUICK_MENU_LABELS[Arrays.asList(QUICK_MENU_ITEMS).indexOf(key)];
        };
    }

    private QuickMenuSection addQuickMenuSection(LinearLayout parent, String key) {
        QuickMenuSection section = new QuickMenuSection(this, quickMenuSectionLabel(key),
                expandedQuickMenuSections.contains(key), () -> {
                    if (!expandedQuickMenuSections.add(key)) expandedQuickMenuSections.remove(key);
                });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = quickMenuDp(4);
        params.bottomMargin = quickMenuDp(4);
        parent.addView(section, params);
        return section;
    }

    private int quickMenuDp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private Button quickMenuButton(int label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setBackgroundResource(R.drawable.quick_menu_control_background);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(quickMenuDp(48));
        button.setMinimumHeight(quickMenuDp(48));
        button.setPaddingRelative(quickMenuDp(12), quickMenuDp(6), quickMenuDp(12), quickMenuDp(6));
        return button;
    }

    private CheckBox quickMenuCheckBox(int label) {
        CheckBox check = new CheckBox(this);
        check.setText(label);
        check.setMinimumHeight(quickMenuDp(42));
        return check;
    }

    private void addQuickZoomOptions(QuickMenuSection section, List<String> items, SharedPreferences prefs) {
        CheckBox magnifier = quickMenuCheckBox(R.string.quick_menu_magnifier);
        CheckBox pinch = quickMenuCheckBox(R.string.quick_menu_pinch_zoom);
        CheckBox mouse = quickMenuCheckBox(R.string.quick_menu_zoom_mouse);
        TextView level = new TextView(this);
        level.setGravity(Gravity.CENTER);
        level.setMinWidth(quickMenuDp(56));

        Runnable refresh = () -> {
            String value = getString(R.string.quick_menu_zoom_value, magnifierEnabled ? zoomLevel : 1f);
            level.setText(value);
            section.setSummary(value);
            magnifier.setChecked(magnifierEnabled);
        };
        refresh.run();
        magnifier.setOnClickListener(v -> {
            magnifierEnabled = magnifier.isChecked();
            zoomLevel = magnifierEnabled ? Math.max(1.1f, zoomLevel) : 1.0f;
            zoomTranslateX = 0;
            zoomTranslateY = 0;
            applyZoomTransform();
            prefs.edit().putFloat(zoomLevelPreference(), zoomLevel)
                    .putBoolean("quick_menu_magnifier_enabled", magnifierEnabled).apply();
            refresh.run();
        });
        pinch.setChecked(pinchZoomEnabled);
        pinch.setOnCheckedChangeListener((button, checked) -> {
            pinchZoomEnabled = checked;
            prefs.edit().putBoolean("quick_menu_pinch_zoom", checked).apply();
        });
        mouse.setChecked(zoomFollowsMouse);
        mouse.setOnCheckedChangeListener((button, checked) -> {
            zoomFollowsMouse = checked;
            if (checked) {
                if (zoomLevel <= 1.0f) zoomLevel = 1.5f;
                magnifierEnabled = true;
                centerZoomOnMouse();
            }
            prefs.edit().putBoolean("quick_menu_zoom_follows_mouse", checked)
                    .putBoolean("quick_menu_magnifier_enabled", magnifierEnabled)
                    .putFloat(zoomLevelPreference(), zoomLevel).apply();
            refresh.run();
        });

        LinearLayout stepper = new LinearLayout(this);
        stepper.setGravity(Gravity.CENTER_VERTICAL);
        Button minus = quickMenuButton(R.string.quick_menu_zoom_minus);
        Button plus = quickMenuButton(R.string.quick_menu_zoom_plus);
        minus.setContentDescription(getString(R.string.quick_menu_zoom_out));
        plus.setContentDescription(getString(R.string.quick_menu_zoom_in));
        minus.setOnClickListener(v -> { changeZoomLevel(-0.1f, prefs); refresh.run(); });
        plus.setOnClickListener(v -> { changeZoomLevel(0.1f, prefs); refresh.run(); });
        stepper.addView(minus, new LinearLayout.LayoutParams(quickMenuDp(48), quickMenuDp(48)));
        stepper.addView(level);
        stepper.addView(plus, new LinearLayout.LayoutParams(quickMenuDp(48), quickMenuDp(48)));

        for (String item : items) {
            View control = switch (item) {
                case "magnifier" -> magnifier;
                case "zoom_controls" -> stepper;
                case "pinch_zoom" -> pinch;
                case "zoom_mouse" -> mouse;
                default -> throw new IllegalArgumentException(item);
            };
            section.getControls().addView(control);
        }
    }

    private void addHapticBufferModes(QuickMenuSection section, SharedPreferences prefs) {
        int[] labels = {R.string.quick_menu_haptic_auto, R.string.quick_menu_haptic_smooth,
                R.string.quick_menu_haptic_balanced, R.string.quick_menu_haptic_low_latency};
        int[] summaries = {R.string.quick_menu_haptic_auto, R.string.quick_menu_buffer_smooth,
                R.string.quick_menu_haptic_balanced, R.string.quick_menu_buffer_low_latency};
        int selected = Math.max(0, Math.min(labels.length - 1, prefs.getInt(HAPTIC_BUFFERING_MODE_PREF, 0)));
        section.setSummary(getText(summaries[selected]));
        RadioGroup modes = new RadioGroup(this);
        modes.setOrientation(RadioGroup.VERTICAL);
        int[] ids = new int[labels.length];
        for (int i = 0; i < labels.length; i++) {
            RadioButton button = new RadioButton(this);
            button.setText(labels[i]);
            button.setMinimumHeight(quickMenuDp(42));
            ids[i] = View.generateViewId();
            button.setId(ids[i]);
            modes.addView(button);
        }
        modes.check(ids[selected]);
        modes.setOnCheckedChangeListener((group, checkedId) -> {
            for (int mode = 0; mode < ids.length; mode++) {
                if (ids[mode] != checkedId) continue;
                prefs.edit().putInt(HAPTIC_BUFFERING_MODE_PREF, mode).apply();
                if (dualSenseOutput != null) dualSenseOutput.setHapticBufferingMode(mode);
                if (audioRenderer != null) audioRenderer.setHapticBufferingMode(mode);
                section.setSummary(getText(summaries[mode]));
                break;
            }
        });
        section.getControls().addView(modes);
        TextView hint = new TextView(this);
        hint.setText(R.string.quick_menu_haptic_buffer_description);
        section.getControls().addView(hint);
    }

    private void addTouchpadSpeed(QuickMenuSection section, SharedPreferences prefs) {
        int initial = Math.round(touchpadMouseSensitivity * 100);
        section.setSummary(getString(R.string.quick_menu_percent, initial));
        addQuickSeekBar(section.getControls(), getString(R.string.quick_menu_touch_sensitivity), 25, 200,
                initial, value -> {
                    touchpadMouseSensitivity = value / 100.0f;
                    prefs.edit().putInt("quick_menu_touch_sensitivity", value).apply();
                    section.setSummary(getString(R.string.quick_menu_percent, value));
                });
        TextView hint = new TextView(this);
        hint.setText(R.string.quick_menu_touch_sensitivity_hint);
        section.getControls().addView(hint);
    }

    private void addQuickMenuItem(LinearLayout content, String item, SharedPreferences prefs) {
        switch (item) {
            case "stream_settings": {
                Button button = quickMenuButton(R.string.quick_stream_settings_title);
                button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                button.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_quick_menu_next, 0);
                button.setOnClickListener(v -> {
                    quickMenuDialog.dismiss();
                    new QuickStreamSettings(this, prefs).show(this::showQuickMenu, this::reconnectToCurrentSession);
                });
                content.addView(button);
                break;
            }
            case "triggers": {
                CheckBox check = quickMenuCheckBox(R.string.quick_menu_trigger_vibration);
                check.setChecked(prefs.getBoolean("checkbox_dualsense_trigger_rumble_assist", true));
                check.setOnCheckedChangeListener((b, checked) -> {
                    prefs.edit().putBoolean("checkbox_dualsense_trigger_rumble_assist", checked).apply();
                    updateTriggerRumbleSettings(prefs);
                });
                content.addView(check);
                break;
            }
            case "trigger_threshold":
                addQuickSeekBar(content, getString(R.string.quick_menu_trigger_threshold), 0, 255,
                        prefs.getInt(PreferenceConfiguration.TRIGGER_RUMBLE_THRESHOLD_PREF_STRING, 48),
                        value -> { prefs.edit().putInt(PreferenceConfiguration.TRIGGER_RUMBLE_THRESHOLD_PREF_STRING, value).apply(); updateTriggerRumbleSettings(prefs); });
                break;
            case "trigger_strength":
                addQuickSeekBar(content, getString(R.string.quick_menu_trigger_strength), 1, 100,
                        prefs.getInt(PreferenceConfiguration.TRIGGER_RUMBLE_STRENGTH_PREF_STRING, 75),
                        value -> { prefs.edit().putInt(PreferenceConfiguration.TRIGGER_RUMBLE_STRENGTH_PREF_STRING, value).apply(); updateTriggerRumbleSettings(prefs); });
                break;
            case "rumble_haptics": {
                CheckBox check = quickMenuCheckBox(R.string.quick_menu_rumble_haptics);
                check.setChecked(prefs.getBoolean("checkbox_dualsense_rumble_to_haptics", false));
                check.setOnCheckedChangeListener((b, checked) -> { prefs.edit().putBoolean("checkbox_dualsense_rumble_to_haptics", checked).apply(); updateAudioHapticSettings(prefs); });
                content.addView(check); break;
            }
            case "audio_haptics": {
                CheckBox check = quickMenuCheckBox(R.string.quick_menu_audio_haptics);
                check.setChecked(prefs.getBoolean("checkbox_dualsense_audio_haptics", true));
                check.setOnCheckedChangeListener((b, checked) -> { prefs.edit().putBoolean("checkbox_dualsense_audio_haptics", checked).apply(); updateAudioHapticSettings(prefs); });
                content.addView(check); break;
            }
            case "gamepad": {
                CheckBox check = quickMenuCheckBox(R.string.quick_menu_gamepad);
                check.setChecked(gamepadOverlayEnabled);
                check.setOnCheckedChangeListener((b, checked) -> {
                    gamepadOverlayEnabled = checked;
                    prefs.edit().putBoolean("quick_menu_gamepad_overlay", checked).apply();
                    if (checked) {
                        if (virtualController == null && controllerHandler != null) {
                            virtualController = new VirtualController(controllerHandler,
                                    (FrameLayout) streamView.getParent(), this);
                            virtualController.refreshLayout();
                        }
                        if (virtualController != null) virtualController.show();
                    }
                    else if (virtualController != null) virtualController.hide();
                });
                content.addView(check);
                break;
            }
            case "stats": {
                CheckBox check = quickMenuCheckBox(R.string.quick_menu_stats);
                check.setChecked(statsOverlayEnabled);
                check.setOnCheckedChangeListener((b, checked) -> {
                    statsOverlayEnabled = checked;
                    prefs.edit().putBoolean("quick_menu_stats_overlay", checked).apply();
                    performanceOverlayView.setVisibility(checked ? View.VISIBLE : View.GONE);
                    refreshPerformanceOverlayText();
                });
                content.addView(check);
                break;
            }
        }
    }

    private interface QuickMenuValueChanged { void changed(int value); }

    private void addQuickSeekBar(LinearLayout content, String title, int minimum, int maximum,
                                 int initial, QuickMenuValueChanged changed) {
        TextView label = new TextView(this);
        label.setText(getString(R.string.quick_menu_slider_value, title, initial));
        content.addView(label);
        SeekBar seek = new SeekBar(this);
        seek.setId(View.generateViewId());
        label.setLabelFor(seek.getId());
        seek.setMinimumHeight(quickMenuDp(40));
        seek.setMax(maximum - minimum);
        seek.setProgress(Math.max(0, Math.min(maximum - minimum, initial - minimum)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int value = minimum + progress;
                label.setText(getString(R.string.quick_menu_slider_value, title, value));
                if (fromUser) changed.changed(value);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        content.addView(seek);
    }

    private void updateTriggerRumbleSettings(SharedPreferences prefs) {
        if (dualSenseOutput != null) {
            dualSenseOutput.setTriggerRumbleSettings(
                    prefs.getBoolean("checkbox_dualsense_trigger_rumble_assist", true),
                    prefs.getInt(PreferenceConfiguration.TRIGGER_RUMBLE_THRESHOLD_PREF_STRING, 48),
                    prefs.getInt(PreferenceConfiguration.TRIGGER_RUMBLE_STRENGTH_PREF_STRING, 75));
        }
    }

    private void updateAudioHapticSettings(SharedPreferences prefs) {
        if (audioRenderer != null) {
            audioRenderer.setHapticModesEnabled(
                    prefs.getBoolean("checkbox_dualsense_audio_haptics", true),
                    prefs.getBoolean("checkbox_dualsense_rumble_to_haptics", false));
        }
    }

    private void showQuickMenuCustomize() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        Set<String> visible = getVisibleQuickMenuItems(prefs);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPaddingRelative(quickMenuDp(16), 0, quickMenuDp(16), quickMenuDp(8));
        ScrollView scroll = new ScrollView(this); scroll.addView(list);
        CheckBox floatingKeyboard = quickMenuCheckBox(R.string.quick_menu_floating_keyboard);
        floatingKeyboard.setChecked(prefs.getBoolean(FLOATING_KEYBOARD_PREF, false));
        list.addView(floatingKeyboard);
        for (int i = 0; i < QUICK_MENU_ITEMS.length; i++) {
            String key = QUICK_MENU_ITEMS[i];
            CheckBox check = quickMenuCheckBox(QUICK_MENU_LABELS[i]);
            check.setChecked(visible.contains(key));
            check.setOnCheckedChangeListener((button, checked) -> { if (checked) visible.add(key); else visible.remove(key); });
            list.addView(check);
        }
        new AlertDialog.Builder(this).setTitle(R.string.quick_menu_customize_title)
                .setView(scroll)
                .setPositiveButton(R.string.quick_stream_settings_save, (dialog, which) -> {
                    prefs.edit().putString(QUICK_MENU_VISIBLE_PREF, android.text.TextUtils.join(",", visible))
                            .putString(QUICK_MENU_ORDER_PREF, android.text.TextUtils.join(",", getQuickMenuOrder(prefs)))
                            .putBoolean(FLOATING_KEYBOARD_PREF, floatingKeyboard.isChecked()).apply();
                    updateFloatingKeyboardVisibility();
                    showQuickMenu();
                })
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> showQuickMenu())
                .setOnCancelListener(dialog -> showQuickMenu()).show();
    }

    private float maxZoomLevel() {
        return usePortraitStream() ? 6.0f : 3.0f;
    }

    private String zoomLevelPreference() {
        return usePortraitStream() ? "quick_menu_portrait_zoom_level" : "quick_menu_zoom_level";
    }

    private void changeZoomLevel(float delta, SharedPreferences prefs) {
        zoomLevel = Math.max(1.0f, Math.min(maxZoomLevel(), Math.round((zoomLevel + delta) * 10) / 10f));
        magnifierEnabled = zoomLevel > 1.0f;
        if (zoomFollowsMouse) centerZoomOnMouse();
        else applyZoomTransform();
        prefs.edit().putFloat(zoomLevelPreference(), zoomLevel)
                .putBoolean("quick_menu_magnifier_enabled", magnifierEnabled).apply();
    }

    private void applyZoomTransform() {
        if (streamView == null) return;
        float scale = magnifierEnabled ? zoomLevel : 1.0f;
        float maxX = streamView.getWidth() * (scale - 1.0f) * 0.5f;
        float maxY = streamView.getHeight() * (scale - 1.0f) * 0.5f;
        if (usePortraitStream() && streamView.getParent() instanceof View) {
            View viewport = (View) streamView.getParent();
            // A letterboxed axis only needs to pan once the video fills the viewport.
            // Until then, keep it centered so following the mouse cannot move it out of frame.
            maxX = Math.max(0, (streamView.getWidth() * scale - viewport.getWidth()) * 0.5f);
            maxY = Math.max(0, (streamView.getHeight() * scale - viewport.getHeight()) * 0.5f);
        }
        zoomTranslateX = Math.max(-maxX, Math.min(maxX, zoomTranslateX));
        zoomTranslateY = Math.max(-maxY, Math.min(maxY, zoomTranslateY));
        streamView.setScaleX(scale);
        streamView.setScaleY(scale);
        streamView.setTranslationX(zoomTranslateX);
        streamView.setTranslationY(zoomTranslateY);
    }

    private float streamLeftInParent() {
        return streamView.getX() + (1f - streamView.getScaleX()) * streamView.getPivotX();
    }

    private float streamTopInParent() {
        return streamView.getY() + (1f - streamView.getScaleY()) * streamView.getPivotY();
    }

    private boolean handleZoomTouch(View view, MotionEvent event) {
        if (!pinchZoomEnabled) return false;
        int action = event.getActionMasked();
        int pointerCount = event.getPointerCount();
        // Gestures must use the parent coordinates so zooming the SurfaceView
        // does not change the measured finger positions between events.
        float scale = view == streamView ? streamView.getScaleX() : 1f;
        float offsetX = view == streamView ? streamLeftInParent() : 0f;
        float offsetY = view == streamView ? streamTopInParent() : 0f;

        // While three-finger zoom is enabled, a four-finger tap opens the keyboard.
        if (action == MotionEvent.ACTION_POINTER_DOWN && pointerCount == 4) {
            fourFingerKeyboardCandidate = true;
            fourFingerDownTime = event.getEventTime();
            zoomGestureBlocked = true;
            zoomGestureActive = false;
            for (TouchContext touchContext : touchContextMap) {
                touchContext.cancelTouch();
                touchContext.setPointerCount(0);
            }
            return true;
        }

        if (zoomGestureBlocked) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                boolean showKeyboard = fourFingerKeyboardCandidate && action == MotionEvent.ACTION_UP &&
                        event.getEventTime() - fourFingerDownTime < THREE_FINGER_TAP_THRESHOLD;
                zoomGestureBlocked = false;
                fourFingerKeyboardCandidate = false;
                if (showKeyboard) toggleKeyboard();
            }
            return true;
        }

        // Zoom and pan are recognized only with exactly three fingers.
        if (action == MotionEvent.ACTION_POINTER_DOWN && pointerCount == 3 && !zoomGestureActive) {
            zoomGestureActive = true;
            magnifierEnabled = true;
            zoomLevel = Math.max(1.0f, zoomLevel);
            for (TouchContext touchContext : touchContextMap) {
                touchContext.cancelTouch();
                touchContext.setPointerCount(0);
            }
            lastZoomDistance = pointerSpread(event) * scale;
            lastZoomCenterX = pointerCenterX(event) * scale + offsetX;
            lastZoomCenterY = pointerCenterY(event) * scale + offsetY;
            return true;
        }

        if (zoomGestureActive && action == MotionEvent.ACTION_POINTER_DOWN && pointerCount > 3) {
            zoomGestureBlocked = true;
            zoomGestureActive = false;
            return true;
        }
        if (zoomGestureActive && action == MotionEvent.ACTION_MOVE && pointerCount == 3) {
            float distance = pointerSpread(event) * scale;
            if (lastZoomDistance > 0) zoomLevel = Math.max(1.0f, Math.min(maxZoomLevel(), zoomLevel * distance / lastZoomDistance));
            float centerX = pointerCenterX(event) * scale + offsetX;
            float centerY = pointerCenterY(event) * scale + offsetY;
            zoomTranslateX += centerX - lastZoomCenterX;
            zoomTranslateY += centerY - lastZoomCenterY;
            lastZoomDistance = distance;
            lastZoomCenterX = centerX;
            lastZoomCenterY = centerY;
            magnifierEnabled = zoomLevel > 1.0f;
            applyZoomTransform();
            return true;
        }
        if (zoomGestureActive && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ||
                (action == MotionEvent.ACTION_POINTER_UP && pointerCount == 3))) {
            zoomGestureActive = false;
            if (action == MotionEvent.ACTION_POINTER_UP) zoomGestureBlocked = true;
            PreferenceManager.getDefaultSharedPreferences(this).edit().putFloat(zoomLevelPreference(), zoomLevel).apply();
            return true;
        }
        if (zoomGestureActive && action == MotionEvent.ACTION_POINTER_UP) return true;
        return zoomGestureActive;
    }
    private static float pointerCenterX(MotionEvent event) {
        float center = 0;
        for (int i = 0; i < event.getPointerCount(); i++) center += event.getX(i);
        return center / event.getPointerCount();
    }

    private static float pointerCenterY(MotionEvent event) {
        float center = 0;
        for (int i = 0; i < event.getPointerCount(); i++) center += event.getY(i);
        return center / event.getPointerCount();
    }

    private static float pointerSpread(MotionEvent event) {
        float centerX = pointerCenterX(event);
        float centerY = pointerCenterY(event);
        float spread = 0;
        for (int i = 0; i < event.getPointerCount(); i++) {
            spread += (float) Math.hypot(event.getX(i) - centerX, event.getY(i) - centerY);
        }
        return spread / event.getPointerCount();
    }

    private void showQuickMenuOrderEditor() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        Map<String, List<String>> sections = QuickMenuLayout.sections(getQuickMenuOrder(prefs),
                new HashSet<>(Arrays.asList(QUICK_MENU_ITEMS)));
        List<String> order = new ArrayList<>(sections.keySet());
        ArrayAdapter<String> labels = new ArrayAdapter<>(this, android.R.layout.select_dialog_singlechoice);
        for (String section : order) labels.add(getString(quickMenuSectionLabel(section)));

        final int[] selected = {0};
        AlertDialog editor = new AlertDialog.Builder(this).setTitle(R.string.quick_menu_reorder_title)
                .setSingleChoiceItems(labels, 0, (dialog, which) -> selected[0] = which)
                .setPositiveButton(R.string.quick_menu_move_up, null)
                .setNeutralButton(R.string.quick_menu_move_down, null)
                .setNegativeButton(R.string.quick_menu_done, (dialog, which) -> showQuickMenu())
                .setOnCancelListener(dialog -> showQuickMenu()).show();

        QuickMenuValueChanged move = direction -> {
            int target = selected[0] + direction;
            if (target < 0 || target >= order.size()) return;
            Collections.swap(order, selected[0], target);
            selected[0] = target;
            labels.clear();
            List<String> itemOrder = new ArrayList<>();
            itemOrder.add(QuickMenuLayout.BLACKOUT);
            itemOrder.add(QuickMenuLayout.MONITOR);
            for (String section : order) {
                labels.add(getString(quickMenuSectionLabel(section)));
                itemOrder.addAll(sections.get(section));
            }
            editor.getListView().setItemChecked(target, true);
            editor.getListView().smoothScrollToPosition(target);
            prefs.edit().putString(QUICK_MENU_ORDER_PREF, android.text.TextUtils.join(",", itemOrder)).apply();
        };
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> move.changed(-1));
        editor.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> move.changed(1));
    }

    private void activateBlackScreen() {
        if (blackScreenOverlay == null || blackScreenActive) {
            return;
        }

        blackScreenOverlay.setVisibility(View.VISIBLE);
        blackScreenOverlay.bringToFront();
        keyboardButton.setVisibility(View.GONE);
        quickMenuButton.setVisibility(View.GONE);
        WindowManager.LayoutParams displayAttributes = getWindow().getAttributes();
        displayAttributes.screenBrightness = 0.0f;
        getWindow().setAttributes(displayAttributes);
        blackScreenActive = true;
    }

    private void restoreFromBlackScreen() {
        if (!blackScreenActive) {
            return;
        }

        blackScreenOverlay.setVisibility(View.GONE);
        blackScreenActive = false;
        updateFloatingKeyboardVisibility();
        quickMenuButton.setVisibility(View.VISIBLE);
        quickMenuButton.bringToFront();
        WindowManager.LayoutParams displayAttributes = getWindow().getAttributes();
        displayAttributes.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(displayAttributes);
    }

    private void updateFloatingKeyboardVisibility() {
        boolean enabled = PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean(FLOATING_KEYBOARD_PREF, false);
        keyboardButton.setVisibility(connected && !blackScreenActive && enabled
                ? View.VISIBLE : View.GONE);
        if (keyboardButton.getVisibility() == View.VISIBLE) keyboardButton.bringToFront();
    }

    private void setInputGrabState(boolean grab) {
        // Grab/ungrab the mouse cursor
        if (grab) {
            inputCaptureProvider.enableCapture();

            // Enabling capture may hide the cursor again, so
            // we will need to show it again.
            if (cursorVisible) {
                inputCaptureProvider.showCursor();
            }
        }
        else {
            inputCaptureProvider.disableCapture();
        }

        // Grab/ungrab system keyboard shortcuts
        setMetaKeyCaptureState(grab);

        grabbedInput = grab;
    }

    private final Runnable toggleGrab = new Runnable() {
        @Override
        public void run() {
            setInputGrabState(!grabbedInput);
        }
    };

    // Returns true if the key stroke was consumed
    private boolean handleSpecialKeys(int androidKeyCode, boolean down) {
        int modifierMask = 0;
        int nonModifierKeyCode = KeyEvent.KEYCODE_UNKNOWN;

        if (androidKeyCode == KeyEvent.KEYCODE_CTRL_LEFT ||
            androidKeyCode == KeyEvent.KEYCODE_CTRL_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_CTRL;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_SHIFT_LEFT ||
                 androidKeyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_SHIFT;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_ALT_LEFT ||
                 androidKeyCode == KeyEvent.KEYCODE_ALT_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_ALT;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_META_LEFT ||
                androidKeyCode == KeyEvent.KEYCODE_META_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_META;
        }
        else {
            nonModifierKeyCode = androidKeyCode;
        }

        if (down) {
            this.modifierFlags |= modifierMask;
        }
        else {
            this.modifierFlags &= ~modifierMask;
        }

        // Handle the special combos on the key up
        if (waitingForAllModifiersUp || specialKeyCode != KeyEvent.KEYCODE_UNKNOWN) {
            if (specialKeyCode == androidKeyCode) {
                // If this is a key up for the special key itself, eat that because the host never saw the original key down
                return true;
            }
            else if (modifierFlags != 0) {
                // While we're waiting for modifiers to come up, eat all key downs and allow all key ups to pass
                return down;
            }
            else {
                // When all modifiers are up, perform the special action
                switch (specialKeyCode) {
                    // Toggle input grab
                    case KeyEvent.KEYCODE_Z:
                        Handler h = getWindow().getDecorView().getHandler();
                        if (h != null) {
                            h.postDelayed(toggleGrab, 250);
                        }
                        break;

                    // Quit
                    case KeyEvent.KEYCODE_Q:
                        finish();
                        break;

                    // Toggle cursor visibility
                    case KeyEvent.KEYCODE_C:
                        if (!grabbedInput) {
                            inputCaptureProvider.enableCapture();
                            grabbedInput = true;
                        }
                        cursorVisible = !cursorVisible;
                        if (cursorVisible) {
                            inputCaptureProvider.showCursor();
                        } else {
                            inputCaptureProvider.hideCursor();
                        }
                        break;

                    default:
                        break;
                }

                // Reset special key state
                specialKeyCode = KeyEvent.KEYCODE_UNKNOWN;
                waitingForAllModifiersUp = false;
            }
        }
        // Check if Ctrl+Alt+Shift is down when a non-modifier key is pressed
        else if ((modifierFlags & (KeyboardPacket.MODIFIER_CTRL | KeyboardPacket.MODIFIER_ALT | KeyboardPacket.MODIFIER_SHIFT)) ==
                (KeyboardPacket.MODIFIER_CTRL | KeyboardPacket.MODIFIER_ALT | KeyboardPacket.MODIFIER_SHIFT) &&
                (down && nonModifierKeyCode != KeyEvent.KEYCODE_UNKNOWN)) {
            switch (androidKeyCode) {
                case KeyEvent.KEYCODE_Z:
                case KeyEvent.KEYCODE_Q:
                case KeyEvent.KEYCODE_C:
                    // Remember that a special key combo was activated, so we can consume all key
                    // events until the modifiers come up
                    specialKeyCode = androidKeyCode;
                    waitingForAllModifiersUp = true;
                    return true;

                default:
                    // This isn't a special combo that we consume on the client side
                    return false;
            }
        }

        // Not a special combo
        return false;
    }

    // We cannot simply use modifierFlags for all key event processing, because
    // some IMEs will not generate real key events for pressing Shift. Instead
    // they will simply send key events with isShiftPressed() returning true,
    // and we will need to send the modifier flag ourselves.
    private byte getModifierState(KeyEvent event) {
        // Start with the global modifier state to ensure we cover the case
        // detailed in https://github.com/moonlight-stream/moonlight-android/issues/840
        byte modifier = getModifierState();
        if (event.isShiftPressed()) {
            modifier |= KeyboardPacket.MODIFIER_SHIFT;
        }
        if (event.isCtrlPressed()) {
            modifier |= KeyboardPacket.MODIFIER_CTRL;
        }
        if (event.isAltPressed()) {
            modifier |= KeyboardPacket.MODIFIER_ALT;
        }
        if (event.isMetaPressed()) {
            modifier |= KeyboardPacket.MODIFIER_META;
        }
        return applyKeySpecificModifiers(event.getKeyCode(), modifier);
    }

    private byte getModifierState(int keyCode) {
        return applyKeySpecificModifiers(keyCode, getModifierState());
    }

    private byte applyKeySpecificModifiers(int keyCode, byte modifier) {
        if (keyCode == KeyEvent.KEYCODE_PLUS) {
            // The host protocol has a single US =/+ virtual key, so Android's semantic plus key needs Shift.
            modifier |= KeyboardPacket.MODIFIER_SHIFT;
        }
        return modifier;
    }

    private byte getModifierState() {
        return (byte) modifierFlags;
    }

    private boolean isTelevisionMode() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK) ==
                Configuration.UI_MODE_TYPE_TELEVISION ||
                getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
                getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEVISION);
    }

    @Override
    public boolean useOptionsForQuickMenu(InputDevice device) {
        return connected && isTelevisionMode() && DualSenseBluetoothOutput.isDualSenseInput(device);
    }

    @Override
    public void openQuickMenuFromController() {
        if (!connected || isFinishing() || isDestroyed()) return;
        if (blackScreenActive) restoreFromBlackScreen();
        if (quickMenuDialog == null || !quickMenuDialog.isShowing()) showQuickMenu();
    }

    private void setDualSenseTouchpadMouseEnabled(boolean enabled) {
        prefConfig.gamepadTouchpadAsMouse = enabled;
        dualSenseTouchpadMouseSuppressed = !enabled;
        if (!enabled && lastPointerWasDualSense) {
            if ((lastButtonState & MotionEvent.BUTTON_PRIMARY) != 0) {
                conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
            }
            if ((lastButtonState & MotionEvent.BUTTON_SECONDARY) != 0) {
                conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
            }
            if ((lastButtonState & MotionEvent.BUTTON_TERTIARY) != 0) {
                conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_MIDDLE);
            }
            if (prefConfig.mouseNavButtons && (lastButtonState & MotionEvent.BUTTON_BACK) != 0) {
                conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_X1);
            }
            if (prefConfig.mouseNavButtons && (lastButtonState & MotionEvent.BUTTON_FORWARD) != 0) {
                conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_X2);
            }
            lastButtonState = 0;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        boolean muteKey = key == KeyEvent.KEYCODE_MUTE || key == KeyEvent.KEYCODE_VOLUME_MUTE;
        boolean confirmKey = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER ||
                key == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (!connected || blackScreenActive || (!confirmKey && key != KeyEvent.KEYCODE_MENU &&
                key != KeyEvent.KEYCODE_INFO && key != KeyEvent.KEYCODE_BACK &&
                key != KeyEvent.KEYCODE_BUTTON_MODE && key != KeyEvent.KEYCODE_BUTTON_SELECT && !muteKey)) {
            return super.dispatchKeyEvent(event);
        }
        InputDevice device = event.getDevice();
        boolean dualSense = DualSenseBluetoothOutput.isDualSenseInput(device);
        boolean muteShortcut = muteKey && dualSense;
        boolean remote = !dualSense && !event.isFromSource(InputDevice.SOURCE_MOUSE) &&
                !event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE) && (device == null ||
                (!device.supportsSource(InputDevice.SOURCE_JOYSTICK) &&
                        device.getKeyboardType() != InputDevice.KEYBOARD_TYPE_ALPHABETIC));
        boolean remoteShortcut = remote && (key == KeyEvent.KEYCODE_MENU || key == KeyEvent.KEYCODE_INFO);
        boolean holdShortcut = (remote && (confirmKey || key == KeyEvent.KEYCODE_BACK)) ||
                (dualSense && (key == KeyEvent.KEYCODE_BUTTON_MODE || key == KeyEvent.KEYCODE_BUTTON_SELECT));
        if ((!remoteShortcut && !holdShortcut && !muteShortcut) || !isTelevisionMode()) {
            return super.dispatchKeyEvent(event);
        }

        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) quickMenuKeyDown = event;
            return true;
        }

        KeyEvent down = quickMenuKeyDown;
        if (event.getAction() != KeyEvent.ACTION_UP || down == null ||
                down.getKeyCode() != key || down.getDeviceId() != event.getDeviceId()) {
            return super.dispatchKeyEvent(event);
        }
        quickMenuKeyDown = null;
        if (event.isCanceled()) return true;
        if (remoteShortcut || event.getEventTime() - down.getEventTime() >= QUICK_MENU_HOLD_MS) {
            if (muteShortcut) {
                boolean enabled = !prefConfig.gamepadTouchpadAsMouse;
                setDualSenseTouchpadMouseEnabled(enabled);
                Toast.makeText(this, enabled ? R.string.dualsense_touchpad_mouse_on :
                        R.string.dualsense_touchpad_mouse_off, Toast.LENGTH_SHORT).show();
            } else {
                openQuickMenuFromController();
            }
            return true;
        }

        // The short press still belongs to the stream. Keep both events together so
        // a long press only performs the local shortcut.
        super.dispatchKeyEvent(down);
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        return handleKeyDown(event) || super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean handleKeyDown(KeyEvent event) {
        // Pass-through virtual navigation keys
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            return false;
        }

        // Handle a synthetic back button event that some Android OS versions
        // create as a result of a right-click. This event WILL repeat if
        // the right mouse button is held down, so we ignore those.
        int eventSource = event.getSource();
        if ((eventSource == InputDevice.SOURCE_MOUSE ||
                eventSource == InputDevice.SOURCE_MOUSE_RELATIVE) &&
                event.getKeyCode() == KeyEvent.KEYCODE_BACK) {

            // Send the right mouse button event if mouse back and forward
            // are disabled. If they are enabled, handleMotionEvent() will take
            // care of this.
            if (!prefConfig.mouseNavButtons) {
                conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
            }

            // Always return true, otherwise the back press will be propagated
            // up to the parent and finish the activity.
            return true;
        }

        boolean handled = false;

        if (ControllerHandler.isGameControllerDevice(event.getDevice())) {
            // Always try the controller handler first, unless it's an alphanumeric keyboard device.
            // Otherwise, controller handler will eat keyboard d-pad events.
            handled = controllerHandler.handleButtonDown(event);
        }

        // Try the keyboard handler if it wasn't handled as a game controller
        if (!handled) {
            // Let this method take duplicate key down events
            if (handleSpecialKeys(event.getKeyCode(), true)) {
                return true;
            }

            // Pass through keyboard input if we're not grabbing
            if (!grabbedInput) {
                return false;
            }

            // We'll send it as a raw key event if we have a key mapping, otherwise we'll send it
            // as UTF-8 text (if it's a printable character).
            short translated = keyboardTranslator.translate(event.getKeyCode(), event.getDeviceId());
            if (translated == 0) {
                // Make sure it has a valid Unicode representation and it's not a dead character
                // (which we don't support). If those are true, we can send it as UTF-8 text.
                //
                // NB: We need to be sure this happens before the getRepeatCount() check because
                // UTF-8 events don't auto-repeat on the host side.
                int unicodeChar = event.getUnicodeChar();
                if ((unicodeChar & KeyCharacterMap.COMBINING_ACCENT) == 0 && (unicodeChar & KeyCharacterMap.COMBINING_ACCENT_MASK) != 0) {
                    conn.sendUtf8Text(""+(char)unicodeChar);
                    return true;
                }

                return false;
            }

            // Eat repeat down events
            if (event.getRepeatCount() > 0) {
                return true;
            }

            conn.sendKeyboardInput(translated, KeyboardPacket.KEY_DOWN, getModifierState(event),
                    keyboardTranslator.hasNormalizedMapping(event.getKeyCode(), event.getDeviceId()) ? 0 : MoonBridge.SS_KBE_FLAG_NON_NORMALIZED);
        }

        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        return handleKeyUp(event) || super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean handleKeyUp(KeyEvent event) {
        // Pass-through virtual navigation keys
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            return false;
        }

        // Handle a synthetic back button event that some Android OS versions
        // create as a result of a right-click.
        int eventSource = event.getSource();
        if ((eventSource == InputDevice.SOURCE_MOUSE ||
                eventSource == InputDevice.SOURCE_MOUSE_RELATIVE) &&
                event.getKeyCode() == KeyEvent.KEYCODE_BACK) {

            // Send the right mouse button event if mouse back and forward
            // are disabled. If they are enabled, handleMotionEvent() will take
            // care of this.
            if (!prefConfig.mouseNavButtons) {
                conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
            }

            // Always return true, otherwise the back press will be propagated
            // up to the parent and finish the activity.
            return true;
        }

        boolean handled = false;
        if (ControllerHandler.isGameControllerDevice(event.getDevice())) {
            // Always try the controller handler first, unless it's an alphanumeric keyboard device.
            // Otherwise, controller handler will eat keyboard d-pad events.
            handled = controllerHandler.handleButtonUp(event);
        }

        // Try the keyboard handler if it wasn't handled as a game controller
        if (!handled) {
            if (handleSpecialKeys(event.getKeyCode(), false)) {
                return true;
            }

            // Pass through keyboard input if we're not grabbing
            if (!grabbedInput) {
                return false;
            }

            short translated = keyboardTranslator.translate(event.getKeyCode(), event.getDeviceId());
            if (translated == 0) {
                // If we sent this event as UTF-8 on key down, also report that it was handled
                // when we get the key up event for it.
                int unicodeChar = event.getUnicodeChar();
                return (unicodeChar & KeyCharacterMap.COMBINING_ACCENT) == 0 && (unicodeChar & KeyCharacterMap.COMBINING_ACCENT_MASK) != 0;
            }

            conn.sendKeyboardInput(translated, KeyboardPacket.KEY_UP, getModifierState(event),
                    keyboardTranslator.hasNormalizedMapping(event.getKeyCode(), event.getDeviceId()) ? 0 : MoonBridge.SS_KBE_FLAG_NON_NORMALIZED);
        }

        return true;
    }

    @Override
    public boolean onKeyMultiple(int keyCode, int repeatCount, KeyEvent event) {
        return handleKeyMultiple(event) || super.onKeyMultiple(keyCode, repeatCount, event);
    }

    private boolean handleKeyMultiple(KeyEvent event) {
        // We can receive keys from a software keyboard that don't correspond to any existing
        // KEYCODE value. Android will give those to us as an ACTION_MULTIPLE KeyEvent.
        //
        // Despite the fact that the Android docs say this is unused since API level 29, these
        // events are still sent as of Android 13 for the above case.
        //
        // For other cases of ACTION_MULTIPLE, we will not report those as handled so hopefully
        // they will be passed to us again as regular singular key events.
        if (event.getKeyCode() != KeyEvent.KEYCODE_UNKNOWN || event.getCharacters() == null) {
            return false;
        }

        conn.sendUtf8Text(event.getCharacters());
        return true;
    }

    private TouchContext getTouchContext(int actionIndex)
    {
        if (actionIndex < touchContextMap.length) {
            return touchContextMap[actionIndex];
        }
        else {
            return null;
        }
    }

    @Override
    public void toggleKeyboard() {
        LimeLog.info("Toggling keyboard overlay");
        InputMethodManager inputManager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        inputManager.toggleSoftInput(0, 0);
    }

    private byte getLiTouchTypeFromEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                return MoonBridge.LI_TOUCH_EVENT_DOWN;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if ((event.getFlags() & MotionEvent.FLAG_CANCELED) != 0) {
                    return MoonBridge.LI_TOUCH_EVENT_CANCEL;
                }
                else {
                    return MoonBridge.LI_TOUCH_EVENT_UP;
                }

            case MotionEvent.ACTION_MOVE:
                return MoonBridge.LI_TOUCH_EVENT_MOVE;

            case MotionEvent.ACTION_CANCEL:
                // ACTION_CANCEL applies to *all* pointers in the gesture, so it maps to CANCEL_ALL
                // rather than CANCEL. For a single pointer cancellation, that's indicated via
                // FLAG_CANCELED on a ACTION_POINTER_UP.
                // https://developer.android.com/develop/ui/views/touch-and-input/gestures/multi
                return MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL;

            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
                return MoonBridge.LI_TOUCH_EVENT_HOVER;

            case MotionEvent.ACTION_HOVER_EXIT:
                return MoonBridge.LI_TOUCH_EVENT_HOVER_LEAVE;

            case MotionEvent.ACTION_BUTTON_PRESS:
            case MotionEvent.ACTION_BUTTON_RELEASE:
                return MoonBridge.LI_TOUCH_EVENT_BUTTON_ONLY;

            default:
               return -1;
        }
    }

    private float[] getStreamViewRelativeNormalizedXY(View view, MotionEvent event, int pointerIndex) {
        float normalizedX = event.getX(pointerIndex);
        float normalizedY = event.getY(pointerIndex);

        // For the containing background view, we must subtract the origin
        // of the StreamView to get video-relative coordinates.
        if (view != streamView) {
            normalizedX -= streamView.getX();
            normalizedY -= streamView.getY();
        }

        normalizedX = Math.max(normalizedX, 0.0f);
        normalizedY = Math.max(normalizedY, 0.0f);

        normalizedX = Math.min(normalizedX, streamView.getWidth());
        normalizedY = Math.min(normalizedY, streamView.getHeight());

        normalizedX /= streamView.getWidth();
        normalizedY /= streamView.getHeight();

        return new float[] { normalizedX, normalizedY };
    }

    private static float normalizeValueInRange(float value, InputDevice.MotionRange range) {
        return (value - range.getMin()) / range.getRange();
    }

    private static float getPressureOrDistance(MotionEvent event, int pointerIndex) {
        InputDevice dev = event.getDevice();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_HOVER_EXIT:
                // Hover events report distance
                if (dev != null) {
                    InputDevice.MotionRange distanceRange = dev.getMotionRange(MotionEvent.AXIS_DISTANCE, event.getSource());
                    if (distanceRange != null) {
                        return normalizeValueInRange(event.getAxisValue(MotionEvent.AXIS_DISTANCE, pointerIndex), distanceRange);
                    }
                }
                return 0.0f;

            default:
                // Other events report pressure
                return event.getPressure(pointerIndex);
        }
    }

    private static short getRotationDegrees(MotionEvent event, int pointerIndex) {
        InputDevice dev = event.getDevice();
        if (dev != null) {
            if (dev.getMotionRange(MotionEvent.AXIS_ORIENTATION, event.getSource()) != null) {
                short rotationDegrees = (short) Math.toDegrees(event.getOrientation(pointerIndex));
                if (rotationDegrees < 0) {
                    rotationDegrees += 360;
                }
                return rotationDegrees;
            }
        }
        return MoonBridge.LI_ROT_UNKNOWN;
    }

    private static float[] polarToCartesian(float r, float theta) {
        return new float[] { (float)(r * Math.cos(theta)), (float)(r * Math.sin(theta)) };
    }

    private static float cartesianToR(float[] point) {
        return (float)Math.sqrt(Math.pow(point[0], 2) + Math.pow(point[1], 2));
    }

    private float[] getStreamViewNormalizedContactArea(MotionEvent event, int pointerIndex) {
        float orientation;

        // If the orientation is unknown, we'll just assume it's at a 45 degree angle and scale it by
        // X and Y scaling factors evenly.
        if (event.getDevice() == null || event.getDevice().getMotionRange(MotionEvent.AXIS_ORIENTATION, event.getSource()) == null) {
            orientation = (float)(Math.PI / 4);
        }
        else {
            orientation = event.getOrientation(pointerIndex);
        }

        float contactAreaMajor, contactAreaMinor;
        switch (event.getActionMasked()) {
            // Hover events report the tool size
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_HOVER_EXIT:
                contactAreaMajor = event.getToolMajor(pointerIndex);
                contactAreaMinor = event.getToolMinor(pointerIndex);
                break;

            // Other events report contact area
            default:
                contactAreaMajor = event.getTouchMajor(pointerIndex);
                contactAreaMinor = event.getTouchMinor(pointerIndex);
                break;
        }

        // The contact area major axis is parallel to the orientation, so we simply convert
        // polar to cartesian coordinates using the orientation as theta.
        float[] contactAreaMajorCartesian = polarToCartesian(contactAreaMajor, orientation);

        // The contact area minor axis is perpendicular to the contact area major axis (and thus
        // the orientation), so rotate the orientation angle by 90 degrees.
        float[] contactAreaMinorCartesian = polarToCartesian(contactAreaMinor, (float)(orientation + (Math.PI / 2)));

        // Normalize the contact area to the stream view size
        contactAreaMajorCartesian[0] = Math.min(Math.abs(contactAreaMajorCartesian[0]), streamView.getWidth()) / streamView.getWidth();
        contactAreaMinorCartesian[0] = Math.min(Math.abs(contactAreaMinorCartesian[0]), streamView.getWidth()) / streamView.getWidth();
        contactAreaMajorCartesian[1] = Math.min(Math.abs(contactAreaMajorCartesian[1]), streamView.getHeight()) / streamView.getHeight();
        contactAreaMinorCartesian[1] = Math.min(Math.abs(contactAreaMinorCartesian[1]), streamView.getHeight()) / streamView.getHeight();

        // Convert the normalized values back into polar coordinates
        return new float[] { cartesianToR(contactAreaMajorCartesian), cartesianToR(contactAreaMinorCartesian) };
    }

    private boolean sendPenEventForPointer(View view, MotionEvent event, byte eventType, byte toolType, int pointerIndex) {
        byte penButtons = 0;
        if ((event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0) {
            penButtons |= MoonBridge.LI_PEN_BUTTON_PRIMARY;
        }
        if ((event.getButtonState() & MotionEvent.BUTTON_STYLUS_SECONDARY) != 0) {
            penButtons |= MoonBridge.LI_PEN_BUTTON_SECONDARY;
        }

        byte tiltDegrees = MoonBridge.LI_TILT_UNKNOWN;
        InputDevice dev = event.getDevice();
        if (dev != null) {
            if (dev.getMotionRange(MotionEvent.AXIS_TILT, event.getSource()) != null) {
                tiltDegrees = (byte)Math.toDegrees(event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex));
            }
        }

        float[] normalizedCoords = getStreamViewRelativeNormalizedXY(view, event, pointerIndex);
        float[] normalizedContactArea = getStreamViewNormalizedContactArea(event, pointerIndex);
        return conn.sendPenEvent(eventType, toolType, penButtons,
                normalizedCoords[0], normalizedCoords[1],
                getPressureOrDistance(event, pointerIndex),
                normalizedContactArea[0], normalizedContactArea[1],
                getRotationDegrees(event, pointerIndex), tiltDegrees) != MoonBridge.LI_ERR_UNSUPPORTED;
    }

    private static byte convertToolTypeToStylusToolType(MotionEvent event, int pointerIndex) {
        switch (event.getToolType(pointerIndex)) {
            case MotionEvent.TOOL_TYPE_ERASER:
                return MoonBridge.LI_TOOL_TYPE_ERASER;
            case MotionEvent.TOOL_TYPE_STYLUS:
                return MoonBridge.LI_TOOL_TYPE_PEN;
            default:
                return MoonBridge.LI_TOOL_TYPE_UNKNOWN;
        }
    }

    private boolean trySendPenEvent(View view, MotionEvent event) {
        byte eventType = getLiTouchTypeFromEvent(event);
        if (eventType < 0) {
            return false;
        }

        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            // Move events may impact all active pointers
            boolean handledStylusEvent = false;
            for (int i = 0; i < event.getPointerCount(); i++) {
                byte toolType = convertToolTypeToStylusToolType(event, i);
                if (toolType == MoonBridge.LI_TOOL_TYPE_UNKNOWN) {
                    // Not a stylus pointer, so skip it
                    continue;
                }
                else {
                    // This pointer is a stylus, so we'll report that we handled this event
                    handledStylusEvent = true;
                }

                if (!sendPenEventForPointer(view, event, eventType, toolType, i)) {
                    // Pen events aren't supported by the host
                    return false;
                }
            }
            return handledStylusEvent;
        }
        else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            // Cancel impacts all active pointers
            return conn.sendPenEvent(MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL, MoonBridge.LI_TOOL_TYPE_UNKNOWN, (byte)0,
                    0, 0, 0, 0, 0,
                    MoonBridge.LI_ROT_UNKNOWN, MoonBridge.LI_TILT_UNKNOWN) != MoonBridge.LI_ERR_UNSUPPORTED;
        }
        else {
            // Up, Down, and Hover events are specific to the action index
            byte toolType = convertToolTypeToStylusToolType(event, event.getActionIndex());
            if (toolType == MoonBridge.LI_TOOL_TYPE_UNKNOWN) {
                // Not a stylus event
                return false;
            }
            return sendPenEventForPointer(view, event, eventType, toolType, event.getActionIndex());
        }
    }

    private boolean sendTouchEventForPointer(View view, MotionEvent event, byte eventType, int pointerIndex) {
        float[] normalizedCoords = getStreamViewRelativeNormalizedXY(view, event, pointerIndex);
        float[] normalizedContactArea = getStreamViewNormalizedContactArea(event, pointerIndex);
        return conn.sendTouchEvent(eventType, event.getPointerId(pointerIndex),
                normalizedCoords[0], normalizedCoords[1],
                getPressureOrDistance(event, pointerIndex),
                normalizedContactArea[0], normalizedContactArea[1],
                getRotationDegrees(event, pointerIndex)) != MoonBridge.LI_ERR_UNSUPPORTED;
    }

    private boolean trySendTouchEvent(View view, MotionEvent event) {
        byte eventType = getLiTouchTypeFromEvent(event);
        if (eventType < 0) {
            return false;
        }

        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            // Move events may impact all active pointers
            for (int i = 0; i < event.getPointerCount(); i++) {
                if (!sendTouchEventForPointer(view, event, eventType, i)) {
                    return false;
                }
            }
            return true;
        }
        else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            // Cancel impacts all active pointers
            return conn.sendTouchEvent(MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL, 0,
                    0, 0, 0, 0, 0,
                    MoonBridge.LI_ROT_UNKNOWN) != MoonBridge.LI_ERR_UNSUPPORTED;
        }
        else {
            // Up, Down, and Hover events are specific to the action index
            return sendTouchEventForPointer(view, event, eventType, event.getActionIndex());
        }
    }

    // Returns true if the event was consumed
    // NB: View is only present if called from a view callback
    private boolean handleMotionEvent(View view, MotionEvent event) {
        // Pass through mouse/touch/joystick input if we're not grabbing
        if (!grabbedInput) {
            return false;
        }

        int eventSource = event.getSource();
        int deviceSources = event.getDevice() != null ? event.getDevice().getSources() : 0;
        if ((eventSource & InputDevice.SOURCE_CLASS_JOYSTICK) != 0) {
            leftTriggerHeld = event.getAxisValue(MotionEvent.AXIS_LTRIGGER) > 0.2f ||
                    event.getAxisValue(MotionEvent.AXIS_BRAKE) > 0.2f;
            rightTriggerHeld = event.getAxisValue(MotionEvent.AXIS_RTRIGGER) > 0.2f ||
                    event.getAxisValue(MotionEvent.AXIS_GAS) > 0.2f;
            if (controllerHandler.handleMotionEvent(event)) {
                return true;
            }
        }
        else if ((deviceSources & InputDevice.SOURCE_CLASS_JOYSTICK) != 0 && controllerHandler.tryHandleTouchpadEvent(event)) {
            return true;
        }
        else if ((eventSource & InputDevice.SOURCE_CLASS_POINTER) != 0 ||
                 (eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0 ||
                 eventSource == InputDevice.SOURCE_MOUSE_RELATIVE)
        {
            // This case is for mice and non-finger touch devices
            if (eventSource == InputDevice.SOURCE_MOUSE ||
                    (eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0 || // SOURCE_TOUCHPAD
                    eventSource == InputDevice.SOURCE_MOUSE_RELATIVE ||
                    (event.getPointerCount() >= 1 &&
                            (event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE ||
                                    event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ||
                                    event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER)) ||
                    eventSource == 12290) // 12290 = Samsung DeX mode desktop mouse
            {
                InputDevice device = event.getDevice();
                boolean dualSensePointer = DualSenseBluetoothOutput.isDualSensePointer(device);
                if (dualSenseTouchpadMouseSuppressed && dualSensePointer) return true;

                int buttonState = event.getButtonState();
                int changedButtons = buttonState ^ lastButtonState;

                // The DeX touchpad on the Fold 4 sends proper right click events using BUTTON_SECONDARY,
                // but doesn't send BUTTON_PRIMARY for a regular click. Instead it sends ACTION_DOWN/UP,
                // so we need to fix that up to look like a sane input event to process it correctly.
                if (eventSource == 12290) {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        buttonState |= MotionEvent.BUTTON_PRIMARY;
                    }
                    else if (event.getAction() == MotionEvent.ACTION_UP) {
                        buttonState &= ~MotionEvent.BUTTON_PRIMARY;
                    }
                    else {
                        // We may be faking the primary button down from a previous event,
                        // so be sure to add that bit back into the button state.
                        buttonState |= (lastButtonState & MotionEvent.BUTTON_PRIMARY);
                    }

                    changedButtons = buttonState ^ lastButtonState;
                }

                // Ignore mouse input if we're not capturing from our input source
                if (!inputCaptureProvider.isCapturingActive()) {
                    // We return true here because otherwise the events may end up causing
                    // Android to synthesize d-pad events.
                    return true;
                }

                // Always update the position before sending any button events. If we're
                // dealing with a stylus without hover support, our position might be
                // significantly different than before.
                if (inputCaptureProvider.eventHasRelativeMouseAxes(event)) {
                    // Send the deltas straight from the motion event
                    float modifier = leftTriggerHeld ? 0.25f : (rightTriggerHeld ? 2.0f : 1.0f);
                    short deltaX = (short)(inputCaptureProvider.getRelativeAxisX(event) * touchpadMouseSensitivity * modifier);
                    short deltaY = (short)(inputCaptureProvider.getRelativeAxisY(event) * touchpadMouseSensitivity * modifier);

                    if (deltaX != 0 || deltaY != 0) {
                        if (prefConfig.absoluteMouseMode) {
                            // NB: view may be null, but we can unconditionally use streamView because we don't need to adjust
                            // relative axis deltas for the position of the streamView within the parent's coordinate system.
                            conn.sendMouseMoveAsMousePosition(deltaX, deltaY, (short)streamView.getWidth(), (short)streamView.getHeight());
                        }
                        else {
                            conn.sendMouseMove(deltaX, deltaY);
                        }
                    }
                }
                else if ((eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0) {
                    // If this input device is not associated with the view itself (like a trackpad),
                    // we'll convert the device-specific coordinates to use to send the cursor position.
                    // This really isn't ideal but it's probably better than nothing.
                    //
                    // Trackpad on newer versions of Android (Oreo and later) should be caught by the
                    // relative axes case above. If we get here, we're on an older version that doesn't
                    // support pointer capture.
                    if (device != null) {
                        InputDevice.MotionRange xRange = device.getMotionRange(MotionEvent.AXIS_X, eventSource);
                        InputDevice.MotionRange yRange = device.getMotionRange(MotionEvent.AXIS_Y, eventSource);

                        // All touchpads coordinate planes should start at (0, 0)
                        if (xRange != null && yRange != null && xRange.getMin() == 0 && yRange.getMin() == 0) {
                            int xMax = (int)xRange.getMax();
                            int yMax = (int)yRange.getMax();

                            // Touchpads must be smaller than (65535, 65535)
                            if (xMax <= Short.MAX_VALUE && yMax <= Short.MAX_VALUE) {
                                conn.sendMousePosition((short)event.getX(), (short)event.getY(),
                                                       (short)xMax, (short)yMax);
                            }
                        }
                    }
                }
                else if (view != null && trySendPenEvent(view, event)) {
                    // If our host supports pen events, send it directly
                    return true;
                }
                else if (event.getPointerCount() > 0) {
                    // Otherwise send absolute position based on the view for SOURCE_CLASS_POINTER
                    updateMousePosition(view, event);
                }

                if (event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
                    // Send the vertical scroll packet
                    conn.sendMouseHighResScroll((short)(event.getAxisValue(MotionEvent.AXIS_VSCROLL) * 120));
                    conn.sendMouseHighResHScroll((short)(event.getAxisValue(MotionEvent.AXIS_HSCROLL) * 120));
                }

                if ((changedButtons & MotionEvent.BUTTON_PRIMARY) != 0) {
                    if ((buttonState & MotionEvent.BUTTON_PRIMARY) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                    }
                }

                // Mouse secondary or stylus primary is right click (stylus down is left click)
                if ((changedButtons & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_STYLUS_PRIMARY)) != 0) {
                    if ((buttonState & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_STYLUS_PRIMARY)) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
                    }
                }

                // Mouse tertiary or stylus secondary is middle click
                if ((changedButtons & (MotionEvent.BUTTON_TERTIARY | MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0) {
                    if ((buttonState & (MotionEvent.BUTTON_TERTIARY | MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_MIDDLE);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_MIDDLE);
                    }
                }

                if (prefConfig.mouseNavButtons) {
                    if ((changedButtons & MotionEvent.BUTTON_BACK) != 0) {
                        if ((buttonState & MotionEvent.BUTTON_BACK) != 0) {
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_X1);
                        }
                        else {
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_X1);
                        }
                    }

                    if ((changedButtons & MotionEvent.BUTTON_FORWARD) != 0) {
                        if ((buttonState & MotionEvent.BUTTON_FORWARD) != 0) {
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_X2);
                        }
                        else {
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_X2);
                        }
                    }
                }

                // Handle stylus presses
                if (event.getPointerCount() == 1 && event.getActionIndex() == 0) {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                            lastAbsTouchDownTime = event.getEventTime();
                            lastAbsTouchDownX = event.getX(0);
                            lastAbsTouchDownY = event.getY(0);

                            // Stylus is left click
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                        } else if (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) {
                            lastAbsTouchDownTime = event.getEventTime();
                            lastAbsTouchDownX = event.getX(0);
                            lastAbsTouchDownY = event.getY(0);

                            // Eraser is right click
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                        }
                    }
                    else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                            lastAbsTouchUpTime = event.getEventTime();
                            lastAbsTouchUpX = event.getX(0);
                            lastAbsTouchUpY = event.getY(0);

                            // Stylus is left click
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                        } else if (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) {
                            lastAbsTouchUpTime = event.getEventTime();
                            lastAbsTouchUpX = event.getX(0);
                            lastAbsTouchUpY = event.getY(0);

                            // Eraser is right click
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
                        }
                    }
                }

                lastButtonState = buttonState;
                lastPointerWasDualSense = dualSensePointer;
            }
            // This case is for fingers
            else
            {
                if (virtualController != null &&
                        (virtualController.getControllerMode() == VirtualController.ControllerMode.MoveButtons ||
                         virtualController.getControllerMode() == VirtualController.ControllerMode.ResizeButtons)) {
                    // Ignore presses when the virtual controller is being configured
                    return true;
                }

                // If this is the parent view, we'll offset our coordinates to appear as if they
                // are relative to the StreamView like our StreamView touch events are.
                float xOffset = 0f, yOffset = 0f;
                float xScale = 1f, yScale = 1f;
                if (prefConfig.touchscreenTrackpad && view == streamView) {
                    // Relative touch positions must stay stable as zoom pans the view.
                    xScale = streamView.getScaleX();
                    yScale = streamView.getScaleY();
                    xOffset = streamLeftInParent();
                    yOffset = streamTopInParent();
                } else if (!prefConfig.touchscreenTrackpad && view != streamView) {
                    xScale = 1f / streamView.getScaleX();
                    yScale = 1f / streamView.getScaleY();
                    xOffset = -streamLeftInParent() * xScale;
                    yOffset = -streamTopInParent() * yScale;
                }

                int actionIndex = event.getActionIndex();

                int eventX = (int)(event.getX(actionIndex) * xScale + xOffset);
                int eventY = (int)(event.getY(actionIndex) * yScale + yOffset);

                // Special handling for 3 finger gesture
                if (event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN &&
                        event.getPointerCount() == 3) {
                    // Three fingers down
                    threeFingerDownTime = event.getEventTime();

                    // Cancel the first and second touches to avoid
                    // erroneous events
                    for (TouchContext aTouchContext : touchContextMap) {
                        aTouchContext.cancelTouch();
                    }

                    return true;
                }

                // TODO: Re-enable native touch when have a better solution for handling
                // cancelled touches from Android gestures and 3 finger taps to activate
                // the software keyboard.
                /*if (!prefConfig.touchscreenTrackpad && trySendTouchEvent(view, event)) {
                    // If this host supports touch events and absolute touch is enabled,
                    // send it directly as a touch event.
                    return true;
                }*/

                TouchContext context = getTouchContext(actionIndex);
                if (context == null) {
                    return false;
                }

                switch (event.getActionMasked())
                {
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_DOWN:
                    for (TouchContext touchContext : touchContextMap) {
                        touchContext.setPointerCount(event.getPointerCount());
                    }
                    context.touchDownEvent(eventX, eventY, event.getEventTime(), true);
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_UP:
                    if (event.getPointerCount() == 1 &&
                            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || (event.getFlags() & MotionEvent.FLAG_CANCELED) == 0)) {
                        // All fingers up
                        if (!pinchZoomEnabled && event.getEventTime() - threeFingerDownTime < THREE_FINGER_TAP_THRESHOLD) {
                            // This is a 3 finger tap to bring up the keyboard
                            toggleKeyboard();
                            return true;
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0) {
                        context.cancelTouch();
                    }
                    else {
                        context.touchUpEvent(eventX, eventY, event.getEventTime());
                    }

                    for (TouchContext touchContext : touchContextMap) {
                        touchContext.setPointerCount(event.getPointerCount() - 1);
                    }
                    if (actionIndex == 0 && event.getPointerCount() > 1 && !context.isCancelled()) {
                        // The original secondary touch now becomes primary
                        context.touchDownEvent(
                                (int)(event.getX(1) * xScale + xOffset),
                                (int)(event.getY(1) * yScale + yOffset),
                                event.getEventTime(), false);
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    // ACTION_MOVE is special because it always has actionIndex == 0
                    // We'll call the move handlers for all indexes manually

                    // First process the historical events
                    for (int i = 0; i < event.getHistorySize(); i++) {
                        for (TouchContext aTouchContextMap : touchContextMap) {
                            if (aTouchContextMap.getActionIndex() < event.getPointerCount())
                            {
                                aTouchContextMap.touchMoveEvent(
                                        (int)(event.getHistoricalX(aTouchContextMap.getActionIndex(), i) * xScale + xOffset),
                                        (int)(event.getHistoricalY(aTouchContextMap.getActionIndex(), i) * yScale + yOffset),
                                        event.getHistoricalEventTime(i));
                            }
                        }
                    }

                    // Now process the current values
                    for (TouchContext aTouchContextMap : touchContextMap) {
                        if (aTouchContextMap.getActionIndex() < event.getPointerCount())
                        {
                            aTouchContextMap.touchMoveEvent(
                                    (int)(event.getX(aTouchContextMap.getActionIndex()) * xScale + xOffset),
                                    (int)(event.getY(aTouchContextMap.getActionIndex()) * yScale + yOffset),
                                    event.getEventTime());
                        }
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    for (TouchContext aTouchContext : touchContextMap) {
                        aTouchContext.cancelTouch();
                        aTouchContext.setPointerCount(0);
                    }
                    break;
                default:
                    return false;
                }
            }

            // Handled a known source
            return true;
        }

        // Unknown class
        return false;
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        return handleMotionEvent(null, event) || super.onGenericMotionEvent(event);

    }

    private void updateMousePosition(View touchedView, MotionEvent event) {
        // X and Y are already relative to the provided view object
        float eventX, eventY;

        // For our StreamView itself, we can use the coordinates unmodified.
        if (touchedView == streamView) {
            eventX = event.getX(0);
            eventY = event.getY(0);
        }
        else if (touchedView != null) {
            // For the containing background view, we must subtract the origin
            // of the StreamView to get video-relative coordinates.
            eventX = (event.getX(0) - streamLeftInParent()) / streamView.getScaleX();
            eventY = (event.getY(0) - streamTopInParent()) / streamView.getScaleY();
        }
        else {
            // Activity-level pointer events are relative to the window, not the stream view.
            streamView.getLocationInWindow(streamWindowLocation);
            eventX = (event.getX(0) - streamWindowLocation[0]) / streamView.getScaleX();
            eventY = (event.getY(0) - streamWindowLocation[1]) / streamView.getScaleY();
        }

        if (event.getPointerCount() == 1 && event.getActionIndex() == 0 &&
                (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER ||
                event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS))
        {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_HOVER_ENTER:
                case MotionEvent.ACTION_HOVER_EXIT:
                case MotionEvent.ACTION_HOVER_MOVE:
                    if (event.getEventTime() - lastAbsTouchUpTime <= STYLUS_UP_DEAD_ZONE_DELAY &&
                            Math.sqrt(Math.pow(eventX - lastAbsTouchUpX, 2) + Math.pow(eventY - lastAbsTouchUpY, 2)) <= STYLUS_UP_DEAD_ZONE_RADIUS) {
                        // Enforce a small deadzone between touch up and hover or touch down to allow more precise double-clicking
                        return;
                    }
                    break;

                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    if (event.getEventTime() - lastAbsTouchDownTime <= STYLUS_DOWN_DEAD_ZONE_DELAY &&
                            Math.sqrt(Math.pow(eventX - lastAbsTouchDownX, 2) + Math.pow(eventY - lastAbsTouchDownY, 2)) <= STYLUS_DOWN_DEAD_ZONE_RADIUS) {
                        // Enforce a small deadzone between touch down and move or touch up to allow more precise double-clicking
                        return;
                    }
                    break;
            }
        }

        // We may get values slightly outside our view region on ACTION_HOVER_ENTER and ACTION_HOVER_EXIT.
        // Normalize these to the view size. We can't just drop them because we won't always get an event
        // right at the boundary of the view, so dropping them would result in our cursor never really
        // reaching the sides of the screen.
        eventX = Math.min(Math.max(eventX, 0), streamView.getWidth());
        eventY = Math.min(Math.max(eventY, 0), streamView.getHeight());

        conn.sendMousePosition((short)eventX, (short)eventY, (short)streamView.getWidth(), (short)streamView.getHeight());
    }

    private void trackMouseMotion(int x, int y, int width, int height, boolean absolute) {
        if (isFinishing() || isDestroyed()) return;

        int referenceWidth = width > 0 ? width : usePortraitStream() ? prefConfig.width : streamView.getWidth();
        int referenceHeight = height > 0 ? height : usePortraitStream() ? prefConfig.height : streamView.getHeight();
        if (referenceWidth <= 1 || referenceHeight <= 1) return;

        float normalizedX = x / (float) (referenceWidth - 1);
        float normalizedY = y / (float) (referenceHeight - 1);
        // Relative input estimates the host cursor from deltas. Absolute reports
        // reset the estimate and use the same reference dimensions sent to the host.
        mouseX = Math.max(0, Math.min(1, absolute ? normalizedX : mouseX + normalizedX));
        mouseY = Math.max(0, Math.min(1, absolute ? normalizedY : mouseY + normalizedY));
        if (magnifierEnabled && zoomFollowsMouse && !zoomGestureActive) centerZoomOnMouse();
    }

    private void centerZoomOnMouse() {
        // Translate the scaled image to center the cursor, bounded by the video edges.
        zoomTranslateX = (0.5f - mouseX) * streamView.getWidth() * zoomLevel;
        zoomTranslateY = (0.5f - mouseY) * streamView.getHeight() * zoomLevel;
        applyZoomTransform();
    }

    @Override
    public boolean onGenericMotion(View view, MotionEvent event) {
        return handleZoomTouch(view, event) || handleMotionEvent(view, event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouch(View view, MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            // Tell the OS not to buffer input events for us
            //
            // NB: This is still needed even when we call the newer requestUnbufferedDispatch()!
            view.requestUnbufferedDispatch(event);
        }

        return handleZoomTouch(view, event) || handleMotionEvent(view, event);
    }

    @Override
    public void stageStarting(final String stage) {
        if (conn.isStopRequested()) {
            // Native startup resets its interrupt flag before the first stage.
            conn.requestStop();
            return;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (spinner != null) {
                    spinner.setMessage(getResources().getString(R.string.conn_starting) + " " + stage);
                }
            }
        });
    }

    @Override
    public void stageComplete(String stage) {
    }

    private void stopConnection() {
        if (connecting || connected) {
            connecting = connected = false;
            conn.requestStop();
            updatePipAutoEnter();

            controllerHandler.stop();

            // Update GameManager state to indicate we're no longer in game
            UiHelper.notifyStreamEnded(this);

            // Stop may take a few hundred ms to do some network I/O to tell
            // the server we're going away and clean up. Let it run in a separate
            // thread to keep things smooth for the UI. Inside moonlight-common,
            // we prevent another thread from starting a connection before and
            // during the process of stopping this one.
            new Thread() {
                public void run() {
                    conn.stop();
                }
            }.start();
        }
    }

    @Override
    public void stageFailed(final String stage, final int portFlags, final int errorCode) {
        if (conn.isStopRequested()) return;
        final int startupErrorMessage = conn.getStartupErrorMessage();

        // Perform a connection test if the failure could be due to a blocked port
        // This does network I/O, so don't do it on the main thread.
        final int portTestResult = portFlags == 0 ? MoonBridge.ML_TEST_RESULT_INCONCLUSIVE :
                MoonBridge.testClientConnectivity(ServerHelper.CONNECTION_TEST_SERVER, 443, portFlags);

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (conn.isStopRequested() || isFinishing() || isDestroyed()) return;
                if (spinner != null) {
                    spinner.dismiss();
                    spinner = null;
                }

                if (!displayedFailureDialog) {
                    displayedFailureDialog = true;
                    stopConnection();
                    LimeLog.severe(stage + " failed: " + errorCode);

                    // If video initialization failed and the surface is still valid, display extra information for the user
                    if (stage.contains("video") && streamView.getHolder().getSurface().isValid()) {
                        Toast.makeText(Game.this, getResources().getText(R.string.video_decoder_init_failed), Toast.LENGTH_LONG).show();
                    }

                    String dialogText = conn.isResumeTargetMissing()
                            ? getString(R.string.quick_stream_reconnect_session_gone)
                            : getResources().getString(R.string.conn_error_msg) + " " + stage + " (error " + errorCode + ")";
                    if (!conn.isResumeTargetMissing() && startupErrorMessage != 0) {
                        dialogText = getString(R.string.conn_start_app_failed, stage, getString(startupErrorMessage));
                    }

                    if (portFlags != 0) {
                        dialogText += "\n\n" + getResources().getString(R.string.check_ports_msg) + "\n" +
                                MoonBridge.stringifyPortFlags(portFlags, "\n");
                    }

                    if (portTestResult != MoonBridge.ML_TEST_RESULT_INCONCLUSIVE && portTestResult != 0)  {
                        dialogText += "\n\n" + getResources().getString(R.string.nettest_text_blocked);
                    }

                    Dialog.displayDialog(Game.this, getResources().getString(R.string.conn_error_title), dialogText, true);
                }
            }
        });
    }

    @Override
    public void connectionTerminated(final int errorCode) {
        if (conn.isStopRequested()) return;

        // Perform a connection test if the failure could be due to a blocked port
        // This does network I/O, so don't do it on the main thread.
        final int portFlags = MoonBridge.getPortFlagsFromTerminationErrorCode(errorCode);
        final int portTestResult = MoonBridge.testClientConnectivity(ServerHelper.CONNECTION_TEST_SERVER,443, portFlags);

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (conn.isStopRequested() || isFinishing() || isDestroyed()) return;
                // Let the display go to sleep now
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

                // Stop processing controller input
                controllerHandler.stop();

                // Ungrab input
                setInputGrabState(false);

                if (!displayedFailureDialog) {
                    displayedFailureDialog = true;
                    LimeLog.severe("Connection terminated: " + errorCode);
                    stopConnection();

                    // Display the error dialog if it was an unexpected termination.
                    // Otherwise, just finish the activity immediately.
                    if (errorCode != MoonBridge.ML_ERROR_GRACEFUL_TERMINATION) {
                        String message;

                        if (portTestResult != MoonBridge.ML_TEST_RESULT_INCONCLUSIVE && portTestResult != 0) {
                            // If we got a blocked result, that supersedes any other error message
                            message = getResources().getString(R.string.nettest_text_blocked);
                        }
                        else {
                            switch (errorCode) {
                                case MoonBridge.ML_ERROR_NO_VIDEO_TRAFFIC:
                                    message = getResources().getString(R.string.no_video_received_error);
                                    break;

                                case MoonBridge.ML_ERROR_NO_VIDEO_FRAME:
                                    message = getResources().getString(R.string.no_frame_received_error);
                                    break;

                                case MoonBridge.ML_ERROR_UNEXPECTED_EARLY_TERMINATION:
                                case MoonBridge.ML_ERROR_PROTECTED_CONTENT:
                                    message = getResources().getString(R.string.early_termination_error);
                                    break;

                                case MoonBridge.ML_ERROR_FRAME_CONVERSION:
                                    message = getResources().getString(R.string.frame_conversion_error);
                                    break;

                                default:
                                    String errorCodeString;
                                    // We'll assume large errors are hex values
                                    if (Math.abs(errorCode) > 1000) {
                                        errorCodeString = Integer.toHexString(errorCode);
                                    }
                                    else {
                                        errorCodeString = Integer.toString(errorCode);
                                    }
                                    message = getResources().getString(R.string.conn_terminated_msg) + "\n\n" +
                                            getResources().getString(R.string.error_code_prefix) + " " + errorCodeString;
                                    break;
                            }
                        }

                        if (portFlags != 0) {
                            message += "\n\n" + getResources().getString(R.string.check_ports_msg) + "\n" +
                                    MoonBridge.stringifyPortFlags(portFlags, "\n");
                        }

                        Dialog.displayDialog(Game.this, getResources().getString(R.string.conn_terminated_title),
                                message, true);
                    }
                    else {
                        finish();
                    }
                }
            }
        });
    }

    @Override
    public void connectionStatusUpdate(final int connectionStatus) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (prefConfig.disableWarnings) {
                    return;
                }

                if (connectionStatus == MoonBridge.CONN_STATUS_POOR) {
                    if (prefConfig.bitrate > 5000) {
                        notificationOverlayView.setText(getResources().getString(R.string.slow_connection_msg));
                    }
                    else {
                        notificationOverlayView.setText(getResources().getString(R.string.poor_connection_msg));
                    }

                    requestedNotificationOverlayVisibility = View.VISIBLE;
                }
                else if (connectionStatus == MoonBridge.CONN_STATUS_OKAY) {
                    requestedNotificationOverlayVisibility = View.GONE;
                }

                if (!isHidingOverlays) {
                    notificationOverlayView.setVisibility(requestedNotificationOverlayVisibility);
                }
            }
        });
    }

    @Override
    public void connectionStarted() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!connecting || conn.isStopRequested() || isFinishing() || isDestroyed()) return;
                if (spinner != null) {
                    spinner.dismiss();
                    spinner = null;
                }

                connected = true;
                connecting = false;
                previousRxBytes = TrafficStats.getUidRxBytes(android.os.Process.myUid());
                previousRxSampleMs = System.currentTimeMillis();
                bitrateHandler.removeCallbacks(bitrateUpdater);
                bitrateHandler.postDelayed(bitrateUpdater, 1000);
                updatePipAutoEnter();
                updateFloatingKeyboardVisibility();
                quickMenuButton.setVisibility(View.VISIBLE);

                // Hide the mouse cursor now after a short delay.
                // Doing it before dismissing the spinner seems to be undone
                // when the spinner gets displayed. On Android Q, even now
                // is too early to capture. We will delay a second to allow
                // the spinner to dismiss before capturing.
                Handler h = new Handler();
                h.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (connected && !conn.isStopRequested() && !isFinishing() && !isDestroyed()) {
                            setInputGrabState(true);
                        }
                    }
                }, 500);

                // Keep the display on
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (prefConfig.blackScreenNextStream) {
                    // This is a one-shot setting: consume it once a stream is established so the
                    // next connection starts with the normal display unless the user opts in again.
                    PreferenceManager.getDefaultSharedPreferences(Game.this).edit()
                            .putBoolean(PreferenceConfiguration.BLACK_SCREEN_NEXT_STREAM_PREF_STRING, false)
                            .apply();
                    activateBlackScreen();
                }

                // Update GameManager state to indicate we're in game
                UiHelper.notifyStreamConnected(Game.this);

                hideSystemUi(1000);
            }
        });

        // Report this shortcut being used (off the main thread to prevent ANRs)
        ComputerDetails computer = new ComputerDetails();
        computer.name = pcName;
        computer.uuid = Game.this.getIntent().getStringExtra(EXTRA_PC_UUID);
        ShortcutHelper shortcutHelper = new ShortcutHelper(this);
        shortcutHelper.reportComputerShortcutUsed(computer);
        if (appName != null) {
            // This may be null if launched from the "Resume Session" PC context menu item
            shortcutHelper.reportGameLaunched(computer, app);
        }
    }

    @Override
    public void displayMessage(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(Game.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void displayTransientMessage(final String message) {
        if (!prefConfig.disableWarnings) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(Game.this, message, Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    @Override
    public void rumble(short controllerNumber, short lowFreqMotor, short highFreqMotor) {
        LimeLog.info(String.format((Locale)null, "Rumble on gamepad %d: %04x %04x", controllerNumber, lowFreqMotor, highFreqMotor));

        controllerHandler.handleRumble(controllerNumber, lowFreqMotor, highFreqMotor);
        if (dualSenseOutput != null) dualSenseOutput.setRumble(controllerNumber, lowFreqMotor, highFreqMotor);
    }

    @Override
    public void rumbleTriggers(short controllerNumber, short leftTrigger, short rightTrigger) {
        LimeLog.info(String.format((Locale)null, "Rumble on gamepad triggers %d: %04x %04x", controllerNumber, leftTrigger, rightTrigger));

        controllerHandler.handleRumbleTriggers(controllerNumber, leftTrigger, rightTrigger);
    }

    @Override
    public void setHdrMode(boolean enabled, byte[] hdrMetadata) {
        LimeLog.info("Display HDR mode: " + (enabled ? "enabled" : "disabled"));
        decoderRenderer.setHdrMode(enabled, hdrMetadata);
    }

    @Override
    public void setMotionEventState(short controllerNumber, byte motionType, short reportRateHz) {
        controllerHandler.handleSetMotionEventState(controllerNumber, motionType, reportRateHz);
    }

    @Override
    public void setControllerLED(short controllerNumber, byte r, byte g, byte b) {
        controllerHandler.handleSetControllerLED(controllerNumber, r, g, b);
    }

    @Override
    public void setAdaptiveTriggers(short controllerNumber, byte eventFlags, byte typeLeft,
                                    byte typeRight, byte[] left, byte[] right) {
        if (dualSenseOutput != null) {
            dualSenseOutput.setAdaptiveTriggers(controllerNumber, eventFlags, typeLeft, typeRight, left, right);
        }
    }

    private void initializeDualSenseOutput() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQUEST_BLUETOOTH_CONNECT);
            return;
        }
        if (dualSenseOutput == null) {
            dualSenseOutput = new DualSenseBluetoothOutput(this, prefConfig.triggerRumbleAssistEnabled,
                    prefConfig.rumbleToHapticsEnabled, prefConfig.triggerRumbleThreshold,
                    prefConfig.triggerRumbleStrength);
        }
        if (controllerHandler != null) controllerHandler.setDualSenseBluetoothOutput(dualSenseOutput);
        String bridgeKey = PreferenceManager.getDefaultSharedPreferences(this)
                .getString("wireless_haptics_key", "").trim();
        if (bridgeKey.length() >= 8 && simHubDsxReceiver == null) {
            simHubDsxReceiver = new SimHubDsxUdpReceiver(bridgeKey, dualSenseOutput);
            simHubDsxReceiver.start();
        }
        dualSenseOutput.setHapticBufferingMode(PreferenceManager.getDefaultSharedPreferences(this)
                .getInt(HAPTIC_BUFFERING_MODE_PREF, 0));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_BLUETOOTH_CONNECT && grantResults.length > 0 &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            initializeDualSenseOutput();
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (!surfaceCreated) {
            throw new IllegalStateException("Surface changed before creation!");
        }

        if (!attemptedConnection) {
            attemptedConnection = true;
            connecting = true;

            // Update GameManager state to indicate we're "loading" while connecting
            UiHelper.notifyStreamConnecting(Game.this);

            decoderRenderer.setRenderTarget(holder);
            audioRenderer = new AndroidAudioRenderer(Game.this, prefConfig.enableAudioFx, dualSenseOutput,
                    prefConfig.audioHapticsEnabled, prefConfig.audioHapticsGain,
                    prefConfig.rumbleToHapticsEnabled);
            audioRenderer.setHapticBufferingMode(PreferenceManager.getDefaultSharedPreferences(Game.this)
                    .getInt(HAPTIC_BUFFERING_MODE_PREF, 0));
            conn.start(audioRenderer, decoderRenderer, Game.this);
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        float desiredFrameRate;

        surfaceCreated = true;

        // Android will pick the lowest matching refresh rate for a given frame rate value, so we want
        // to report the true FPS value if refresh rate reduction is enabled. We also report the true
        // FPS value if there's no suitable matching refresh rate. In that case, Android could try to
        // select a lower refresh rate that avoids uneven pull-down (ex: 30 Hz for a 60 FPS stream on
        // a display that maxes out at 50 Hz).
        if (mayReduceRefreshRate() || desiredRefreshRate < prefConfig.fps) {
            desiredFrameRate = prefConfig.fps;
        }
        else {
            // Otherwise, we will pretend that our frame rate matches the refresh rate we picked in
            // prepareDisplayForRendering(). This will usually be the highest refresh rate that our
            // frame rate evenly divides into, which ensures the lowest possible display latency.
            desiredFrameRate = desiredRefreshRate;
        }

        // Tell the OS about our frame rate to allow it to adapt the display refresh rate appropriately
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // We want to change frame rate even if it's not seamless, since prepareDisplayForRendering()
            // will not set the display mode on S+ if it only differs by the refresh rate. It depends
            // on us to trigger the frame rate switch here.
            holder.getSurface().setFrameRate(desiredFrameRate,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ALWAYS);
        }
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            holder.getSurface().setFrameRate(desiredFrameRate,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
        }

        // Disable producer throttling on the underlying surface for reduced latency
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            holder.getSurface().setProducerThrottlingEnabled(false);
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        if (!surfaceCreated) {
            throw new IllegalStateException("Surface destroyed before creation!");
        }

        if (attemptedConnection) {
            // Let the decoder know immediately that the surface is gone
            decoderRenderer.prepareForStop();

            stopConnection();
        }
        surfaceCreated = false;
    }

    @Override
    public void mouseMove(int deltaX, int deltaY) {
        conn.sendMouseMove((short) deltaX, (short) deltaY);
    }

    @Override
    public void mouseButtonEvent(int buttonId, boolean down) {
        byte buttonIndex;

        switch (buttonId)
        {
        case EvdevListener.BUTTON_LEFT:
            buttonIndex = MouseButtonPacket.BUTTON_LEFT;
            break;
        case EvdevListener.BUTTON_MIDDLE:
            buttonIndex = MouseButtonPacket.BUTTON_MIDDLE;
            break;
        case EvdevListener.BUTTON_RIGHT:
            buttonIndex = MouseButtonPacket.BUTTON_RIGHT;
            break;
        case EvdevListener.BUTTON_X1:
            buttonIndex = MouseButtonPacket.BUTTON_X1;
            break;
        case EvdevListener.BUTTON_X2:
            buttonIndex = MouseButtonPacket.BUTTON_X2;
            break;
        default:
            LimeLog.warning("Unhandled button: "+buttonId);
            return;
        }

        if (down) {
            conn.sendMouseButtonDown(buttonIndex);
        }
        else {
            conn.sendMouseButtonUp(buttonIndex);
        }
    }

    @Override
    public void mouseVScroll(byte amount) {
        conn.sendMouseScroll(amount);
    }

    @Override
    public void mouseHScroll(byte amount) {
        conn.sendMouseHScroll(amount);
    }

    @Override
    public void keyboardEvent(boolean buttonDown, short keyCode) {
        short keyMap = keyboardTranslator.translate(keyCode, -1);
        if (keyMap != 0) {
            // handleSpecialKeys() takes the Android keycode
            if (handleSpecialKeys(keyCode, buttonDown)) {
                return;
            }

            if (buttonDown) {
                conn.sendKeyboardInput(keyMap, KeyboardPacket.KEY_DOWN, getModifierState(keyCode), (byte)0);
            }
            else {
                conn.sendKeyboardInput(keyMap, KeyboardPacket.KEY_UP, getModifierState(keyCode), (byte)0);
            }
        }
    }

    @Override
    public void onSystemUiVisibilityChange(int visibility) {
        // Don't do anything if we're not connected
        if (!connected) {
            return;
        }

        // This flag is set for all devices
        if ((visibility & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) {
            hideSystemUi(2000);
        }
        else if ((visibility & View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) == 0) {
            hideSystemUi(2000);
        }
    }

    @Override
    public void onPerfUpdate(final String text) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                decoderPerformanceText = text;
                refreshPerformanceOverlayText();
            }
        });
    }

    private void refreshPerformanceOverlayText() {
        if (performanceOverlayView == null || prefConfig == null) return;
        String header = getString(R.string.quick_menu_bitrate_stats, liveReceiveMbps, prefConfig.bitrate / 1000.0f);
        performanceOverlayView.setText(header + decoderPerformanceText);
    }

    @Override
    public void onUsbPermissionPromptStarting() {
        // Disable PiP auto-enter while the USB permission prompt is on-screen. This prevents
        // us from entering PiP while the user is interacting with the OS permission dialog.
        suppressPipRefCount++;
        updatePipAutoEnter();
    }

    @Override
    public void onUsbPermissionPromptCompleted() {
        suppressPipRefCount--;
        updatePipAutoEnter();
    }

    @Override
    public boolean onKey(View view, int keyCode, KeyEvent keyEvent) {
        switch (keyEvent.getAction()) {
            case KeyEvent.ACTION_DOWN:
                return handleKeyDown(keyEvent);
            case KeyEvent.ACTION_UP:
                return handleKeyUp(keyEvent);
            case KeyEvent.ACTION_MULTIPLE:
                return handleKeyMultiple(keyEvent);
            default:
                return false;
        }
    }
}
