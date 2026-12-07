package net.gingerbread.launcher;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.role.RoleManager;
import android.bluetooth.BluetoothAdapter;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.TrafficStats;
import android.net.Uri;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.nfc.NfcAdapter;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.provider.Telephony;
import android.speech.RecognitionListener;
import android.speech.SpeechRecognizer;
import android.telecom.TelecomManager;
import android.telephony.PhoneStateListener;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.core.app.NotificationCompat;
import androidx.core.view.MotionEventCompat;
import androidx.core.view.ViewCompat;
import androidx.webkit.ProxyConfig;
import androidx.webkit.WebViewAssetLoader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.gingerbread.launcher.CallService;
import net.gingerbread.launcher.MainActivity;
import net.gingerbread.launcher.NotifyService;
import org.json.JSONArray;
import org.json.JSONObject;

/* loaded from: classes.dex */
public class MainActivity extends Activity {
    private static final int CALL_REQUEST = 9;
    private static final int CAMERA_REQUEST = 7;
    private static final int DIALER_REQUEST = 13;
    private static final long DOUBLE_BACK_MS = 300;
    static final String EXTRA_CALL = "gb_call";
    private static final int GEO_PERMISSION_REQUEST = 21;
    private static final String HOST = "appassets.androidplatform.net";
    private static final String ICON_PATH = "/assets/site/real-icon/";
    private static final int ICON_PX = 96;
    private static final int SMS_PERMISSION_REQUEST = 23;
    private static final int VOICE_PERMISSION_REQUEST = 19;
    private static final int VOICE_REQUEST = 17;
    private static final int WIFI_SCAN_REQUEST = 11;
    private boolean askedDialer;
    private boolean askedDialerForCall;
    private boolean askedHome;
    private boolean backHeld;
    private boolean backWaiting;
    private volatile boolean batteryCharging;
    private String callAfterDialerAsk;
    private volatile boolean callForward;
    private ConnectivityManager.NetworkCallback cellCallback;
    private volatile boolean dataActive;
    private boolean dialerAskExplicit;
    private volatile boolean noService;
    private BroadcastReceiver packageReceiver;
    private String pendingCall;
    private PermissionRequest pendingCamera;
    private GeolocationPermissions.Callback pendingGeo;
    private String pendingGeoOrigin;
    private String pendingVoiceLanguage;
    private PowerManager.WakeLock proximityLock;
    private volatile boolean realBack;
    private volatile boolean realForward;
    private WebView realWeb;
    private SpeechRecognizer recognizer;
    private PhoneStateListener signalListener;
    private FrameLayout stage;
    private BroadcastReceiver statusReceiver;
    private volatile boolean usbPlugged;
    private WebView web;
    private ConnectivityManager.NetworkCallback wifiCallback;
    private static final String[] VERSIONS = {"2.2", "2.1", "2.3.6"};
    private static final Pattern LAUNCHER_MODE = Pattern.compile("^/assets/site/versions/(4\\.0\\.4)/(index\\.html)?$");
    private static final int[] TIMEOUTS = {15000, 30000, 60000, 120000, 600000, 1800000, Integer.MAX_VALUE};
    private int realProgress = 100;
    private final Set<Network> wifiNetworks = Collections.synchronizedSet(new HashSet());
    private final Set<Network> cellNetworks = Collections.synchronizedSet(new HashSet());
    // Android 4.4 (no network callbacks): Wi-Fi / mobile data from the CONNECTIVITY_ACTION broadcast.
    private volatile boolean legacyWifi, legacyCell;
    private BroadcastReceiver legacyNetReceiver;

    private boolean cellUp() { return Build.VERSION.SDK_INT >= 21 ? !this.cellNetworks.isEmpty() : this.legacyCell; }
    private boolean wifiUp() { return Build.VERSION.SDK_INT >= 21 ? !this.wifiNetworks.isEmpty() : this.legacyWifi; }

    @SuppressWarnings("deprecation")
    private void watchNetworksKitKat() {
        if (this.legacyNetReceiver != null) return;
        this.legacyNetReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                boolean wifi = false, cell = false;
                try {
                    android.net.NetworkInfo w = cm == null ? null : cm.getNetworkInfo(ConnectivityManager.TYPE_WIFI);
                    android.net.NetworkInfo m = cm == null ? null : cm.getNetworkInfo(ConnectivityManager.TYPE_MOBILE);
                    wifi = w != null && w.isConnected();
                    cell = m != null && m.isConnected();
                } catch (Exception ignored) { }
                boolean changed = wifi != MainActivity.this.legacyWifi || cell != MainActivity.this.legacyCell;
                MainActivity.this.legacyWifi = wifi;
                MainActivity.this.legacyCell = cell;
                if (changed) { MainActivity.this.tellPageWifi(); MainActivity.this.tellPagePhone(); }
            }
        };
        try { registerReceiver(this.legacyNetReceiver, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION)); } catch (Exception ignored) { }
    }

    /** Signal bars 0-4: SignalStrength.getLevel (6.0+), else from the GSM / CDMA readings as Android 4.4 did. */
    @SuppressWarnings("deprecation")
    static int signalBars(SignalStrength s) {
        if (Build.VERSION.SDK_INT >= 23) return s.getLevel();
        if (s.isGsm()) {
            int asu = s.getGsmSignalStrength();
            if (asu <= 2 || asu == 99) return 0;
            if (asu >= 12) return 4;
            if (asu >= 8) return 3;
            if (asu >= 5) return 2;
            return 1;
        }
        int dbm = s.getCdmaDbm();
        if (dbm >= -75) return 4;
        if (dbm >= -85) return 3;
        if (dbm >= -95) return 2;
        if (dbm >= -100) return 1;
        return 0;
    }
    private volatile int signalLevel = 4;
    private final Handler keys = new Handler(Looper.getMainLooper());
    private long lastMobileBytes = -1;
    private final Runnable trafficCheck = new Runnable() { // from class: net.gingerbread.launcher.MainActivity.1
        @Override // java.lang.Runnable
        public void run() {
            long mobileRxBytes = TrafficStats.getMobileRxBytes() + TrafficStats.getMobileTxBytes();
            boolean z = MainActivity.this.cellUp() && MainActivity.this.lastMobileBytes >= 0 && mobileRxBytes > MainActivity.this.lastMobileBytes;
            MainActivity.this.lastMobileBytes = mobileRxBytes;
            if (z != MainActivity.this.dataActive) {
                MainActivity.this.dataActive = z;
                MainActivity.this.tellPagePhone();
            }
            MainActivity.this.keys.postDelayed(this, 1000L);
        }
    };
    private volatile int batteryLevel = 100;
    private final Set<String> shownCalls = Collections.synchronizedSet(new HashSet());
    private final Map<String, AlertDialog> fallbackDialogs = new HashMap();
    private final Map<String, String> callStates = new HashMap();
    private final Map<String, String> callNumbers = new HashMap();
    private final Set<String> fallbackScheduled = new HashSet();
    private final Runnable singleBack = new Runnable() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda8
        @Override // java.lang.Runnable
        public final void run() {
            MainActivity.this.lambda$new$13();
        }
    };

    /* JADX INFO: Access modifiers changed from: private */
    public String startUrl() {
        String string = getSharedPreferences("launcher", 0).getString("version", "2.2");
        return "https://appassets.androidplatform.net/assets/site/versions/" + (Arrays.asList(VERSIONS).contains(string) ? string : "2.2") + "/index.html";
    }

    @Override // android.app.Activity
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        hideStatusBar();
        final WebViewAssetLoader build = new WebViewAssetLoader.Builder().setDomain("appassets.androidplatform.net").addPathHandler(ICON_PATH, new WebViewAssetLoader.PathHandler() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda13
            @Override // androidx.webkit.WebViewAssetLoader.PathHandler
            public final WebResourceResponse handle(String str) {
                WebResourceResponse lambda$onCreate$0;
                lambda$onCreate$0 = MainActivity.this.lambda$onCreate$0(str);
                return lambda$onCreate$0;
            }
        }).addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        WebView webView = new WebView(this);
        this.web = webView;
        webView.setBackgroundColor(ViewCompat.MEASURED_STATE_MASK);
        this.web.setOverScrollMode(2);
        WebSettings settings = this.web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setCacheMode(2);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setTextZoom(100);
        settings.setSupportZoom(false);
        WebView webView2 = this.web;
        webView2.addJavascriptInterface(new Bridge(), "AndroidLauncher");
        webView2.addJavascriptInterface(new GBSmsBridge(this, webView2), "GBSms");
        webView2.addJavascriptInterface(new GBSystemBridge(this), "GBSys");
        this.web.setWebViewClient(new WebViewClient() { // from class: net.gingerbread.launcher.MainActivity.2
            // The launcher's own pages, app icons and the 4.0.4 launcher mode, from the app's assets.
            private WebResourceResponse intercept(Uri url) {
                String path = url.getPath();
                if ("appassets.androidplatform.net".equals(url.getHost()) && path != null) {
                    if (path.startsWith(MainActivity.ICON_PATH)) {
                        WebResourceResponse icon = MainActivity.this.lambda$onCreate$0(path.substring(23));
                        if (icon != null) return icon;
                    }
                    Matcher matcher = MainActivity.LAUNCHER_MODE.matcher(path);
                    if (matcher.matches()) {
                        WebResourceResponse page = MainActivity.this.launcherPage(matcher.group(1));
                        if (page != null) return page;
                    }
                }
                return build.shouldInterceptRequest(url);
            }

            @Override // Android 5.0 and up
            @android.annotation.TargetApi(21)
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return intercept(request.getUrl());
            }

            @Override // Android 4.4 (HTC Desire 320): only this one is called
            @SuppressWarnings("deprecation")
            public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                if (Build.VERSION.SDK_INT >= 21) return super.shouldInterceptRequest(view, url);
                return intercept(Uri.parse(url));
            }

            @Override // android.webkit.WebViewClient
            public void onPageFinished(WebView webView3, String str) {
                if (Build.VERSION.SDK_INT >= 23) CallService.reportAll();
                MainActivity mainActivity = MainActivity.this;
                mainActivity.handleDialIntent(mainActivity.getIntent());
            }

            private boolean open(Uri url) {
                if ("appassets.androidplatform.net".equals(url.getHost())) return false;
                MainActivity.this.startSafely(new Intent("android.intent.action.VIEW", url));
                return true;
            }

            @Override // Android 7.0 and up
            @android.annotation.TargetApi(24)
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return open(request.getUrl());
            }

            @Override // Android 4.4 - 6.0
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return open(Uri.parse(url));
            }
        });
        this.web.setWebChromeClient(new AnonymousClass3());
        FrameLayout frameLayout = new FrameLayout(this);
        this.stage = frameLayout;
        frameLayout.addView(this.web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(this.stage);
        NotifyService.sink = new NotifyService.Sink() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda14
            @Override // net.gingerbread.launcher.NotifyService.Sink
            public final void notes(String str) {
                MainActivity.this.lambda$onCreate$2(str);
            }
        };
        NotifyService.inboxChanged = new Runnable() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda15
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.tellPageInbox();
            }
        };
        if (bundle != null) {
            this.web.restoreState(bundle);
        } else {
            this.web.loadUrl(startUrl());
        }
        this.packageReceiver = new BroadcastReceiver() { // from class: net.gingerbread.launcher.MainActivity.4
            @Override // android.content.BroadcastReceiver
            public void onReceive(Context context, Intent intent) {
                MainActivity.this.web.evaluateJavascript("window.gbRealAppsChanged && window.gbRealAppsChanged()", null);
            }
        };
        watchWifi();
        watchBatteryAndAlarm();
        if (Compat.telecom()) CallService.sink = new CallService.Sink() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda16
            @Override // net.gingerbread.launcher.CallService.Sink
            public final void onCall(String str, boolean z) {
                MainActivity.this.onCallReport(str, z);
            }
        };
        offerDefaults();
        watchPhone();
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction("android.intent.action.PACKAGE_ADDED");
        intentFilter.addAction("android.intent.action.PACKAGE_REMOVED");
        intentFilter.addAction("android.intent.action.PACKAGE_CHANGED");
        intentFilter.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(this.packageReceiver, intentFilter, 2);
        } else {
            registerReceiver(this.packageReceiver, intentFilter);
        }
    }

    /* renamed from: net.gingerbread.launcher.MainActivity$3, reason: invalid class name */
    class AnonymousClass3 extends WebChromeClient {
        AnonymousClass3() {
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$onPermissionRequest$0(PermissionRequest permissionRequest) {
            MainActivity.this.handleCameraRequest(permissionRequest);
        }

        @Override // android.webkit.WebChromeClient
        public void onPermissionRequest(final PermissionRequest permissionRequest) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$3$$ExternalSyntheticLambda0
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.AnonymousClass3.this.lambda$onPermissionRequest$0(permissionRequest);
                }
            });
        }

        @Override // android.webkit.WebChromeClient
        public void onPermissionRequestCanceled(PermissionRequest permissionRequest) {
            if (permissionRequest == MainActivity.this.pendingCamera) {
                MainActivity.this.pendingCamera = null;
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$onCreate$1(String str) {
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("window.gbRealNotes && window.gbRealNotes(" + JSONObject.quote(str) + ")", null);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$onCreate$2(final String str) {
        runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda3
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.lambda$onCreate$1(str);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void readBattery(Intent intent) {
        if (intent == null) {
            return;
        }
        int intExtra = intent.getIntExtra("level", -1);
        int intExtra2 = intent.getIntExtra("scale", 100);
        if (intExtra >= 0 && intExtra2 > 0) {
            this.batteryLevel = Math.round((intExtra * 100.0f) / intExtra2);
        }
        boolean z = false;
        this.usbPlugged = intent.getIntExtra("plugged", 0) == 2;
        int intExtra3 = intent.getIntExtra(NotificationCompat.CATEGORY_STATUS, -1);
        if (intExtra3 == 2 || (intExtra3 == 5 && intent.getIntExtra("plugged", 0) != 0)) {
            z = true;
        }
        this.batteryCharging = z;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean alarmSet() {
        return Compat.alarmSet(this);
    }

    private void watchBatteryAndAlarm() {
        this.statusReceiver = new BroadcastReceiver() { // from class: net.gingerbread.launcher.MainActivity.5
            @Override // android.content.BroadcastReceiver
            public void onReceive(Context context, Intent intent) {
                if ("android.intent.action.BATTERY_CHANGED".equals(intent.getAction())) {
                    MainActivity.this.readBattery(intent);
                    if (MainActivity.this.web != null) {
                        MainActivity.this.web.evaluateJavascript("window.gbRealBattery && window.gbRealBattery(" + MainActivity.this.batteryLevel + "," + MainActivity.this.batteryCharging + ")", null);
                    }
                    MainActivity.this.tellPagePhone();
                    return;
                }
                if ("android.net.wifi.SCAN_RESULTS".equals(intent.getAction()) || "android.net.wifi.STATE_CHANGE".equals(intent.getAction()) || "android.net.wifi.WIFI_STATE_CHANGED".equals(intent.getAction())) {
                    MainActivity.this.tellPageWifiList();
                    MainActivity.this.tellPagePhone();
                    return;
                }
                if ("android.intent.action.SCREEN_OFF".equals(intent.getAction())) {
                    if (MainActivity.this.web != null) {
                        MainActivity.this.web.evaluateJavascript("window.gbLockNow && window.gbLockNow()", null);
                    }
                } else if (!"android.app.action.NEXT_ALARM_CLOCK_CHANGED".equals(intent.getAction())) {
                    MainActivity.this.tellPagePhone();
                } else if (MainActivity.this.web != null) {
                    MainActivity.this.web.evaluateJavascript("window.gbRealAlarm && window.gbRealAlarm(" + MainActivity.this.alarmSet() + ")", null);
                }
            }
        };
        IntentFilter intentFilter = new IntentFilter("android.intent.action.BATTERY_CHANGED");
        intentFilter.addAction("android.app.action.NEXT_ALARM_CLOCK_CHANGED");
        intentFilter.addAction("android.intent.action.AIRPLANE_MODE");
        intentFilter.addAction("android.intent.action.HEADSET_PLUG");
        intentFilter.addAction("android.intent.action.SCREEN_OFF");
        intentFilter.addAction("android.net.wifi.RSSI_CHANGED");
        intentFilter.addAction("android.net.wifi.SCAN_RESULTS");
        intentFilter.addAction("android.net.wifi.STATE_CHANGE");
        intentFilter.addAction("android.net.wifi.WIFI_STATE_CHANGED");
        intentFilter.addAction("android.media.RINGER_MODE_CHANGED");
        intentFilter.addAction("android.bluetooth.adapter.action.STATE_CHANGED");
        intentFilter.addAction("android.bluetooth.adapter.action.CONNECTION_STATE_CHANGED");
        readBattery(Build.VERSION.SDK_INT >= 33 ? registerReceiver(this.statusReceiver, intentFilter, 2) : registerReceiver(this.statusReceiver, intentFilter));
    }

    private String dataType() {
        if (!cellUp()) {
            return "";
        }
        TelephonyManager telephonyManager = (TelephonyManager) getSystemService("phone");
        int i = 0;
        if (telephonyManager != null) {
            try {
                i = Build.VERSION.SDK_INT >= 30 ? telephonyManager.getDataNetworkType() : telephonyManager.getNetworkType();
            } catch (SecurityException unused) {
            }
        }
        switch (i) {
            case 1:
            case 4:
            case 7:
            case 11:
            case 16:
                return "g";
            case 2:
                return "e";
            case 3:
            case 5:
            case 6:
            case MotionEventCompat.AXIS_RX /* 12 */:
            case MotionEventCompat.AXIS_RZ /* 14 */:
            case 17:
                return "3g";
            case 8:
            case 9:
            case 10:
            case 13:
            case MotionEventCompat.AXIS_HAT_X /* 15 */:
            default:
                return "h";
        }
    }

    private boolean noSim() {
        TelephonyManager telephonyManager = (TelephonyManager) getSystemService("phone");
        return telephonyManager == null || telephonyManager.getSimState() == 1;
    }

    private boolean airplaneMode() {
        return Settings.Global.getInt(getContentResolver(), "airplane_mode_on", 0) != 0;
    }

    private int wifiLevel() {
        try {
            WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService("wifi");
            if (wifiManager != null && wifiManager.getConnectionInfo() != null) {
                return Math.max(0, Math.min(4, WifiManager.calculateSignalLevel(wifiManager.getConnectionInfo().getRssi(), 5)));
            }
            return 4;
        } catch (RuntimeException unused) {
            return 4;
        }
    }

    private String ringer() {
        AudioManager audioManager = (AudioManager) getSystemService("audio");
        if (audioManager == null) {
            return "";
        }
        int ringerMode = audioManager.getRingerMode();
        if (ringerMode == 1) {
            return "vibrate";
        }
        return ringerMode == 0 ? "silent" : "";
    }

    private boolean[] bluetooth() {
        boolean z;
        try {
            BluetoothAdapter defaultAdapter = BluetoothAdapter.getDefaultAdapter();
            if (defaultAdapter != null && defaultAdapter.isEnabled()) {
                if (defaultAdapter.getProfileConnectionState(2) != 2 && defaultAdapter.getProfileConnectionState(1) != 2) {
                    z = false;
                    return new boolean[]{true, z};
                }
                z = true;
                return new boolean[]{true, z};
            }
            return new boolean[]{false, false};
        } catch (SecurityException unused) {
            return new boolean[]{false, false};
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public String phoneJson() {
        boolean[] bluetooth = bluetooth();
        boolean z = false;
        StringBuilder append = new StringBuilder("{\"signal\":").append(this.noService ? -1 : this.signalLevel).append(",\"data\":\"").append(dataType()).append("\",\"dataActive\":").append(this.dataActive).append(",\"noSim\":").append(noSim()).append(",\"airplane\":").append(airplaneMode()).append(",\"wifiLevel\":").append(wifiLevel()).append(",\"ringer\":\"").append(ringer()).append("\",\"bluetooth\":").append(bluetooth[0]).append(",\"bluetoothConnected\":").append(bluetooth[1]).append(",\"roaming\":").append(roaming()).append(",\"headset\":").append(headset()).append(",\"usb\":").append(this.usbPlugged).append(",\"adb\":");
        if (this.usbPlugged && adbOn()) {
            z = true;
        }
        return append.append(z).append(",\"vpn\":").append(vpnOn()).append(",\"syncing\":").append(syncing()).append(",\"lowStorage\":").append(lowStorage()).append(",\"openWifi\":").append(openWifiNearby()).append(",\"tetherWifi\":").append(hotspotOn()).append(",\"tetherUsb\":").append(usbTethered()).append(",\"callForward\":").append(this.callForward).append("}").toString();
    }

    private boolean vpnOn() {
        if (Build.VERSION.SDK_INT < 21) return false;   // no VPN transport info before Android 5.0
        try {
            ConnectivityManager connectivityManager = (ConnectivityManager) getSystemService("connectivity");
            for (Network network : connectivityManager.getAllNetworks()) {
                NetworkCapabilities networkCapabilities = connectivityManager.getNetworkCapabilities(network);
                if (networkCapabilities != null && networkCapabilities.hasTransport(4)) {
                    return true;
                }
            }
        } catch (Exception unused) {
        }
        return false;
    }

    private boolean syncing() {
        try {
            return !ContentResolver.getCurrentSyncs().isEmpty();
        } catch (Exception unused) {
            return false;
        }
    }

    private boolean lowStorage() {
        try {
            StatFs statFs = new StatFs(Environment.getDataDirectory().getPath());
            return statFs.getAvailableBytes() < statFs.getTotalBytes() / 10;
        } catch (Exception unused) {
            return false;
        }
    }

    private boolean openWifiNearby() {
        try {
            WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService("wifi");
            if (wifiManager != null && wifiManager.isWifiEnabled() && !wifiConnected()) {
                for (ScanResult scanResult : wifiManager.getScanResults()) {
                    String str = scanResult.capabilities == null ? "" : scanResult.capabilities;
                    if (scanResult.SSID != null && !scanResult.SSID.isEmpty() && !str.contains("WPA") && !str.contains("WEP") && !str.contains("PSK") && !str.contains("EAP") && !str.contains("SAE")) {
                        return true;
                    }
                }
                return false;
            }
            return false;
        } catch (Exception unused) {
            return false;
        }
    }

    private boolean hotspotOn() {
        try {
            return ((Boolean) WifiManager.class.getMethod("isWifiApEnabled", new Class[0]).invoke((WifiManager) getApplicationContext().getSystemService("wifi"), new Object[0])).booleanValue();
        } catch (Throwable unused) {
            return false;
        }
    }

    private boolean usbTethered() {
        try {
            String[] strArr = (String[]) ConnectivityManager.class.getMethod("getTetheredIfaces", new Class[0]).invoke((ConnectivityManager) getSystemService("connectivity"), new Object[0]);
            if (strArr == null) {
                return false;
            }
            for (String str : strArr) {
                if (str.startsWith("rndis") || str.startsWith("usb") || str.startsWith("ncm")) {
                    return true;
                }
            }
            return false;
        } catch (Throwable unused) {
            return false;
        }
    }

    private boolean roaming() {
        try {
            TelephonyManager telephonyManager = (TelephonyManager) getSystemService("phone");
            if (telephonyManager != null) {
                return telephonyManager.isNetworkRoaming();
            }
            return false;
        } catch (Exception unused) {
            return false;
        }
    }

    private boolean headset() {
        AudioManager audioManager = (AudioManager) getSystemService("audio");
        return audioManager != null && audioManager.isWiredHeadsetOn();
    }

    private boolean adbOn() {
        try {
            return Settings.Global.getInt(getContentResolver(), "adb_enabled", 0) == 1;
        } catch (Exception unused) {
            return false;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$tellPagePhone$3() {
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("window.gbRealPhone && window.gbRealPhone(" + phoneJson() + ")", null);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void tellPagePhone() {
        runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda4
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.lambda$tellPagePhone$3();
            }
        });
    }

    private void watchPhone() {
        TelephonyManager telephonyManager = (TelephonyManager) getSystemService("phone");
        if (telephonyManager != null) {
            PhoneStateListener phoneStateListener = new PhoneStateListener() { // from class: net.gingerbread.launcher.MainActivity.6
                @Override // android.telephony.PhoneStateListener
                public void onSignalStrengthsChanged(SignalStrength signalStrength) {
                    MainActivity.this.signalLevel = Math.max(0, Math.min(4, MainActivity.signalBars(signalStrength)));
                    MainActivity.this.tellPagePhone();
                }

                @Override // android.telephony.PhoneStateListener
                public void onDataConnectionStateChanged(int i, int i2) {
                    MainActivity.this.tellPagePhone();
                }

                @Override // android.telephony.PhoneStateListener
                public void onCallForwardingIndicatorChanged(boolean z) {
                    MainActivity.this.callForward = z;
                    MainActivity.this.tellPagePhone();
                }

                @Override // android.telephony.PhoneStateListener
                public void onServiceStateChanged(ServiceState serviceState) {
                    int state = serviceState == null ? 0 : serviceState.getState();
                    MainActivity.this.noService = state == 1 || state == 2;
                    MainActivity.this.tellPagePhone();
                }
            };
            this.signalListener = phoneStateListener;
            try {
                try {
                    telephonyManager.listen(phoneStateListener, 321);
                } catch (SecurityException unused) {
                    telephonyManager.listen(this.signalListener, 256);
                }
            } catch (SecurityException unused2) {
                this.signalListener = null;
            }
            if (this.signalListener != null && Compat.granted(this, "android.permission.READ_PHONE_STATE")) {
                try {
                    telephonyManager.listen(this.signalListener, 329);
                } catch (SecurityException unused3) {
                }
            }
        }
        ConnectivityManager connectivityManager = (ConnectivityManager) getSystemService("connectivity");
        if (connectivityManager == null) {
            return;
        }
        if (Build.VERSION.SDK_INT < 21) { watchNetworksKitKat(); return; }
        this.cellCallback = new ConnectivityManager.NetworkCallback() { // from class: net.gingerbread.launcher.MainActivity.7
            @Override // android.net.ConnectivityManager.NetworkCallback
            public void onAvailable(Network network) {
                MainActivity.this.cellNetworks.add(network);
                MainActivity.this.tellPagePhone();
            }

            @Override // android.net.ConnectivityManager.NetworkCallback
            public void onLost(Network network) {
                MainActivity.this.cellNetworks.remove(network);
                MainActivity.this.tellPagePhone();
            }
        };
        try {
            connectivityManager.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(0).addCapability(12).build(), this.cellCallback);
        } catch (RuntimeException unused4) {
            this.cellCallback = null;
        }
    }

    private int volumePercent(AudioManager audioManager, int i) {
        int streamMaxVolume = audioManager.getStreamMaxVolume(i);
        if (streamMaxVolume > 0) {
            return Math.round((audioManager.getStreamVolume(i) * 100.0f) / streamMaxVolume);
        }
        return 0;
    }

    private int systemInt(String str, int i) {
        try {
            return Settings.System.getInt(getContentResolver(), str);
        } catch (Exception unused) {
            return i;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public String settingsJson() {
        JSONObject jSONObject = new JSONObject();
        try {
            jSONObject.put("airplane", airplaneMode());
            WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService("wifi");
            if (wifiManager != null) {
                jSONObject.put("wifi", wifiManager.isWifiEnabled());
            }
            jSONObject.put("bluetooth", bluetooth()[0]);
            LocationManager locationManager = (LocationManager) getSystemService("location");
            if (locationManager != null) {
                jSONObject.put("gps", locationManager.isProviderEnabled("gps"));
                jSONObject.put("networkLocation", locationManager.isProviderEnabled("network"));
            }
            try {
                NfcAdapter defaultAdapter = NfcAdapter.getDefaultAdapter(this);
                if (defaultAdapter != null) {
                    jSONObject.put("nfc", defaultAdapter.isEnabled());
                }
            } catch (Exception unused) {
            }
            AudioManager audioManager = (AudioManager) getSystemService("audio");
            if (audioManager != null) {
                int ringerMode = audioManager.getRingerMode();
                jSONObject.put("silent", ringerMode != 2);
                jSONObject.put("vibrate", ringerMode == 1);
                jSONObject.put("ringVolume", volumePercent(audioManager, 2));
                jSONObject.put("mediaVolume", volumePercent(audioManager, 3));
                jSONObject.put("alarmVolume", volumePercent(audioManager, 4));
                jSONObject.put("notificationVolume", volumePercent(audioManager, 5));
            }
            jSONObject.put("brightness", Math.round((systemInt("screen_brightness", 128) * 100.0f) / 255.0f));
            jSONObject.put("autoBrightness", systemInt("screen_brightness_mode", 0) == 1);
            jSONObject.put("autoSync", ContentResolver.getMasterSyncAutomatically());
            int systemInt = systemInt("screen_off_timeout", 30000);
            int length = TIMEOUTS.length - 1;
            int i = 0;
            while (true) {
                int[] iArr = TIMEOUTS;
                if (i >= iArr.length) {
                    break;
                }
                if (systemInt <= iArr[i]) {
                    length = i;
                    break;
                }
                i++;
            }
            jSONObject.put("screenTimeout", length);
            jSONObject.put("rotate", systemInt("accelerometer_rotation", 0) == 1);
            jSONObject.put("haptic", systemInt("haptic_feedback_enabled", 1) == 1);
            jSONObject.put("soundEffects", systemInt("sound_effects_enabled", 1) == 1);
            jSONObject.put("dtmfTone", systemInt("dtmf_tone", 1) == 1);
        } catch (Exception unused2) {
        }
        return jSONObject.toString();
    }

    private String openSettings(String str) {
        Intent intent = new Intent(str);
        if ("android.settings.action.MANAGE_WRITE_SETTINGS".equals(str) || "android.settings.MANAGE_UNKNOWN_APP_SOURCES".equals(str)) {
            intent.setData(Uri.parse("package:" + getPackageName()));
        }
        try {
            try {
                intent.addFlags(268435456);
                startActivity(intent);
                return "opened";
            } catch (Exception unused) {
                startActivity(new Intent("android.settings.SETTINGS").addFlags(268435456));
                return "opened";
            }
        } catch (Exception unused2) {
            return "no";
        }
    }

    private String writeSystem(String str, int i) {
        if (!Compat.canWrite(this)) {
            return openSettings("android.settings.action.MANAGE_WRITE_SETTINGS");
        }
        try {
            Settings.System.putInt(getContentResolver(), str, i);
            return "ok";
        } catch (Exception unused) {
            return "no";
        }
    }

    private String setVolume(int i, String str) {
        AudioManager audioManager = (AudioManager) getSystemService("audio");
        if (audioManager == null) {
            return "no";
        }
        try {
            audioManager.setStreamVolume(i, Math.round((Float.parseFloat(str) * audioManager.getStreamMaxVolume(i)) / 100.0f), 0);
            return "ok";
        } catch (Exception unused) {
            return "no";
        }
    }

    private String setRinger(String str) {
        AudioManager audioManager = (AudioManager) getSystemService("audio");
        if (audioManager == null) {
            return "no";
        }
        int i = "silent".equals(str) ? 0 : "vibrate".equals(str) ? 1 : 2;
        try {
            audioManager.setRingerMode(i);
            return "ok";
        } catch (SecurityException unused) {
            NotificationManager notificationManager = (NotificationManager) getSystemService("notification");
            if (i == 0) {
                try {
                    audioManager.setRingerMode(1);
                } catch (SecurityException unused2) {
                }
            }
            return Compat.policyAccess(notificationManager) ? "no" : openSettings("android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS");
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    /* JADX WARN: Code restructure failed: missing block: B:174:0x01ab, code lost:
    
        if (r13.disable() != false) goto L131;
    @SuppressWarnings({"deprecation", "MissingPermission"})
    public String setSetting(String key, String value) {
        boolean on = "true".equals(value);
        switch (key) {
            case "wifi":
                if (Build.VERSION.SDK_INT < 29) {
                    WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                    try { if (wm != null && wm.setWifiEnabled(on)) return "ok"; } catch (SecurityException ignored) { }
                }
                return openSettings(Build.VERSION.SDK_INT >= 29 ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS);
            case "bluetooth":
                try {
                    BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                    if (adapter != null && Build.VERSION.SDK_INT < 33 && (on ? adapter.enable() : adapter.disable())) return "ok";
                } catch (SecurityException ignored) { }
                return openSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
            case "bluetoothVisible":
                if (!on) return "ok";
                return startDiscoverable();
            case "airplane":
                return openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS);
            case "dataEnabled": case "dataRoaming":
                return openSettings(Settings.ACTION_DATA_ROAMING_SETTINGS);
            case "gps": case "networkLocation": case "assistedGps":
                return openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
            case "nfc":
                return openSettings(Settings.ACTION_NFC_SETTINGS);
            case "portableHotspot":
                return openSettings(Settings.ACTION_WIRELESS_SETTINGS);
            case "usbDebug": case "stayAwake": case "mockLocations":
                return openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            case "unknownSources":
                return openSettings(Build.VERSION.SDK_INT >= 26 ? "android.settings.MANAGE_UNKNOWN_APP_SOURCES" : Settings.ACTION_SECURITY_SETTINGS);
            case "ringer":
                return setRinger(value);
            case "ringVolume": return setVolume(AudioManager.STREAM_RING, value);
            case "mediaVolume": return setVolume(AudioManager.STREAM_MUSIC, value);
            case "alarmVolume": return setVolume(AudioManager.STREAM_ALARM, value);
            case "notificationVolume": return setVolume(AudioManager.STREAM_NOTIFICATION, value);
            case "brightness": {
                int level = Math.max(1, Math.min(255, Math.round(Float.parseFloat(value) * 255f / 100f)));
                // Until "Modify system settings" is allowed, at least the launcher's own screen takes the brightness.
                boolean system = Compat.canWrite(this);
                android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = system ? -1f : level / 255f;
                getWindow().setAttributes(lp);
                return writeSystem(Settings.System.SCREEN_BRIGHTNESS, level);
            }
            case "autoBrightness":
                return writeSystem(Settings.System.SCREEN_BRIGHTNESS_MODE, on ? Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC : Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            case "screenTimeout": {
                int index = Math.max(0, Math.min(TIMEOUTS.length - 1, (int) Float.parseFloat(value)));
                return writeSystem(Settings.System.SCREEN_OFF_TIMEOUT, TIMEOUTS[index]);
            }
            case "rotate": return writeSystem(Settings.System.ACCELEROMETER_ROTATION, on ? 1 : 0);
            case "haptic": return writeSystem(Settings.System.HAPTIC_FEEDBACK_ENABLED, on ? 1 : 0);
            case "soundEffects": return writeSystem(Settings.System.SOUND_EFFECTS_ENABLED, on ? 1 : 0);
            case "dtmfTone": return writeSystem(Settings.System.DTMF_TONE_WHEN_DIALING, on ? 1 : 0);
            // The Power control widget's Sync button: the phone's "Auto sync data" switch.
            case "autoSync":
                try { android.content.ContentResolver.setMasterSyncAutomatically(on); return "ok"; }
                catch (SecurityException e) { return openSettings(Settings.ACTION_SYNC_SETTINGS); }
            default:
                return "no";
        }
    }

    private String startDiscoverable() {
        try {
            startActivity(new Intent("android.bluetooth.adapter.action.REQUEST_DISCOVERABLE").addFlags(268435456));
            return "opened";
        } catch (Exception unused) {
            return openSettings("android.settings.BLUETOOTH_SETTINGS");
        }
    }

    private WifiManager wifi() {
        return (WifiManager) getApplicationContext().getSystemService("wifi");
    }

    private boolean locationAllowed() {
        return Compat.granted(this, "android.permission.ACCESS_FINE_LOCATION");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$tellPageWifiList$4() {
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("window.gbRealWifiNetworks && window.gbRealWifiNetworks()", null);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void tellPageWifiList() {
        runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda2
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.lambda$tellPageWifiList$4();
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public String wifiScan() {
        boolean z = true;
        if (!locationAllowed()) {
            Compat.request(this, new String[]{"android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION"}, 11);
            return "asking";
        }
        LocationManager locationManager = (LocationManager) getSystemService("location");
        if (locationManager != null && Build.VERSION.SDK_INT >= 28 && !locationManager.isLocationEnabled()) {
            z = false;
        }
        WifiManager wifi = wifi();
        if (wifi != null) {
            try {
                wifi.startScan();
            } catch (Exception unused) {
            }
        }
        return z ? "ok" : "location-off";
    }

    private static String security(String str) {
        if (str == null) {
            return "Open";
        }
        if (str.contains("WPA2") || str.contains("RSN") || str.contains("SAE")) {
            return "WPA2";
        }
        if (str.contains("WPA")) {
            return "WPA";
        }
        if (!str.contains("WEP")) {
            return "Open";
        }
        return "WEP";
    }

    /* JADX INFO: Access modifiers changed from: private */
    public String wifiNetworksJson() {
        ScanResult scanResult;
        JSONArray jSONArray = new JSONArray();
        WifiManager wifi = wifi();
        if (wifi == null || !locationAllowed()) {
            return jSONArray.toString();
        }
        LinkedHashMap linkedHashMap = new LinkedHashMap();
        try {
            for (ScanResult scanResult2 : wifi.getScanResults()) {
                if (scanResult2.SSID != null && !scanResult2.SSID.isEmpty() && ((scanResult = (ScanResult) linkedHashMap.get(scanResult2.SSID)) == null || scanResult2.level > scanResult.level)) {
                    linkedHashMap.put(scanResult2.SSID, scanResult2);
                }
            }
            ArrayList<ScanResult> arrayList = new ArrayList(linkedHashMap.values());
            java.util.Collections.sort(arrayList, new Comparator() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda9
                @Override // java.util.Comparator
                public final int compare(Object obj, Object obj2) {
                    return MainActivity.lambda$wifiNetworksJson$5((ScanResult) obj, (ScanResult) obj2);
                }
            });
            for (ScanResult scanResult3 : arrayList) {
                try {
                    JSONObject jSONObject = new JSONObject();
                    jSONObject.put("name", scanResult3.SSID);
                    jSONObject.put("security", security(scanResult3.capabilities));
                    jSONObject.put("strength", Math.max(0, Math.min(4, WifiManager.calculateSignalLevel(scanResult3.level, 5))));
                    jSONArray.put(jSONObject);
                } catch (Exception unused) {
                }
            }
            return jSONArray.toString();
        } catch (SecurityException unused2) {
            return jSONArray.toString();
        }
    }

    static /* synthetic */ int lambda$wifiNetworksJson$5(ScanResult scanResult, ScanResult scanResult2) {
        return scanResult2.level - scanResult.level;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public String wifiCurrent() {
        WifiManager wifi;
        String str;
        if (!wifiConnected()) {
            return "";
        }
        try {
            wifi = wifi();
        } catch (Exception unused) {
        }
        if (wifi != null && wifi.getConnectionInfo() != null) {
            str = wifi.getConnectionInfo().getSSID();
            if (str != null && !str.equals("<unknown ssid>")) {
                return str.length() >= 2 ? str : str;
            }
            return "";
        }
        str = "";
        if (str != null) {
            return str.length() >= 2 ? str : str;
        }
        return "";
    }

    private WifiConfiguration configured(WifiManager wifiManager, String str) {
        try {
            List<WifiConfiguration> configuredNetworks = wifiManager.getConfiguredNetworks();
            if (configuredNetworks == null) {
                return null;
            }
            for (WifiConfiguration wifiConfiguration : configuredNetworks) {
                if (("\"" + str + "\"").equals(wifiConfiguration.SSID)) {
                    return wifiConfiguration;
                }
            }
            return null;
        } catch (SecurityException unused) {
            return null;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public String wifiConnect(String str, String str2) {
        String str3;
        WifiManager wifi = wifi();
        if (wifi == null || str == null || str.isEmpty()) {
            return "no";
        }
        if (Build.VERSION.SDK_INT >= 29) {
            return openSettings("android.settings.panel.action.WIFI");
        }
        try {
            if (!wifi.isWifiEnabled()) {
                wifi.setWifiEnabled(true);
            }
            Iterator<ScanResult> it = wifi.getScanResults().iterator();
            while (true) {
                if (!it.hasNext()) {
                    str3 = "Open";
                    break;
                }
                ScanResult next = it.next();
                if (str.equals(next.SSID)) {
                    str3 = security(next.capabilities);
                    break;
                }
            }
            WifiConfiguration wifiConfiguration = new WifiConfiguration();
            wifiConfiguration.SSID = "\"" + str + "\"";
            if ("Open".equals(str3)) {
                wifiConfiguration.allowedKeyManagement.set(0);
            } else if ("WEP".equals(str3)) {
                wifiConfiguration.allowedKeyManagement.set(0);
                wifiConfiguration.allowedAuthAlgorithms.set(0);
                wifiConfiguration.allowedAuthAlgorithms.set(1);
                String[] strArr = wifiConfiguration.wepKeys;
                if (!str2.matches("[0-9A-Fa-f]{10}|[0-9A-Fa-f]{26}")) {
                    str2 = "\"" + str2 + "\"";
                }
                strArr[0] = str2;
                wifiConfiguration.wepTxKeyIndex = 0;
            } else {
                wifiConfiguration.preSharedKey = "\"" + str2 + "\"";
            }
            int addNetwork = wifi.addNetwork(wifiConfiguration);
            if (addNetwork == -1) {
                WifiConfiguration configured = configured(wifi, str);
                if (configured == null) {
                    return openSettings("android.settings.WIFI_SETTINGS");
                }
                addNetwork = configured.networkId;
            }
            wifi.disconnect();
            boolean enableNetwork = wifi.enableNetwork(addNetwork, true);
            wifi.reconnect();
            if (!enableNetwork) {
                return "no";
            }
            return "ok";
        } catch (Exception unused) {
            return openSettings("android.settings.WIFI_SETTINGS");
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public String wifiForget(String str) {
        WifiConfiguration configured;
        WifiManager wifi = wifi();
        if (wifi == null || str == null) {
            return "no";
        }
        if (Build.VERSION.SDK_INT < 29 && (configured = configured(wifi, str)) != null) {
            try {
                if (wifi.removeNetwork(configured.networkId)) {
                    wifi.saveConfiguration();
                    return "ok";
                }
            } catch (Exception unused) {
            }
        }
        return openSettings(Build.VERSION.SDK_INT >= 29 ? "android.settings.panel.action.WIFI" : "android.settings.WIFI_SETTINGS");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean wifiConnected() {
        return wifiUp();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$tellPageWifi$6() {
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("window.gbRealWifi && window.gbRealWifi(" + wifiConnected() + ")", null);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void tellPageWifi() {
        runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda7
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.lambda$tellPageWifi$6();
            }
        });
    }

    private void watchWifi() {
        ConnectivityManager connectivityManager = (ConnectivityManager) getSystemService("connectivity");
        if (connectivityManager == null) {
            return;
        }
        if (Build.VERSION.SDK_INT < 21) { watchNetworksKitKat(); return; }
        this.wifiCallback = new ConnectivityManager.NetworkCallback() { // from class: net.gingerbread.launcher.MainActivity.8
            @Override // android.net.ConnectivityManager.NetworkCallback
            public void onAvailable(Network network) {
                MainActivity.this.wifiNetworks.add(network);
                MainActivity.this.tellPageWifi();
            }

            @Override // android.net.ConnectivityManager.NetworkCallback
            public void onLost(Network network) {
                MainActivity.this.wifiNetworks.remove(network);
                MainActivity.this.tellPageWifi();
            }
        };
        try {
            connectivityManager.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(1).build(), this.wifiCallback);
        } catch (RuntimeException unused) {
            this.wifiCallback = null;
        }
        for (Network network : connectivityManager.getAllNetworks()) {
            NetworkCapabilities networkCapabilities = connectivityManager.getNetworkCapabilities(network);
            if (networkCapabilities != null && networkCapabilities.hasTransport(1)) {
                this.wifiNetworks.add(network);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void handleCameraRequest(PermissionRequest permissionRequest) {
        boolean z = false;
        for (String str : permissionRequest.getResources()) {
            if ("android.webkit.resource.VIDEO_CAPTURE".equals(str)) {
                z = true;
            }
        }
        if (!z) {
            permissionRequest.deny();
            return;
        }
        if (Compat.granted(this, "android.permission.CAMERA")) {
            permissionRequest.grant(new String[]{"android.webkit.resource.VIDEO_CAPTURE"});
            return;
        }
        PermissionRequest permissionRequest2 = this.pendingCamera;
        if (permissionRequest2 != null) {
            permissionRequest2.deny();
        }
        this.pendingCamera = permissionRequest;
        Compat.request(this, new String[]{"android.permission.CAMERA"}, 7);
    }

    boolean isDefaultDialer() {
        if (!Compat.telecom()) return false;
        TelecomManager telecomManager = (TelecomManager) getSystemService("telecom");
        return telecomManager != null && getPackageName().equals(telecomManager.getDefaultDialerPackage());
    }

    boolean isDefaultHome() {
        ResolveInfo resolveActivity = getPackageManager().resolveActivity(new Intent("android.intent.action.MAIN").addCategory("android.intent.category.HOME"), 65536);
        return (resolveActivity == null || resolveActivity.activityInfo == null || !getPackageName().equals(resolveActivity.activityInfo.packageName)) ? false : true;
    }

    void askDefaultHome() {
        RoleManager roleManager;
        try {
            if (Build.VERSION.SDK_INT >= 29 && (roleManager = (RoleManager) getSystemService(RoleManager.class)) != null && roleManager.isRoleAvailable("android.app.role.HOME")) {
                startActivityForResult(roleManager.createRequestRoleIntent("android.app.role.HOME"), 14);
                return;
            }
            Intent intent = new Intent("android.settings.HOME_SETTINGS");
            if (intent.resolveActivity(getPackageManager()) == null) {
                intent = new Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS");
            }
            startActivity(intent.addFlags(268435456));
        } catch (Exception unused) {
        }
    }

    private void offerDefaults() {
        if (this.askedHome || isDefaultHome()) {
            offerDefaultDialer();
        } else {
            this.askedHome = true;
            askDefaultHome();
        }
    }

    private void offerDefaultDialer() {
        if (this.askedDialer || isDefaultDialer()) {
            return;
        }
        this.askedDialer = true;
        askDefaultDialer(false);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean askDefaultDialer(boolean z) {
        Intent putExtra;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager roleManager = (RoleManager) getSystemService(RoleManager.class);
                putExtra = (roleManager == null || !roleManager.isRoleAvailable("android.app.role.DIALER")) ? null : roleManager.createRequestRoleIntent("android.app.role.DIALER");
            } else {
                putExtra = new Intent("android.telecom.action.CHANGE_DEFAULT_DIALER").putExtra("android.telecom.extra.CHANGE_DEFAULT_DIALER_PACKAGE_NAME", getPackageName());
            }
            if (putExtra != null && putExtra.resolveActivity(getPackageManager()) != null) {
                startActivityForResult(putExtra, 13);
                return true;
            }
        } catch (Exception unused) {
        }
        if (!z) {
            return false;
        }
        openDefaultAppsSettings();
        return false;
    }

    private void openDefaultAppsSettings() {
        try {
            try {
                Toast.makeText(this, "Choose Gingerbread Launcher as the Phone app", 1).show();
                startActivity(new Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS").addFlags(268435456));
            } catch (Exception unused) {
                startActivity(new Intent("android.settings.SETTINGS").addFlags(268435456));
            }
        } catch (Exception unused2) {
        }
    }

    @Override // android.app.Activity
    protected void onActivityResult(int i, int i2, Intent intent) {
        ArrayList<String> stringArrayListExtra;
        super.onActivityResult(i, i2, intent);
        if (i == 17) {
            String str = (i2 != -1 || intent == null || (stringArrayListExtra = intent.getStringArrayListExtra("android.speech.extra.RESULTS")) == null || stringArrayListExtra.isEmpty()) ? "" : stringArrayListExtra.get(0);
            if (this.web == null || str.isEmpty()) {
                return;
            }
            this.web.evaluateJavascript("window.apkHeard && window.apkHeard(" + JSONObject.quote(str) + ")", null);
            return;
        }
        if (i != 13) {
            return;
        }
        if (!isDefaultDialer() && this.dialerAskExplicit) {
            openDefaultAppsSettings();
        }
        this.dialerAskExplicit = false;
        String str2 = this.callAfterDialerAsk;
        this.callAfterDialerAsk = null;
        if (str2 != null) {
            placeCall(str2);
        }
    }

    private void watchCallShown(final String str) {
        if (this.shownCalls.contains(str) || !this.fallbackScheduled.add(str)) {
            return;
        }
        this.keys.postDelayed(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda18
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.lambda$watchCallShown$7(str);
            }
        }, 3000L);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$watchCallShown$7(String str) {
        String str2 = this.callStates.get(str);
        if (this.shownCalls.contains(str) || str2 == null || "disconnected".equals(str2) || "disconnecting".equals(str2)) {
            return;
        }
        lambda$showFallbackCall$8(str);
    }

    /* JADX INFO: Access modifiers changed from: private */
    /* renamed from: showFallbackCall, reason: merged with bridge method [inline-methods] */
    public void lambda$showFallbackCall$8(final String str) {
        AlertDialog remove = this.fallbackDialogs.remove(str);
        if (remove != null) {
            remove.dismiss();
        }
        String str2 = this.callStates.get(str);
        String str3 = this.callNumbers.get(str);
        boolean equals = "ringing".equals(str2);
        AlertDialog.Builder title = new AlertDialog.Builder(this, 1).setTitle(equals ? "Incoming call" : "Call");
        if (str3 == null) {
            str3 = "";
        }
        AlertDialog.Builder cancelable = title.setMessage(str3).setCancelable(false);
        if (equals) {
            cancelable.setPositiveButton("Answer", new DialogInterface.OnClickListener() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda10
                @Override // android.content.DialogInterface.OnClickListener
                public final void onClick(DialogInterface dialogInterface, int i) {
                    MainActivity.this.lambda$showFallbackCall$9(str, dialogInterface, i);
                }
            });
            cancelable.setNegativeButton("Decline", new DialogInterface.OnClickListener() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda11
                @Override // android.content.DialogInterface.OnClickListener
                public final void onClick(DialogInterface dialogInterface, int i) {
                    MainActivity.this.lambda$showFallbackCall$10(str, dialogInterface, i);
                }
            });
        } else {
            cancelable.setNegativeButton("End call", new DialogInterface.OnClickListener() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda12
                @Override // android.content.DialogInterface.OnClickListener
                public final void onClick(DialogInterface dialogInterface, int i) {
                    MainActivity.this.lambda$showFallbackCall$11(str, dialogInterface, i);
                }
            });
        }
        try {
            this.fallbackDialogs.put(str, cancelable.show());
        } catch (Exception unused) {
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$showFallbackCall$9(final String str, DialogInterface dialogInterface, int i) {
        if (Compat.telecom()) CallService.act(str, "answer", "");
        this.fallbackDialogs.remove(str);
        if (this.shownCalls.contains(str)) {
            return;
        }
        this.keys.postDelayed(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda17
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.lambda$showFallbackCall$8(str);
            }
        }, 500L);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$showFallbackCall$10(String str, DialogInterface dialogInterface, int i) {
        if (Compat.telecom()) CallService.act(str, "reject", "");
        this.fallbackDialogs.remove(str);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$showFallbackCall$11(String str, DialogInterface dialogInterface, int i) {
        if (Compat.telecom()) CallService.act(str, "hangup", "");
        this.fallbackDialogs.remove(str);
    }

    // A call's state from CallService: to the page, plus the lock-screen and proximity handling around calls.
    public void onCallReport(String json, boolean anyLive) {
        if (web != null) web.evaluateJavascript("window.gbRealCall && window.gbRealCall(" + json + ")", null);
        try {
            JSONObject o = new JSONObject(json);
            String id = o.optString("id"), st = o.optString("state");
            callStates.put(id, st);
            if (o.has("number")) callNumbers.put(id, o.optString("number"));
            if ("disconnected".equals(st) || "disconnecting".equals(st)) {
                android.app.AlertDialog dialog = fallbackDialogs.remove(id);
                if (dialog != null) dialog.dismiss();
                shownCalls.remove(id); fallbackScheduled.remove(id);
            } else {
                // A fallback dialog follows the call: Answer / Decline while ringing, End once it is answered.
                if (fallbackDialogs.containsKey(id) && !"ringing".equals(st)) lambda$showFallbackCall$8(id);
                watchCallShown(id);
            }
        } catch (Exception ignored) { }
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(anyLive); setTurnScreenOn(anyLive); }
        else if (anyLive) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        updateProximity();
    }

    private void updateProximity() {
        boolean onEarpiece = Compat.telecom() && CallService.onEarpiece();
        try {
            if (this.proximityLock == null) {
                PowerManager powerManager = (PowerManager) getSystemService("power");
                if (powerManager != null && powerManager.isWakeLockLevelSupported(32)) {
                    this.proximityLock = powerManager.newWakeLock(32, "gingerbread:incall");
                }
                return;
            }
            if (onEarpiece && !this.proximityLock.isHeld()) {
                this.proximityLock.acquire();
            } else {
                if (onEarpiece || !this.proximityLock.isHeld()) {
                    return;
                }
                this.proximityLock.release();
            }
        } catch (Exception unused) {
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean handleDialIntent(Intent intent) {
        if (intent == null || this.web == null) {
            return false;
        }
        String action = intent.getAction();
        if (!"android.intent.action.DIAL".equals(action) && !"android.intent.action.VIEW".equals(action)) {
            return false;
        }
        Uri data = intent.getData();
        String str = "";
        String schemeSpecificPart = (data == null || !"tel".equals(data.getScheme())) ? "" : data.getSchemeSpecificPart();
        JSONObject jSONObject = new JSONObject();
        if (schemeSpecificPart != null) {
            str = schemeSpecificPart;
        }
        try {
            jSONObject.put("number", str);
        } catch (Exception unused) {
        }
        this.web.evaluateJavascript("window.gbOpenDialer && window.gbOpenDialer(" + jSONObject + ".number)", null);
        intent.setAction("android.intent.action.MAIN");
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void placeCall(String str) {
        String replaceAll = str != null ? str.replaceAll("[^0-9+*#,;]", "") : "";
        if (replaceAll.isEmpty()) {
            return;
        }
        Uri fromParts = Uri.fromParts("tel", replaceAll, null);
        if (Compat.granted(this, "android.permission.CALL_PHONE")) {
            if (!isDefaultDialer() && !this.askedDialerForCall) {
                this.askedDialerForCall = true;
                this.askedDialer = true;
                this.callAfterDialerAsk = replaceAll;
                if (askDefaultDialer(false)) {
                    return;
                } else {
                    this.callAfterDialerAsk = null;
                }
            }
            if (isDefaultDialer()) {
                try {
                    ((TelecomManager) getSystemService("telecom")).placeCall(fromParts, new Bundle());
                    return;
                } catch (Exception unused) {
                }
            }
            startSafely(new Intent("android.intent.action.CALL", fromParts));
            return;
        }
        this.pendingCall = replaceAll;
        Compat.request(this, new String[]{"android.permission.CALL_PHONE"}, 9);
    }

    @Override // android.app.Activity
    public void onRequestPermissionsResult(int i, String[] strArr, int[] iArr) {
        PermissionRequest permissionRequest;
        super.onRequestPermissionsResult(i, strArr, iArr);
        if (i == 23) {
            tellPageInbox();
            return;
        }
        if (i == 19) {
            String str = this.pendingVoiceLanguage;
            this.pendingVoiceLanguage = null;
            if (iArr.length <= 0 || iArr[0] != 0) {
                voiceEnded();
                return;
            } else {
                startRecognizer(str);
                return;
            }
        }
        if (i == 21) {
            boolean z = iArr.length > 0 && iArr[0] == 0;
            GeolocationPermissions.Callback callback = this.pendingGeo;
            if (callback != null) {
                callback.invoke(this.pendingGeoOrigin, z, false);
            }
            this.pendingGeo = null;
            this.pendingGeoOrigin = null;
            return;
        }
        if (i == 11) {
            if (iArr.length > 0 && iArr[0] == 0) {
                wifiScan();
            }
            tellPageWifiList();
            return;
        }
        if (i != 9) {
            if (i != 7 || (permissionRequest = this.pendingCamera) == null) {
                return;
            }
            if (iArr.length > 0 && iArr[0] == 0) {
                permissionRequest.grant(new String[]{"android.webkit.resource.VIDEO_CAPTURE"});
            } else {
                permissionRequest.deny();
                Toast.makeText(this, "Camera permission is needed for the live camera", 1).show();
            }
            this.pendingCamera = null;
            return;
        }
        String str2 = this.pendingCall;
        this.pendingCall = null;
        if (str2 == null) {
            return;
        }
        Uri fromParts = Uri.fromParts("tel", str2, null);
        if (iArr.length > 0 && iArr[0] == 0) {
            placeCall(str2);
        } else {
            if (isDefaultDialer()) {
                return;
            }
            startSafely(new Intent("android.intent.action.DIAL", fromParts));
        }
    }

    @Override // android.app.Activity
    protected void onPause() {
        GBPeek.off(this);
        this.keys.removeCallbacks(this.trafficCheck);
        SpeechRecognizer speechRecognizer = this.recognizer;
        if (speechRecognizer != null) {
            speechRecognizer.cancel();
        }
        WebView webView = this.realWeb;
        if (webView != null) {
            webView.onPause();
        }
        WebView webView2 = this.web;
        if (webView2 != null) {
            webView2.evaluateJavascript("window.gbOnPause && window.gbOnPause()", null);
        }
        super.onPause();
    }

    @Override // android.app.Activity
    protected void onResume() {
        super.onResume();
        GBPeek.on(this);
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("window.gbOnResume && window.gbOnResume()", null);
        }
        WebView webView2 = this.realWeb;
        if (webView2 != null) {
            webView2.onResume();
        }
        offerDefaults();
        offerNotificationAccess();
        NotifyService notifyService = NotifyService.current;
        if (notifyService != null && NotifyService.sink != null) {
            NotifyService.sink.notes(notifyService.json());
        }
        tellPageWifi();
        tellPagePhone();
        this.lastMobileBytes = -1L;
        this.keys.removeCallbacks(this.trafficCheck);
        this.keys.post(this.trafficCheck);
        WebView webView3 = this.web;
        if (webView3 != null) {
            webView3.evaluateJavascript("window.gbRealAlarm && window.gbRealAlarm(" + alarmSet() + ")", null);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean savePicture(byte[] bArr) {
        String str = "IMG_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".jpg";
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver contentResolver = getContentResolver();
                ContentValues contentValues = new ContentValues();
                contentValues.put("_display_name", str);
                contentValues.put("mime_type", "image/jpeg");
                contentValues.put("relative_path", Environment.DIRECTORY_PICTURES + "/Gingerbread");
                contentValues.put("is_pending", (Integer) 1);
                Uri insert = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues);
                if (insert == null) {
                    return false;
                }
                OutputStream openOutputStream = contentResolver.openOutputStream(insert);
                if (openOutputStream == null) {
                    if (openOutputStream != null) {
                        openOutputStream.close();
                    }
                    return false;
                }
                try {
                    openOutputStream.write(bArr);
                    if (openOutputStream != null) {
                        openOutputStream.close();
                    }
                    contentValues.clear();
                    contentValues.put("is_pending", (Integer) 0);
                    contentResolver.update(insert, contentValues, null, null);
                    return true;
                } finally {
                }
            }
            if (!Compat.granted(this, "android.permission.WRITE_EXTERNAL_STORAGE")) {
                runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda0
                    @Override // java.lang.Runnable
                    public final void run() {
                        MainActivity.this.lambda$savePicture$12();
                    }
                });
                return false;
            }
            File file = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Gingerbread");
            if (!file.exists() && !file.mkdirs()) {
                return false;
            }
            File file2 = new File(file, str);
            FileOutputStream fileOutputStream = new FileOutputStream(file2);
            try {
                fileOutputStream.write(bArr);
                fileOutputStream.close();
                sendBroadcast(new Intent("android.intent.action.MEDIA_SCANNER_SCAN_FILE", Uri.fromFile(file2)));
                return true;
            } finally {
            }
        } catch (Exception unused) {
            return false;
        }
        return false;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$savePicture$12() {
        Compat.request(this, new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, 8);
    }

    private void hideStatusBar() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(true);
            WindowInsetsController insetsController = getWindow().getInsetsController();
            if (insetsController != null) {
                insetsController.hide(WindowInsets.Type.statusBars());
                insetsController.setSystemBarsBehavior(2);
                return;
            }
            return;
        }
        getWindow().getDecorView().setSystemUiVisibility(4100);
    }

    @Override // android.app.Activity, android.view.Window.Callback
    public void onWindowFocusChanged(boolean z) {
        super.onWindowFocusChanged(z);
        if (z) {
            hideStatusBar();
        }
    }

    @Override // android.app.Activity
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra("gb_recents", false)) {
            WebView webView = this.web;
            if (webView != null) {
                webView.evaluateJavascript("window.apkRecents&&window.apkRecents()", null);
                return;
            }
            return;
        }
        if (intent.getBooleanExtra("gb_power", false)) {
            WebView webView2 = this.web;
            if (webView2 != null) {
                webView2.evaluateJavascript("window.apkPowerMenu&&window.apkPowerMenu()", null);
                return;
            }
            return;
        }
        if (intent.getBooleanExtra("gb_shade", false)) {
            WebView webView3 = this.web;
            if (webView3 != null) {
                webView3.evaluateJavascript("window.apkShade&&window.apkShade()", null);
                return;
            }
            return;
        }
        if (intent.getBooleanExtra(EXTRA_CALL, false)) {
            if (Compat.telecom()) CallService.reportAll();
        } else {
            if (handleDialIntent(intent)) {
                return;
            }
            pressKey(".touch-home");
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$new$13() {
        this.backWaiting = false;
        pressKey(".touch-back");
    }

    private void openRecents() {
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("(function(){if(window.gbxRecents){window.gbxRecents();return;}var s=document.querySelector('#screen');if(!s)return;var b=document.createElement('button');b.hidden=true;b.dataset.action='recent';s.appendChild(b);b.click();b.remove();})()", null);
        }
    }

    private void backTapped() {
        if (this.backWaiting) {
            this.keys.removeCallbacks(this.singleBack);
            this.backWaiting = false;
            openRecents();
        } else {
            this.backWaiting = true;
            this.keys.postDelayed(this.singleBack, DOUBLE_BACK_MS);
        }
    }

    private void pressKey(String str) {
        String replace = str.replace(".touch-", "");
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("(function(){if('" + replace + "'==='back'&&window.apkKeyboardBack&&window.apkKeyboardBack())return;if(window.launcherKey&&window.launcherKey('" + replace + "'))return;var k=document.querySelector('" + str + "');if(k&&!k.disabled)k.click();})()", null);
        }
    }

    @Override // android.app.Activity, android.view.Window.Callback
    public boolean dispatchKeyEvent(KeyEvent keyEvent) {
        String str;
        int i;
        int keyCode = keyEvent.getKeyCode();
        if (keyCode != 24 && keyCode != 25) {
            if (keyCode == 4 || keyCode == 82) {
                return keyEvent.dispatch(this, getWindow().getDecorView().getKeyDispatcherState(), this);
            }
            return super.dispatchKeyEvent(keyEvent);
        }
        if (keyEvent.getAction() != 0) {
            return true;
        }
        if (keyCode == 24) {
            str = "#volume-up";
            i = 1;
        } else {
            str = "#volume-down";
            i = -1;
        }
        pressKey(str);
        try {
            ((AudioManager) getSystemService("audio")).adjustStreamVolume(2, i, 0);
            return true;
        } catch (Exception unused) {
            return true;
        }
    }

    @Override // android.app.Activity, android.view.KeyEvent.Callback
    public boolean onKeyDown(int i, KeyEvent keyEvent) {
        if (i != 4) {
            if (i == 82) {
                return true;
            }
            return super.onKeyDown(i, keyEvent);
        }
        if (keyEvent.getRepeatCount() == 0) {
            this.backHeld = false;
            keyEvent.startTracking();
        }
        return true;
    }

    @Override // android.app.Activity, android.view.KeyEvent.Callback
    public boolean onKeyLongPress(int i, KeyEvent keyEvent) {
        if (i == 4) {
            this.backHeld = true;
            pressKey(".touch-menu");
            WebView webView = this.web;
            if (webView != null) {
                webView.performHapticFeedback(0);
            }
            return true;
        }
        return super.onKeyLongPress(i, keyEvent);
    }

    @Override // android.app.Activity, android.view.KeyEvent.Callback
    public boolean onKeyUp(int i, KeyEvent keyEvent) {
        if (i != 4) {
            if (i == 82) {
                pressKey(".touch-menu");
                return true;
            }
            return super.onKeyUp(i, keyEvent);
        }
        if (!this.backHeld && !keyEvent.isCanceled()) {
            backTapped();
        }
        this.backHeld = false;
        return true;
    }

    @Override // android.app.Activity
    public void onBackPressed() {
        backTapped();
    }

    @Override // android.app.Activity
    protected void onSaveInstanceState(Bundle bundle) {
        super.onSaveInstanceState(bundle);
        WebView webView = this.web;
        if (webView != null) {
            webView.saveState(bundle);
        }
    }

    @Override // android.app.Activity
    protected void onDestroy() {
        ConnectivityManager connectivityManager;
        ConnectivityManager connectivityManager2;
        TelephonyManager telephonyManager;
        if (Compat.telecom() && CallService.sink != null) {
            CallService.sink = null;
        }
        NotifyService.sink = null;
        NotifyService.inboxChanged = null;
        SpeechRecognizer speechRecognizer = this.recognizer;
        if (speechRecognizer != null) {
            speechRecognizer.destroy();
            this.recognizer = null;
        }
        WebView webView = this.realWeb;
        if (webView != null) {
            webView.destroy();
            this.realWeb = null;
        }
        PowerManager.WakeLock wakeLock = this.proximityLock;
        if (wakeLock != null && wakeLock.isHeld()) {
            this.proximityLock.release();
        }
        BroadcastReceiver broadcastReceiver = this.packageReceiver;
        if (broadcastReceiver != null) {
            unregisterReceiver(broadcastReceiver);
        }
        BroadcastReceiver broadcastReceiver2 = this.statusReceiver;
        if (broadcastReceiver2 != null) {
            unregisterReceiver(broadcastReceiver2);
        }
        if (this.signalListener != null && (telephonyManager = (TelephonyManager) getSystemService("phone")) != null) {
            telephonyManager.listen(this.signalListener, 0);
        }
        if (this.cellCallback != null && (connectivityManager2 = (ConnectivityManager) getSystemService("connectivity")) != null) {
            try {
                connectivityManager2.unregisterNetworkCallback(this.cellCallback);
            } catch (RuntimeException unused) {
            }
        }
        if (this.wifiCallback != null && (connectivityManager = (ConnectivityManager) getSystemService("connectivity")) != null) {
            try {
                connectivityManager.unregisterNetworkCallback(this.wifiCallback);
            } catch (RuntimeException unused2) {
            }
        }
        if (this.legacyNetReceiver != null) {
            try { unregisterReceiver(this.legacyNetReceiver); } catch (RuntimeException ignored) { }
            this.legacyNetReceiver = null;
        }
        WebView webView2 = this.web;
        if (webView2 != null) {
            webView2.destroy();
        }
        super.onDestroy();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void ensureRealWeb() {
        if (this.realWeb != null) {
            return;
        }
        WebView webView = new WebView(this);
        this.realWeb = webView;
        webView.setBackgroundColor(-1);
        WebSettings settings = this.realWeb.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setGeolocationEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        if (Build.VERSION.SDK_INT >= 21) CookieManager.getInstance().setAcceptThirdPartyCookies(this.realWeb, true);
        this.realWeb.setWebViewClient(new WebViewClient() { // from class: net.gingerbread.launcher.MainActivity.9
            /* JADX WARN: Unreachable blocks removed: 2, instructions: 3 */
            @Override // android.webkit.WebViewClient
            public boolean shouldOverrideUrlLoading(WebView webView2, WebResourceRequest webResourceRequest) {
                Uri url = webResourceRequest.getUrl();
                String lowerCase = url.getScheme() == null ? "" : url.getScheme().toLowerCase(Locale.ROOT);
                if (lowerCase.equals(ProxyConfig.MATCH_HTTP) || lowerCase.equals(ProxyConfig.MATCH_HTTPS)) {
                    return false;
                }
                if (lowerCase.equals("intent")) {
                    try {
                        Intent parseUri = Intent.parseUri(url.toString(), 1);
                        parseUri.addCategory("android.intent.category.BROWSABLE");
                        parseUri.setComponent(null);
                        parseUri.setSelector(null);
                        parseUri.resolveActivity(MainActivity.this.getPackageManager());
                        String stringExtra = parseUri.getStringExtra("browser_fallback_url");
                        if (stringExtra != null && stringExtra.startsWith(ProxyConfig.MATCH_HTTP)) {
                            webView2.loadUrl(stringExtra);
                        }
                    } catch (Exception unused) {
                    }
                    return true;
                }
                String uri = url.toString();
                if (uri.startsWith("geo:") || uri.startsWith("google.") || uri.startsWith("comgooglemaps")) {
                    return true;
                }
                MainActivity.this.startSafely(new Intent("android.intent.action.VIEW", url));
                return true;
            }

            @Override // android.webkit.WebViewClient
            public void onPageStarted(WebView webView2, String str, Bitmap bitmap) {
                MainActivity.this.realProgress = 10;
                MainActivity.this.tellPageWeb();
            }

            @Override // android.webkit.WebViewClient
            public void onPageFinished(WebView webView2, String str) {
                MainActivity.this.realProgress = 100;
                MainActivity.this.tellPageWeb();
            }

            @Override // android.webkit.WebViewClient
            public void doUpdateVisitedHistory(WebView webView2, String str, boolean z) {
                MainActivity.this.tellPageWeb();
            }
        });
        this.realWeb.setWebChromeClient(new WebChromeClient() { // from class: net.gingerbread.launcher.MainActivity.10
            @Override // android.webkit.WebChromeClient
            public void onProgressChanged(WebView webView2, int i) {
                MainActivity.this.realProgress = i;
                MainActivity.this.tellPageWeb();
            }

            @Override // android.webkit.WebChromeClient
            public void onReceivedTitle(WebView webView2, String str) {
                MainActivity.this.tellPageWeb();
            }

            @Override // android.webkit.WebChromeClient
            public void onGeolocationPermissionsShowPrompt(String str, GeolocationPermissions.Callback callback) {
                if (Compat.granted(MainActivity.this, "android.permission.ACCESS_FINE_LOCATION") || Compat.granted(MainActivity.this, "android.permission.ACCESS_COARSE_LOCATION")) {
                    callback.invoke(str, true, false);
                    return;
                }
                MainActivity.this.pendingGeo = callback;
                MainActivity.this.pendingGeoOrigin = str;
                Compat.request(MainActivity.this, new String[]{"android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION"}, 21);
            }
        });
        this.realWeb.setDownloadListener(new DownloadListener() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda1
            @Override // android.webkit.DownloadListener
            public final void onDownloadStart(String str, String str2, String str3, String str4, long j) {
                MainActivity.this.lambda$ensureRealWeb$14(str, str2, str3, str4, j);
            }
        });
        this.realWeb.setVisibility(4);
        this.stage.addView(this.realWeb, new FrameLayout.LayoutParams(1, 1));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$ensureRealWeb$14(String str, String str2, String str3, String str4, long j) {
        startSafely(new Intent("android.intent.action.VIEW", Uri.parse(str)));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void tellPageWeb() {
        WebView webView = this.realWeb;
        if (webView == null || this.web == null) {
            return;
        }
        this.realBack = webView.canGoBack();
        this.realForward = this.realWeb.canGoForward();
        try {
            String str = "";
            JSONObject put = new JSONObject().put("url", this.realWeb.getUrl() == null ? "" : this.realWeb.getUrl());
            if (this.realWeb.getTitle() != null) {
                str = this.realWeb.getTitle();
            }
            this.web.evaluateJavascript("window.gbRealWebState && window.gbRealWebState(" + put.put("title", str).put(NotificationCompat.CATEGORY_PROGRESS, this.realProgress).put("back", this.realBack).put("forward", this.realForward) + ")", null);
        } catch (Exception unused) {
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void placeRealWeb(double d, double d2, double d3, double d4, boolean z) {
        if (this.realWeb == null) {
            return;
        }
        double d5 = getResources().getDisplayMetrics().density;
        FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(Math.max(1, (int) Math.round(d3 * d5)), Math.max(1, (int) Math.round(d4 * d5)));
        layoutParams.leftMargin = (int) Math.round(d * d5);
        layoutParams.topMargin = (int) Math.round(d2 * d5);
        this.realWeb.setLayoutParams(layoutParams);
        this.realWeb.setVisibility(z ? 0 : 4);
        if (z || !this.realWeb.hasFocus()) {
            return;
        }
        this.web.requestFocus();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$tellPageInbox$15() {
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("window.gbRealInboxChanged && window.gbRealInboxChanged()", null);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void tellPageInbox() {
        runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$$ExternalSyntheticLambda5
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.lambda$tellPageInbox$15();
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public String smsJson() {
        if (!Compat.granted(this, "android.permission.READ_SMS")) {
            return "[]";
        }
        JSONArray jSONArray = new JSONArray();
        HashMap hashMap = new HashMap();
        int i = 1;
        boolean z = Compat.granted(this, "android.permission.READ_CONTACTS");
        try {
            Cursor query = getContentResolver().query(Telephony.Sms.CONTENT_URI, new String[]{"_id", "address", "body", "date", "type", "read"}, "type IN (1,2)", null, "date DESC");
            while (query != null) {
                try {
                    if (!query.moveToNext() || jSONArray.length() >= 400) {
                        break;
                    }
                    String str = "";
                    String string = query.getString(i) == null ? "" : query.getString(i);
                    String str2 = (String) hashMap.get(string);
                    if (str2 == null) {
                        str2 = z ? contactName(string) : "";
                        hashMap.put(string, str2);
                    }
                    HashMap hashMap2 = hashMap;
                    boolean z2 = z;
                    JSONObject put = new JSONObject().put("id", query.getLong(0)).put("address", string).put("name", str2);
                    if (query.getString(2) != null) {
                        str = query.getString(2);
                    }
                    jSONArray.put(put.put("body", str).put("date", query.getLong(3)).put("type", query.getInt(4)).put("read", query.getInt(5) == 1));
                    i = 1;
                    hashMap = hashMap2;
                    z = z2;
                } finally {
                }
            }
            if (query != null) {
                query.close();
            }
        } catch (Exception unused) {
        }
        return jSONArray.toString();
    }

    private String contactName(String str) {
        if (str.isEmpty()) {
            return "";
        }
        try {
            Cursor query = getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(str)), new String[]{"display_name"}, null, null, null);
            if (query != null) {
                try {
                    if (query.moveToFirst()) {
                        String string = query.getString(0) == null ? "" : query.getString(0);
                        if (query != null) {
                            query.close();
                        }
                        return string;
                    }
                } finally {
                }
            }
            if (query != null) {
                query.close();
            }
        } catch (Exception unused) {
        }
        return "";
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void startRecognizer(String str) {
        if (!Compat.granted(this, "android.permission.RECORD_AUDIO")) {
            if (str == null) {
                str = "";
            }
            this.pendingVoiceLanguage = str;
            Compat.request(this, new String[]{"android.permission.RECORD_AUDIO"}, 19);
            return;
        }
        try {
            SpeechRecognizer speechRecognizer = this.recognizer;
            if (speechRecognizer == null) {
                SpeechRecognizer createSpeechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
                this.recognizer = createSpeechRecognizer;
                createSpeechRecognizer.setRecognitionListener(new RecognitionListener() { // from class: net.gingerbread.launcher.MainActivity.11
                    private long lastLevel;

                    @Override // android.speech.RecognitionListener
                    public void onBufferReceived(byte[] bArr) {
                    }

                    @Override // android.speech.RecognitionListener
                    public void onEvent(int i, Bundle bundle) {
                    }

                    @Override // android.speech.RecognitionListener
                    public void onPartialResults(Bundle bundle) {
                    }

                    @Override // android.speech.RecognitionListener
                    public void onReadyForSpeech(Bundle bundle) {
                        MainActivity.this.voiceState("listening");
                    }

                    @Override // android.speech.RecognitionListener
                    public void onBeginningOfSpeech() {
                        MainActivity.this.voiceState("speech");
                    }

                    @Override // android.speech.RecognitionListener
                    public void onRmsChanged(float f) {
                        long uptimeMillis = SystemClock.uptimeMillis();
                        if (uptimeMillis - this.lastLevel < 90 || MainActivity.this.web == null) {
                            return;
                        }
                        this.lastLevel = uptimeMillis;
                        MainActivity.this.web.evaluateJavascript("window.apkVoiceLevel && window.apkVoiceLevel(" + Math.max(0.0f, Math.min(1.0f, (f + 2.0f) / 12.0f)) + ")", null);
                    }

                    @Override // android.speech.RecognitionListener
                    public void onEndOfSpeech() {
                        MainActivity.this.voiceState("working");
                    }

                    @Override // android.speech.RecognitionListener
                    public void onError(int i) {
                        MainActivity.this.voiceEnded();
                    }

                    @Override // android.speech.RecognitionListener
                    public void onResults(Bundle bundle) {
                        ArrayList<String> stringArrayList = bundle.getStringArrayList("results_recognition");
                        String str2 = (stringArrayList == null || stringArrayList.isEmpty()) ? "" : stringArrayList.get(0);
                        if (MainActivity.this.web == null || str2.isEmpty()) {
                            MainActivity.this.voiceEnded();
                        } else {
                            MainActivity.this.web.evaluateJavascript("window.apkHeard && window.apkHeard(" + JSONObject.quote(str2) + ")", null);
                        }
                    }
                });
            } else {
                speechRecognizer.cancel();
            }
            Intent putExtra = new Intent("android.speech.action.RECOGNIZE_SPEECH").putExtra("android.speech.extra.LANGUAGE_MODEL", "web_search").putExtra("android.speech.extra.MAX_RESULTS", 1).putExtra("calling_package", getPackageName());
            if (str != null && !str.isEmpty()) {
                putExtra.putExtra("android.speech.extra.LANGUAGE", str);
            }
            this.recognizer.startListening(putExtra);
        } catch (Exception unused) {
            voiceEnded();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void voiceState(String str) {
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("window.apkVoiceState && window.apkVoiceState(" + JSONObject.quote(str) + ")", null);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void voiceEnded() {
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("window.apkVoiceEnded && window.apkVoiceEnded()", null);
        }
    }

    /* JADX WARN: Unreachable blocks removed: 9, instructions: 31 */
    private void offerNotificationAccess() {
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$offerNotificationAccess$16(DialogInterface dialogInterface, int i) {
        startSafely(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void startSafely(Intent intent) {
        intent.addFlags(268435456);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unused) {
            Toast.makeText(this, "App not found", 0).show();
        }
    }

    static String iconFile(String str) {
        return str.replace("/", "__") + ".png";
    }

    /* JADX INFO: Access modifiers changed from: private */
    public Drawable appIcon(String str) {
        if (!str.contains("/")) {
            str = str.replaceFirst("__", "/");
        }
        ComponentName unflattenFromString = ComponentName.unflattenFromString(str);
        if (unflattenFromString == null) {
            return null;
        }
        try {
            try {
                return getPackageManager().getActivityIcon(unflattenFromString);
            } catch (Exception unused) {
                return getPackageManager().getApplicationIcon(unflattenFromString.getPackageName());
            }
        } catch (Exception unused2) {
            return null;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static byte[] iconPng(Drawable drawable) {
        Bitmap createBitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(createBitmap);
        drawable.setBounds(0, 0, ICON_PX, ICON_PX);
        drawable.draw(canvas);
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        createBitmap.compress(Bitmap.CompressFormat.PNG, 100, byteArrayOutputStream);
        createBitmap.recycle();
        return byteArrayOutputStream.toByteArray();
    }

    /* JADX INFO: Access modifiers changed from: private */
    /** A 200 response; Android 4.4 has no constructor with status and headers. */
    static WebResourceResponse response(String mime, String encoding, Map<String, String> headers, java.io.InputStream data) {
        if (Build.VERSION.SDK_INT >= 21) return new WebResourceResponse(mime, encoding, 200, "OK", headers, data);
        return new WebResourceResponse(mime, encoding, data);
    }

    /* renamed from: appIconResponse, reason: merged with bridge method [inline-methods] */
    public WebResourceResponse lambda$onCreate$0(String str) {
        Drawable appIcon;
        try {
            String decode = Uri.decode(str);
            if (!decode.endsWith(".png") || (appIcon = appIcon(decode.substring(0, decode.length() - 4))) == null) {
                return null;
            }
            HashMap hashMap = new HashMap();
            hashMap.put("Cache-Control", "max-age=86400");
            hashMap.put("Access-Control-Allow-Origin", ProxyConfig.MATCH_ALL_SCHEMES);
            return response("image/png", null, hashMap, new ByteArrayInputStream(iconPng(appIcon)));
        } catch (Exception unused) {
            return null;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public WebResourceResponse launcherPage(String str) {
        try {
            InputStream open = getAssets().open("site/versions/" + str + "/index.html");
            try {
                ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
                byte[] bArr = new byte[16384];
                while (true) {
                    int read = open.read(bArr);
                    if (read <= 0) {
                        break;
                    }
                    byteArrayOutputStream.write(bArr, 0, read);
                }
                String replaceFirst = byteArrayOutputStream.toString("UTF-8").replaceFirst("(?i)<head>", "<head><script src=\"../../launcher-apk.js\"></script>");
                int lastIndexOf = replaceFirst.toLowerCase(Locale.ROOT).lastIndexOf("</body>");
                String sb = (lastIndexOf >= 0 ? new StringBuilder().append(replaceFirst.substring(0, lastIndexOf)).append("<link rel=\"stylesheet\" href=\"../../launcher-mode.css\"><script defer src=\"../../launcher-mode.js\"></script>").append(replaceFirst.substring(lastIndexOf)) : new StringBuilder().append(replaceFirst).append("<link rel=\"stylesheet\" href=\"../../launcher-mode.css\"><script defer src=\"../../launcher-mode.js\"></script>")).toString();
                HashMap hashMap = new HashMap();
                hashMap.put("Cache-Control", "no-cache");
                WebResourceResponse webResourceResponse = response("text/html", "UTF-8", hashMap, new ByteArrayInputStream(sb.getBytes("UTF-8")));
                if (open != null) {
                    open.close();
                }
                return webResourceResponse;
            } finally {
            }
        } catch (Exception unused) {
            return null;
        }
    }

    private static String iconData(Drawable drawable) {
        Bitmap createBitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(createBitmap);
        drawable.setBounds(0, 0, ICON_PX, ICON_PX);
        drawable.draw(canvas);
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        createBitmap.compress(Bitmap.CompressFormat.PNG, 100, byteArrayOutputStream);
        createBitmap.recycle();
        return "data:image/png;base64," + Base64.encodeToString(byteArrayOutputStream.toByteArray(), 2);
    }

    /* JADX INFO: Access modifiers changed from: private */
    class Bridge {
        private Bridge() {
        }

        @JavascriptInterface
        public String apps() {
            PackageManager packageManager = MainActivity.this.getPackageManager();
            List<ResolveInfo> queryIntentActivities = packageManager.queryIntentActivities(new Intent("android.intent.action.MAIN").addCategory("android.intent.category.LAUNCHER"), 0);
            JSONArray jSONArray = new JSONArray();
            for (ResolveInfo resolveInfo : queryIntentActivities) {
                String str = resolveInfo.activityInfo.packageName;
                if (!str.equals(MainActivity.this.getPackageName())) {
                    try {
                        JSONObject jSONObject = new JSONObject();
                        jSONObject.put("id", "real:" + str + "/" + resolveInfo.activityInfo.name);
                        jSONObject.put("label", String.valueOf(resolveInfo.loadLabel(packageManager)));
                        jSONObject.put("file", MainActivity.iconFile(str + "/" + resolveInfo.activityInfo.name));
                        jSONArray.put(jSONObject);
                    } catch (Exception unused) {
                    }
                }
            }
            return jSONArray.toString();
        }

        @JavascriptInterface
        public String version() {
            return MainActivity.this.getSharedPreferences("launcher", 0).getString("version", "2.2");
        }

        @JavascriptInterface
        public void setVersion(String str) {
            if (Arrays.asList(MainActivity.VERSIONS).contains(str)) {
                MainActivity.this.getSharedPreferences("launcher", 0).edit().putString("version", str).apply();
                MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda1
                    @Override // java.lang.Runnable
                    public final void run() {
                        MainActivity.Bridge.this.lambda$setVersion$0();
                    }
                });
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$setVersion$0() {
            if (MainActivity.this.web != null) {
                MainActivity.this.web.loadUrl(MainActivity.this.startUrl());
            }
        }

        @JavascriptInterface
        public String iconData(String str) {
            try {
                Drawable appIcon = MainActivity.this.appIcon(str);
                return appIcon == null ? "" : "data:image/png;base64," + Base64.encodeToString(MainActivity.iconPng(appIcon), 2);
            } catch (Exception unused) {
                return "";
            }
        }

        @JavascriptInterface
        public boolean listen(String str) {
            final Intent putExtra = new Intent("android.speech.action.RECOGNIZE_SPEECH").putExtra("android.speech.extra.LANGUAGE_MODEL", "web_search").putExtra("android.speech.extra.MAX_RESULTS", 1);
            if (str != null && !str.isEmpty()) {
                putExtra.putExtra("android.speech.extra.LANGUAGE", str);
            }
            if (putExtra.resolveActivity(MainActivity.this.getPackageManager()) == null) {
                return false;
            }
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda12
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$listen$1(putExtra);
                }
            });
            return true;
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$listen$1(Intent intent) {
            try {
                MainActivity.this.startActivityForResult(intent, 17);
            } catch (Exception unused) {
            }
        }

        @JavascriptInterface
        public String defaults() {
            return "{\"home\":" + MainActivity.this.isDefaultHome() + ",\"phone\":" + MainActivity.this.isDefaultDialer() + "}";
        }

        @JavascriptInterface
        public void makeDefault(final String str) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda20
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$makeDefault$2(str);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$makeDefault$2(String str) {
            if ("home".equals(str)) {
                MainActivity.this.askDefaultHome();
            } else {
                if (MainActivity.this.isDefaultDialer()) {
                    Toast.makeText(MainActivity.this, "Gingerbread Launcher is the Phone app", 0).show();
                    return;
                }
                MainActivity.this.askedDialer = true;
                MainActivity.this.dialerAskExplicit = true;
                MainActivity.this.askDefaultDialer(true);
            }
        }

        @JavascriptInterface
        public void launch(final String str) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda21
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$launch$3(str);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$launch$3(String str) {
            ComponentName unflattenFromString = ComponentName.unflattenFromString(str);
            if (unflattenFromString == null) {
                return;
            }
            Intent component = new Intent("android.intent.action.MAIN").addCategory("android.intent.category.LAUNCHER").setComponent(unflattenFromString);
            component.addFlags(2097152);
            MainActivity.this.startSafely(component);
        }

        @JavascriptInterface
        public String battery() {
            return "{\"level\":" + MainActivity.this.batteryLevel + ",\"charging\":" + MainActivity.this.batteryCharging + "}";
        }

        @JavascriptInterface
        public String phone() {
            return MainActivity.this.phoneJson();
        }

        @JavascriptInterface
        public boolean alarmSet() {
            return MainActivity.this.alarmSet();
        }

        @JavascriptInterface
        public boolean wifiConnected() {
            return MainActivity.this.wifiConnected();
        }

        @JavascriptInterface
        public boolean savePhoto(String str) {
            int indexOf = str == null ? -1 : str.indexOf(44);
            if (indexOf >= 0 && str.startsWith("data:image/jpeg;base64")) {
                try {
                    return MainActivity.this.savePicture(Base64.decode(str.substring(indexOf + 1), 0));
                } catch (IllegalArgumentException unused) {
                }
            }
            return false;
        }

        @JavascriptInterface
        public String wifiScan() {
            final String[] strArr = {"no"};
            final CountDownLatch countDownLatch = new CountDownLatch(1);
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda16
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$wifiScan$4(strArr, countDownLatch);
                }
            });
            try {
                countDownLatch.await(3L, TimeUnit.SECONDS);
            } catch (InterruptedException unused) {
            }
            return strArr[0];
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$wifiScan$4(String[] strArr, CountDownLatch countDownLatch) {
            try {
                strArr[0] = MainActivity.this.wifiScan();
            } catch (Exception unused) {
                strArr[0] = "no";
            }
            countDownLatch.countDown();
        }

        @JavascriptInterface
        public String wifiNetworks() {
            return MainActivity.this.wifiNetworksJson();
        }

        @JavascriptInterface
        public String wifiCurrent() {
            return MainActivity.this.wifiCurrent();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ String lambda$wifiConnect$5(String str, String str2) throws Exception {
            return MainActivity.this.wifiConnect(str, str2);
        }

        @JavascriptInterface
        public String wifiConnect(final String str, final String str2) {
            return onUi(new Callable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda17
                @Override // java.util.concurrent.Callable
                public final Object call() {
                    String lambda$wifiConnect$5;
                    lambda$wifiConnect$5 = MainActivity.Bridge.this.lambda$wifiConnect$5(str, str2);
                    return lambda$wifiConnect$5;
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ String lambda$wifiForget$6(String str) throws Exception {
            return MainActivity.this.wifiForget(str);
        }

        @JavascriptInterface
        public String wifiForget(final String str) {
            return onUi(new Callable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda7
                @Override // java.util.concurrent.Callable
                public final Object call() {
                    String lambda$wifiForget$6;
                    lambda$wifiForget$6 = MainActivity.Bridge.this.lambda$wifiForget$6(str);
                    return lambda$wifiForget$6;
                }
            });
        }

        private String onUi(final Callable<String> callable) {
            final String[] strArr = {"no"};
            final CountDownLatch countDownLatch = new CountDownLatch(1);
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda26
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.lambda$onUi$7(strArr, callable, countDownLatch);
                }
            });
            try {
                countDownLatch.await(5L, TimeUnit.SECONDS);
            } catch (InterruptedException unused) {
            }
            return strArr[0];
        }

        static /* synthetic */ void lambda$onUi$7(String[] strArr, Callable callable, CountDownLatch countDownLatch) {
            try {
                strArr[0] = (String) callable.call();
            } catch (Exception unused) {
                strArr[0] = "no";
            }
            countDownLatch.countDown();
        }

        @JavascriptInterface
        public String settings() {
            return MainActivity.this.settingsJson();
        }

        @JavascriptInterface
        public String setSetting(final String str, final String str2) {
            final String[] strArr = {"no"};
            final CountDownLatch countDownLatch = new CountDownLatch(1);
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda6
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$setSetting$8(strArr, str, str2, countDownLatch);
                }
            });
            try {
                countDownLatch.await(3L, TimeUnit.SECONDS);
            } catch (InterruptedException unused) {
            }
            return strArr[0];
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$setSetting$8(String[] strArr, String str, String str2, CountDownLatch countDownLatch) {
            try {
                strArr[0] = MainActivity.this.setSetting(str, str2);
            } catch (Exception unused) {
                strArr[0] = "no";
            }
            countDownLatch.countDown();
        }

        @JavascriptInterface
        public String call(final String str) {
            boolean isDefaultDialer = MainActivity.this.isDefaultDialer();
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda3
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$call$9(str);
                }
            });
            return isDefaultDialer ? "incall" : "system";
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$call$9(String str) {
            MainActivity.this.placeCall(str);
        }

        @JavascriptInterface
        public String callAction(final String str, final String str2, final String str3) {
            return onUi(new Callable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda24
                @Override // java.util.concurrent.Callable
                public final Object call() {
                    String act;
                    act = Compat.telecom() ? CallService.act(str, str2, str3) : "no";
                    return act;
                }
            });
        }

        @JavascriptInterface
        public void callShown(final String str) {
            MainActivity.this.shownCalls.add(str);
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda0
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$callShown$11(str);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$callShown$11(String str) {
            AlertDialog alertDialog = (AlertDialog) MainActivity.this.fallbackDialogs.remove(str);
            if (alertDialog != null) {
                alertDialog.dismiss();
            }
        }

        @JavascriptInterface
        public String callNow() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda18
                @Override // java.lang.Runnable
                public final void run() {
                    if (Compat.telecom()) CallService.reportAll();
                }
            });
            return "";
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$openDialer$12() {
            MainActivity.this.startSafely(new Intent("android.intent.action.DIAL"));
        }

        @JavascriptInterface
        public void openDialer() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda2
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$openDialer$12();
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$webLoad$13(String str) {
            MainActivity.this.ensureRealWeb();
            MainActivity.this.realProgress = 10;
            MainActivity.this.realWeb.loadUrl(str);
        }

        @JavascriptInterface
        public void webLoad(final String str) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda13
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$webLoad$13(str);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$webPlace$14(double d, double d2, double d3, double d4, boolean z) {
            MainActivity.this.placeRealWeb(d, d2, d3, d4, z);
        }

        @JavascriptInterface
        public void webPlace(final double d, final double d2, final double d3, final double d4, final boolean z) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda11
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$webPlace$14(d, d2, d3, d4, z);
                }
            });
        }

        @JavascriptInterface
        public boolean webBack() {
            boolean z = MainActivity.this.realBack;
            if (z) {
                MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda28
                    @Override // java.lang.Runnable
                    public final void run() {
                        MainActivity.Bridge.this.lambda$webBack$15();
                    }
                });
            }
            return z;
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$webBack$15() {
            if (MainActivity.this.realWeb == null || !MainActivity.this.realWeb.canGoBack()) {
                return;
            }
            MainActivity.this.realWeb.goBack();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$webForward$16() {
            if (MainActivity.this.realWeb == null || !MainActivity.this.realWeb.canGoForward()) {
                return;
            }
            MainActivity.this.realWeb.goForward();
        }

        @JavascriptInterface
        public void webForward() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda25
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$webForward$16();
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$webReload$17() {
            if (MainActivity.this.realWeb != null) {
                MainActivity.this.realWeb.reload();
            }
        }

        @JavascriptInterface
        public void webReload() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda23
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$webReload$17();
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$webStop$18() {
            if (MainActivity.this.realWeb != null) {
                MainActivity.this.realWeb.stopLoading();
                MainActivity.this.realProgress = 100;
                MainActivity.this.tellPageWeb();
            }
        }

        @JavascriptInterface
        public void webStop() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda10
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$webStop$18();
                }
            });
        }

        @JavascriptInterface
        public void webClose() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda15
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$webClose$19();
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$webClose$19() {
            if (MainActivity.this.realWeb == null) {
                return;
            }
            MainActivity.this.realWeb.setVisibility(4);
            MainActivity.this.realWeb.stopLoading();
            MainActivity.this.realWeb.loadUrl("about:blank");
            MainActivity.this.realWeb.clearHistory();
            MainActivity.this.realBack = false;
            MainActivity.this.realForward = false;
            MainActivity.this.web.requestFocus();
        }

        @JavascriptInterface
        public boolean recognize(final String str) {
            if (!SpeechRecognizer.isRecognitionAvailable(MainActivity.this)) {
                return false;
            }
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda9
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$recognize$20(str);
                }
            });
            return true;
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$recognize$20(String str) {
            MainActivity.this.startRecognizer(str);
        }

        @JavascriptInterface
        public String notifications() {
            NotifyService notifyService = NotifyService.current;
            return notifyService == null ? "[]" : notifyService.json();
        }

        @JavascriptInterface
        public void openNotification(final String str) {
            final NotifyService notifyService = NotifyService.current;
            if (notifyService != null) {
                MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda22
                    @Override // java.lang.Runnable
                    public final void run() {
                        NotifyService.this.open(str);
                    }
                });
            }
        }

        @JavascriptInterface
        public void clearNotifications() {
            final NotifyService notifyService = NotifyService.current;
            if (notifyService != null) {
                MainActivity mainActivity = MainActivity.this;
                Objects.requireNonNull(notifyService);
                mainActivity.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda19
                    @Override // java.lang.Runnable
                    public final void run() {
                        NotifyService.this.clearShown();
                    }
                });
            }
        }

        @JavascriptInterface
        public boolean notificationAccess() {
            return NotifyService.allowed(MainActivity.this);
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$askNotificationAccess$22() {
            MainActivity.this.startSafely(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
        }

        @JavascriptInterface
        public void askNotificationAccess() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda4
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$askNotificationAccess$22();
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$cancelVoice$23() {
            if (MainActivity.this.recognizer != null) {
                MainActivity.this.recognizer.cancel();
            }
        }

        @JavascriptInterface
        public void cancelVoice() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda5
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$cancelVoice$23();
                }
            });
        }

        @JavascriptInterface
        public boolean smsAccess() {
            return Compat.granted(MainActivity.this, "android.permission.READ_SMS");
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$askSms$24() {
            Compat.request(MainActivity.this, new String[]{"android.permission.READ_SMS", "android.permission.READ_CONTACTS", "android.permission.READ_PHONE_STATE"}, 23);
        }

        @JavascriptInterface
        public void askSms() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda14
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$askSms$24();
                }
            });
        }

        @JavascriptInterface
        public String smsList() {
            return MainActivity.this.smsJson();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$smsReply$25(String str, String str2) {
            MainActivity mainActivity = MainActivity.this;
            Intent intent = new Intent("android.intent.action.SENDTO", Uri.parse("smsto:" + Uri.encode(str)));
            if (str2 == null) {
                str2 = "";
            }
            mainActivity.startSafely(intent.putExtra("sms_body", str2));
        }

        @JavascriptInterface
        public void smsReply(final String str, final String str2) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda8
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$smsReply$25(str, str2);
                }
            });
        }

        @JavascriptInterface
        public String emails() {
            return NotifyService.emailHistory(MainActivity.this);
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$uninstallSelf$26() {
            MainActivity.this.startSafely(new Intent("android.intent.action.DELETE", Uri.parse("package:" + MainActivity.this.getPackageName())));
        }

        @JavascriptInterface
        public void uninstallSelf() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda27
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$uninstallSelf$26();
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$openBrowser$27() {
            MainActivity.this.startSafely(Intent.makeMainSelectorActivity("android.intent.action.MAIN", "android.intent.category.APP_BROWSER"));
        }

        @JavascriptInterface
        public void openBrowser() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.MainActivity$Bridge$$ExternalSyntheticLambda29
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$openBrowser$27();
                }
            });
        }
    }
}
