package net.gingerbread.launcher;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlarmManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothProfile;
import android.app.NotificationManager;
import android.location.LocationManager;
import android.media.AudioManager;
import android.nfc.NfcAdapter;
import android.net.TrafficStats;
import android.net.wifi.WifiManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.telephony.PhoneStateListener;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.telecom.TelecomManager;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.List;

/**
 * A home screen app that runs the Android 2.3.6 Gingerbread simulator (bundled in assets/site) full screen.
 * The page reads the phone's real apps through window.AndroidLauncher and opens them with it.
 */
public class MainActivity extends Activity {
    /** Set on the intent CallService uses to bring the call screen up. */
    static final String EXTRA_CALL = "gb_call";
    private static final int DIALER_REQUEST = 13;
    private static final int VOICE_REQUEST = 17;
    private android.os.PowerManager.WakeLock proximityLock;
    private boolean askedDialer;
    private boolean askedDialerForCall;
    private static final String HOST = "appassets.androidplatform.net";
    // The Android version the launcher runs, chosen in Launcher settings (2.3.6 Gingerbread at first).
    private static final String[] VERSIONS = {"2.1", "2.3.6", "4.0.4"};
    // Versions whose page gets launcher-mode.js / .css added when the APK serves it (2.1 and 2.3.6 load their own).
    private static final java.util.regex.Pattern LAUNCHER_MODE = java.util.regex.Pattern.compile("^/assets/site/versions/(4\\.0\\.4)/(index\\.html)?$");
    private static final String ICON_PATH = "/assets/site/real-icon/";
    private String startUrl() {
        String version = getSharedPreferences("launcher", MODE_PRIVATE).getString("version", "2.3.6");
        if (!java.util.Arrays.asList(VERSIONS).contains(version)) version = "2.3.6";
        return "https://" + HOST + "/assets/site/versions/" + version + "/index.html";
    }
    private static final int ICON_PX = 96;

    private static final int CAMERA_REQUEST = 7;
    private static final int CALL_REQUEST = 9;
    private static final int VOICE_PERMISSION_REQUEST = 19;
    private static final int GEO_PERMISSION_REQUEST = 21;
    private static final int SMS_PERMISSION_REQUEST = 23;
    private static final int PHONE_DATA_REQUEST = 25;
    private static final int SEND_SMS_REQUEST = 27;
    private static final int STORAGE_REQUEST = 29;
    private static final String SMS_SENT = "net.gingerbread.launcher.SMS_SENT";
    // Texts waiting for Android's "Send SMS" permission prompt: {address, body, token}.
    private final java.util.List<String[]> pendingSms = new java.util.ArrayList<>();
    // A Browser download waiting for the storage permission prompt (Android 9 and older): url, agent, disposition, mime.
    private String[] pendingDownload;
    private BroadcastReceiver downloadReceiver, smsSentReceiver;
    // The simulator page and, laid over it where the page asks, the real web view of the Browser and Maps (real-frame.js).
    private android.widget.FrameLayout stage;
    private WebView realWeb;
    private volatile boolean realBack, realForward;
    private int realProgress = 100;
    private android.webkit.GeolocationPermissions.Callback pendingGeo;
    private String pendingGeoOrigin;
    // Voice Search: the phone's speech recognition behind the simulator's own "Speak now" screen.
    private android.speech.SpeechRecognizer recognizer;
    private String pendingVoiceLanguage;
    private static final int WIFI_SCAN_REQUEST = 11;
    // A number waiting for Android's call permission prompt.
    private String pendingCall;

    private WebView web;
    private BroadcastReceiver packageReceiver;
    // Wi-Fi networks the phone is connected to right now (normally zero or one).
    private final java.util.Set<Network> wifiNetworks = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private ConnectivityManager.NetworkCallback wifiCallback;
    // Mobile data networks in use right now, the signal bars (0-4) and the phone listener that reports them.
    private final java.util.Set<Network> cellNetworks = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private ConnectivityManager.NetworkCallback cellCallback;
    private PhoneStateListener signalListener;
    private volatile int signalLevel = 4;
    // Out of service / emergency calls only: the status bar shows "No signal" (bars with an x).
    private volatile boolean noService;
    // Call forwarding is on (the carrier's indicator; needs the phone permission).
    private volatile boolean callForward;
    private final android.os.Handler keys = new android.os.Handler(android.os.Looper.getMainLooper());
    // Mobile data moving (bytes in or out during the last second), checked while the launcher is on screen.
    private volatile boolean dataActive;
    private long lastMobileBytes = -1;
    private final Runnable trafficCheck = new Runnable() {
        @Override
        public void run() {
            long bytes = TrafficStats.getMobileRxBytes() + TrafficStats.getMobileTxBytes();
            boolean active = !cellNetworks.isEmpty() && lastMobileBytes >= 0 && bytes > lastMobileBytes;
            lastMobileBytes = bytes;
            if (active != dataActive) { dataActive = active; tellPagePhone(); }
            keys.postDelayed(this, 1000);
        }
    };
    // Battery level and charging, and whether a real alarm is set, for the page's status bar.
    private BroadcastReceiver statusReceiver;
    private volatile int batteryLevel = 100;
    private volatile boolean batteryCharging;
    // Plugged into a computer's USB port (the 2.3.6 "USB connected" and "USB debugging connected" notifications).
    private volatile boolean usbPlugged;
    // The page's camera request, held while Android asks for the camera permission.
    private PermissionRequest pendingCamera;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        hideStatusBar();

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                // The phone's app icons as image files: /assets/site/real-icon/<package>__<activity>.png
                .addPathHandler("/assets/site/real-icon/", path -> appIconResponse(path))
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        web.addJavascriptInterface(new Bridge(), "AndroidLauncher");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                String path = url.getPath();
                if (HOST.equals(url.getHost()) && path != null) {
                    // App icons first, before the asset loader can answer the path with "not found".
                    if (path.startsWith(ICON_PATH)) {
                        WebResourceResponse icon = appIconResponse(path.substring(ICON_PATH.length()));
                        if (icon != null) return icon;
                    }
                    java.util.regex.Matcher page = LAUNCHER_MODE.matcher(path);
                    if (page.matches()) {
                        WebResourceResponse html = launcherPage(page.group(1));
                        if (html != null) return html;
                    }
                }
                return loader.shouldInterceptRequest(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                CallService.reportAll();
                handleDialIntent(getIntent());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (HOST.equals(url.getHost())) return false;
                // Real web links leave the simulator and open in the phone's browser.
                startSafely(new Intent(Intent.ACTION_VIEW, url));
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> handleCameraRequest(request));
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest request) {
                if (request == pendingCamera) pendingCamera = null;
            }
        });
        stage = new android.widget.FrameLayout(this);
        stage.addView(web, new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(stage);
        NotifyService.sink = json -> runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.gbRealNotes && window.gbRealNotes(" + JSONObject.quote(json) + ")", null); });
        NotifyService.inboxChanged = this::tellPageInbox;
        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(startUrl());

        // Reload the app list when an app is installed, updated or removed.
        packageReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                web.evaluateJavascript("window.gbRealAppsChanged && window.gbRealAppsChanged()", null);
            }
        };
        watchWifi();
        watchBatteryAndAlarm();
        CallService.sink = this::onCallReport;
        offerDefaults();
        watchPhone();
        watchDownloadsAndSms();

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(packageReceiver, filter, Context.RECEIVER_EXPORTED);
        else registerReceiver(packageReceiver, filter);
    }

    private void readBattery(Intent battery) {
        if (battery == null) return;
        int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level >= 0 && scale > 0) batteryLevel = Math.round(level * 100f / scale);
        usbPlugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == BatteryManager.BATTERY_PLUGGED_USB;
        int status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    private boolean alarmSet() {
        AlarmManager alarms = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        return alarms != null && alarms.getNextAlarmClock() != null;
    }

    // The battery icon follows the real battery as it drains and charges; the alarm icon shows while an alarm is set.
    private void watchBatteryAndAlarm() {
        statusReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                    readBattery(intent);
                    if (web != null) web.evaluateJavascript("window.gbRealBattery && window.gbRealBattery(" + batteryLevel + "," + batteryCharging + ")", null);
                    tellPagePhone();
                } else if (WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(intent.getAction())
                        || WifiManager.NETWORK_STATE_CHANGED_ACTION.equals(intent.getAction())
                        || WifiManager.WIFI_STATE_CHANGED_ACTION.equals(intent.getAction())) {
                    tellPageWifiList(); // new scan results, or the phone joined, left or switched Wi-Fi
                    tellPagePhone();
                } else if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                    // The screen went off: lock the Gingerbread phone so its lock screen shows when it comes back on.
                    if (web != null) web.evaluateJavascript("window.gbLockNow && window.gbLockNow()", null);
                } else if (!AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED.equals(intent.getAction())) {
                    tellPagePhone(); // airplane mode, Wi-Fi strength, ringer or Bluetooth changed
                } else if (web != null) {
                    web.evaluateJavascript("window.gbRealAlarm && window.gbRealAlarm(" + alarmSet() + ")", null);
                }
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        filter.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        filter.addAction(AudioManager.ACTION_HEADSET_PLUG);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(WifiManager.RSSI_CHANGED_ACTION);
        filter.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        filter.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        filter.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        filter.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
        Intent sticky = Build.VERSION.SDK_INT >= 33 ? registerReceiver(statusReceiver, filter, Context.RECEIVER_EXPORTED) : registerReceiver(statusReceiver, filter);
        readBattery(sticky);
    }

    // The Gingerbread data icon for the network mobile data is using: G, E, 3G or H (4G/LTE and 5G show as H,
    // the fastest icon Gingerbread had). Android 10 and older tell any app; Android 11+ needs the phone permission.
    @SuppressWarnings("deprecation")
    private String dataType() {
        if (cellNetworks.isEmpty()) return "";
        TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
        int type = TelephonyManager.NETWORK_TYPE_UNKNOWN;
        try {
            if (tm != null) type = Build.VERSION.SDK_INT >= 30 ? tm.getDataNetworkType() : tm.getNetworkType();
        } catch (SecurityException e) {
            type = TelephonyManager.NETWORK_TYPE_UNKNOWN;
        }
        switch (type) {
            case TelephonyManager.NETWORK_TYPE_GPRS: case TelephonyManager.NETWORK_TYPE_CDMA: case TelephonyManager.NETWORK_TYPE_1xRTT: case TelephonyManager.NETWORK_TYPE_IDEN: case TelephonyManager.NETWORK_TYPE_GSM:
                return "g";
            case TelephonyManager.NETWORK_TYPE_EDGE:
                return "e";
            case TelephonyManager.NETWORK_TYPE_UMTS: case TelephonyManager.NETWORK_TYPE_EVDO_0: case TelephonyManager.NETWORK_TYPE_EVDO_A: case TelephonyManager.NETWORK_TYPE_EVDO_B: case TelephonyManager.NETWORK_TYPE_EHRPD: case TelephonyManager.NETWORK_TYPE_TD_SCDMA:
                return "3g";
            default:
                return "h";
        }
    }

    private boolean noSim() {
        TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
        return tm == null || tm.getSimState() == TelephonyManager.SIM_STATE_ABSENT;
    }

    private boolean airplaneMode() {
        return Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
    }

    @SuppressWarnings("deprecation")
    private int wifiLevel() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null || wm.getConnectionInfo() == null) return 4;
            return Math.max(0, Math.min(4, WifiManager.calculateSignalLevel(wm.getConnectionInfo().getRssi(), 5)));
        } catch (RuntimeException e) {
            return 4;
        }
    }

    private String ringer() {
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) return "";
        int mode = audio.getRingerMode();
        return mode == AudioManager.RINGER_MODE_VIBRATE ? "vibrate" : mode == AudioManager.RINGER_MODE_SILENT ? "silent" : "";
    }

    // {on, connected}: Bluetooth switched on, and a headset or speaker connected.
    @SuppressWarnings("MissingPermission")
    private boolean[] bluetooth() {
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null || !adapter.isEnabled()) return new boolean[]{false, false};
            boolean connected = adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED
                    || adapter.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED;
            return new boolean[]{true, connected};
        } catch (SecurityException e) {
            return new boolean[]{false, false};
        }
    }

    private String phoneJson() {
        boolean[] bt = bluetooth();
        return "{\"signal\":" + (noService ? -1 : signalLevel) + ",\"data\":\"" + dataType() + "\",\"dataActive\":" + dataActive + ",\"noSim\":" + noSim()
                + ",\"airplane\":" + airplaneMode() + ",\"wifiLevel\":" + wifiLevel() + ",\"ringer\":\"" + ringer() + "\",\"bluetooth\":" + bt[0]
                + ",\"bluetoothConnected\":" + bt[1] + ",\"roaming\":" + roaming() + ",\"headset\":" + headset()
                + ",\"usb\":" + usbPlugged + ",\"adb\":" + (usbPlugged && adbOn())
                + ",\"vpn\":" + vpnOn() + ",\"syncing\":" + syncing() + ",\"lowStorage\":" + lowStorage() + ",\"openWifi\":" + openWifiNearby()
                + ",\"tetherWifi\":" + hotspotOn() + ",\"tetherUsb\":" + usbTethered() + ",\"callForward\":" + callForward + "}";
    }

    @SuppressWarnings("deprecation")
    private boolean vpnOn() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            for (android.net.Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities c = cm.getNetworkCapabilities(n);
                if (c != null && c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    private boolean syncing() {
        try { return !ContentResolver.getCurrentSyncs().isEmpty(); } catch (Exception e) { return false; }
    }

    // Internal storage almost full (under 10% free), like Android's "storage space running out".
    private boolean lowStorage() {
        try {
            android.os.StatFs fs = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
            return fs.getAvailableBytes() < fs.getTotalBytes() / 10;
        } catch (Exception e) { return false; }
    }

    // Wi-Fi on but not connected, and an open (password-free) network in the last scan.
    private boolean openWifiNearby() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null || !wm.isWifiEnabled() || wifiConnected()) return false;
            for (android.net.wifi.ScanResult r : wm.getScanResults()) {
                String caps = r.capabilities == null ? "" : r.capabilities;
                if (r.SSID != null && !r.SSID.isEmpty() && !caps.contains("WPA") && !caps.contains("WEP") && !caps.contains("PSK") && !caps.contains("EAP") && !caps.contains("SAE")) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    // Portable Wi-Fi hotspot on (hidden API, read through reflection; false where the phone refuses).
    private boolean hotspotOn() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            return (Boolean) WifiManager.class.getMethod("isWifiApEnabled").invoke(wm);
        } catch (Throwable e) { return false; }
    }

    private boolean usbTethered() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            String[] ifaces = (String[]) ConnectivityManager.class.getMethod("getTetheredIfaces").invoke(cm);
            if (ifaces != null) for (String i : ifaces) if (i.startsWith("rndis") || i.startsWith("usb") || i.startsWith("ncm")) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    private boolean roaming() {
        try {
            TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            return tm != null && tm.isNetworkRoaming();
        } catch (Exception e) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private boolean headset() {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        return am != null && am.isWiredHeadsetOn();
    }

    private boolean adbOn() {
        try { return Settings.Global.getInt(getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1; } catch (Exception e) { return false; }
    }

    private void tellPagePhone() {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.gbRealPhone && window.gbRealPhone(" + phoneJson() + ")", null); });
    }

    // Signal bars from the phone's signal strength, mobile data use, and airplane mode changes.
    @SuppressWarnings("deprecation")
    private void watchPhone() {
        TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
        if (tm != null) {
            signalListener = new PhoneStateListener() {
                @Override
                public void onSignalStrengthsChanged(SignalStrength strength) {
                    signalLevel = Math.max(0, Math.min(4, strength.getLevel()));
                    tellPagePhone();
                }

                @Override
                public void onDataConnectionStateChanged(int state, int networkType) {
                    tellPagePhone();
                }

                @Override
                public void onCallForwardingIndicatorChanged(boolean on) {
                    callForward = on;
                    tellPagePhone();
                }

                @Override
                public void onServiceStateChanged(android.telephony.ServiceState state) {
                    int s = state == null ? android.telephony.ServiceState.STATE_IN_SERVICE : state.getState();
                    noService = s == android.telephony.ServiceState.STATE_OUT_OF_SERVICE || s == android.telephony.ServiceState.STATE_EMERGENCY_ONLY;
                    tellPagePhone();
                }
            };
            try {
                tm.listen(signalListener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS | PhoneStateListener.LISTEN_DATA_CONNECTION_STATE | PhoneStateListener.LISTEN_SERVICE_STATE);
            } catch (SecurityException e) {
                try { tm.listen(signalListener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS); } catch (SecurityException ignored) { signalListener = null; }
            }
            if (signalListener != null && checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                try { tm.listen(signalListener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS | PhoneStateListener.LISTEN_DATA_CONNECTION_STATE | PhoneStateListener.LISTEN_SERVICE_STATE | PhoneStateListener.LISTEN_CALL_FORWARDING_INDICATOR); } catch (SecurityException ignored) { }
            }
        }
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;
        cellCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                cellNetworks.add(network);
                tellPagePhone();
            }

            @Override
            public void onLost(Network network) {
                cellNetworks.remove(network);
                tellPagePhone();
            }
        };
        try {
            cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), cellCallback);
        } catch (RuntimeException e) {
            cellCallback = null;
        }
    }

    // ---- The Gingerbread Settings app: the phone's real settings ----------------------------------------------------

    private int volumePercent(AudioManager audio, int stream) {
        int max = audio.getStreamMaxVolume(stream);
        return max > 0 ? Math.round(audio.getStreamVolume(stream) * 100f / max) : 0;
    }

    private int systemInt(String name, int fallback) {
        try { return Settings.System.getInt(getContentResolver(), name); } catch (Exception e) { return fallback; }
    }

    // Gingerbread's screen timeout choices: 15 s, 30 s, 1, 2, 10 and 30 min, then "Never".
    private static final int[] TIMEOUTS = {15000, 30000, 60000, 120000, 600000, 1800000, Integer.MAX_VALUE};

    @SuppressWarnings({"deprecation", "MissingPermission"})
    private String settingsJson() {
        org.json.JSONObject o = new org.json.JSONObject();
        try {
            o.put("airplane", airplaneMode());
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) o.put("wifi", wm.isWifiEnabled());
            o.put("bluetooth", bluetooth()[0]);
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) {
                o.put("gps", lm.isProviderEnabled(LocationManager.GPS_PROVIDER));
                o.put("networkLocation", lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER));
            }
            try { NfcAdapter nfc = NfcAdapter.getDefaultAdapter(this); if (nfc != null) o.put("nfc", nfc.isEnabled()); } catch (Exception ignored) { }
            AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (audio != null) {
                int mode = audio.getRingerMode();
                o.put("silent", mode != AudioManager.RINGER_MODE_NORMAL);
                o.put("vibrate", mode == AudioManager.RINGER_MODE_VIBRATE);
                o.put("ringVolume", volumePercent(audio, AudioManager.STREAM_RING));
                o.put("mediaVolume", volumePercent(audio, AudioManager.STREAM_MUSIC));
                o.put("alarmVolume", volumePercent(audio, AudioManager.STREAM_ALARM));
                o.put("notificationVolume", volumePercent(audio, AudioManager.STREAM_NOTIFICATION));
            }
            o.put("brightness", Math.round(systemInt(Settings.System.SCREEN_BRIGHTNESS, 128) * 100f / 255));
            o.put("autoBrightness", systemInt(Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
            o.put("autoSync", android.content.ContentResolver.getMasterSyncAutomatically());
            int timeout = systemInt(Settings.System.SCREEN_OFF_TIMEOUT, 30000), index = TIMEOUTS.length - 1;
            for (int i = 0; i < TIMEOUTS.length; i++) if (timeout <= TIMEOUTS[i]) { index = i; break; }
            o.put("screenTimeout", index);
            o.put("rotate", systemInt(Settings.System.ACCELEROMETER_ROTATION, 0) == 1);
            o.put("haptic", systemInt(Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1);
            o.put("soundEffects", systemInt(Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1);
            o.put("dtmfTone", systemInt(Settings.System.DTMF_TONE_WHEN_DIALING, 1) == 1);
        } catch (Exception ignored) {
            // Report what could be read.
        }
        return o.toString();
    }

    private String openSettings(String action) {
        Intent intent = new Intent(action);
        if (Settings.ACTION_MANAGE_WRITE_SETTINGS.equals(action) || "android.settings.MANAGE_UNKNOWN_APP_SOURCES".equals(action)) {
            intent.setData(Uri.parse("package:" + getPackageName()));
        }
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return "opened";
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return "opened"; } catch (Exception ignored) { return "no"; }
        }
    }

    // Writes a system setting once "Modify system settings" is allowed; otherwise opens that permission page.
    private String writeSystem(String name, int value) {
        if (!Settings.System.canWrite(this)) return openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS);
        try {
            Settings.System.putInt(getContentResolver(), name, value);
            return "ok";
        } catch (Exception e) {
            return "no";
        }
    }

    private String setVolume(int stream, String percent) {
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) return "no";
        try {
            int max = audio.getStreamMaxVolume(stream);
            audio.setStreamVolume(stream, Math.round(Float.parseFloat(percent) * max / 100f), 0);
            return "ok";
        } catch (Exception e) {
            return "no";
        }
    }

    // Normal, vibrate or silent. Silent needs Do Not Disturb access on Android 7+: without it the phone vibrates and
    // the access page opens.
    private String setRinger(String mode) {
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) return "no";
        int wanted = "silent".equals(mode) ? AudioManager.RINGER_MODE_SILENT : "vibrate".equals(mode) ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_NORMAL;
        try {
            audio.setRingerMode(wanted);
            return "ok";
        } catch (SecurityException e) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (wanted == AudioManager.RINGER_MODE_SILENT) {
                try { audio.setRingerMode(AudioManager.RINGER_MODE_VIBRATE); } catch (SecurityException ignored) { }
            }
            if (nm != null && !nm.isNotificationPolicyAccessGranted()) return openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
            return "no";
        }
    }

    @SuppressWarnings({"deprecation", "MissingPermission"})
    private String setSetting(String key, String value) {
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
                boolean system = Settings.System.canWrite(this);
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
            startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "opened";
        } catch (Exception e) {
            return openSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
        }
    }

    // ---- The Gingerbread Wi-Fi settings: the networks the phone really sees -------------------------------------------

    private WifiManager wifi() {
        return (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
    }

    private boolean locationAllowed() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void tellPageWifiList() {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.gbRealWifiNetworks && window.gbRealWifiNetworks()", null); });
    }

    // Starts a scan; the results arrive with SCAN_RESULTS_AVAILABLE_ACTION. Asks for location access the first time.
    @SuppressWarnings("deprecation")
    private String wifiScan() {
        if (!locationAllowed()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, WIFI_SCAN_REQUEST);
            return "asking";
        }
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        boolean locationOn = lm == null || Build.VERSION.SDK_INT < 28 || lm.isLocationEnabled();
        WifiManager wm = wifi();
        try { if (wm != null) wm.startScan(); } catch (Exception ignored) { }
        return locationOn ? "ok" : "location-off";
    }

    private static String security(String capabilities) {
        if (capabilities == null) return "Open";
        if (capabilities.contains("WPA2") || capabilities.contains("RSN") || capabilities.contains("SAE")) return "WPA2";
        if (capabilities.contains("WPA")) return "WPA";
        if (capabilities.contains("WEP")) return "WEP";
        return "Open";
    }

    // The scan results, one row per network name (the strongest access point), strongest first.
    @SuppressWarnings("deprecation")
    private String wifiNetworksJson() {
        JSONArray list = new JSONArray();
        WifiManager wm = wifi();
        if (wm == null || !locationAllowed()) return list.toString();
        java.util.Map<String, android.net.wifi.ScanResult> best = new java.util.LinkedHashMap<>();
        try {
            for (android.net.wifi.ScanResult result : wm.getScanResults()) {
                if (result.SSID == null || result.SSID.isEmpty()) continue;
                android.net.wifi.ScanResult seen = best.get(result.SSID);
                if (seen == null || result.level > seen.level) best.put(result.SSID, result);
            }
        } catch (SecurityException e) {
            return list.toString();
        }
        java.util.List<android.net.wifi.ScanResult> sorted = new java.util.ArrayList<>(best.values());
        sorted.sort((a, b) -> b.level - a.level);
        for (android.net.wifi.ScanResult result : sorted) {
            try {
                JSONObject row = new JSONObject();
                row.put("name", result.SSID);
                row.put("security", security(result.capabilities));
                row.put("strength", Math.max(0, Math.min(4, WifiManager.calculateSignalLevel(result.level, 5))));
                list.put(row);
            } catch (Exception ignored) { }
        }
        return list.toString();
    }

    @SuppressWarnings("deprecation")
    private String wifiCurrent() {
        if (!wifiConnected()) return "";
        try {
            WifiManager wm = wifi();
            String ssid = wm == null || wm.getConnectionInfo() == null ? "" : wm.getConnectionInfo().getSSID();
            if (ssid == null || ssid.equals("<unknown ssid>")) return "";
            if (ssid.length() >= 2 && ssid.startsWith("\"") && ssid.endsWith("\"")) ssid = ssid.substring(1, ssid.length() - 1);
            return ssid;
        } catch (Exception e) {
            return "";
        }
    }

    @SuppressWarnings("deprecation")
    private android.net.wifi.WifiConfiguration configured(WifiManager wm, String name) {
        try {
            java.util.List<android.net.wifi.WifiConfiguration> list = wm.getConfiguredNetworks();
            if (list != null) for (android.net.wifi.WifiConfiguration conf : list) if (("\"" + name + "\"").equals(conf.SSID)) return conf;
        } catch (SecurityException ignored) { }
        return null;
    }

    /* Android 9 and older: joins the network with the password typed in the Gingerbread dialog. Android 10+ keeps
       joining networks for its own Wi-Fi panel, which opens instead. */
    @SuppressWarnings("deprecation")
    private String wifiConnect(String name, String password) {
        WifiManager wm = wifi();
        if (wm == null || name == null || name.isEmpty()) return "no";
        if (Build.VERSION.SDK_INT >= 29) return openSettings(Settings.Panel.ACTION_WIFI);
        try {
            if (!wm.isWifiEnabled()) wm.setWifiEnabled(true);
            String type = "Open";
            for (android.net.wifi.ScanResult result : wm.getScanResults()) if (name.equals(result.SSID)) { type = security(result.capabilities); break; }
            android.net.wifi.WifiConfiguration conf = new android.net.wifi.WifiConfiguration();
            conf.SSID = "\"" + name + "\"";
            if ("Open".equals(type)) {
                conf.allowedKeyManagement.set(android.net.wifi.WifiConfiguration.KeyMgmt.NONE);
            } else if ("WEP".equals(type)) {
                conf.allowedKeyManagement.set(android.net.wifi.WifiConfiguration.KeyMgmt.NONE);
                conf.allowedAuthAlgorithms.set(android.net.wifi.WifiConfiguration.AuthAlgorithm.OPEN);
                conf.allowedAuthAlgorithms.set(android.net.wifi.WifiConfiguration.AuthAlgorithm.SHARED);
                conf.wepKeys[0] = password.matches("[0-9A-Fa-f]{10}|[0-9A-Fa-f]{26}") ? password : "\"" + password + "\"";
                conf.wepTxKeyIndex = 0;
            } else {
                conf.preSharedKey = "\"" + password + "\"";
            }
            int id = wm.addNetwork(conf);
            if (id == -1) {
                // Saved earlier by the phone itself: rejoin it as it is.
                android.net.wifi.WifiConfiguration saved = configured(wm, name);
                if (saved == null) return openSettings(Settings.ACTION_WIFI_SETTINGS);
                id = saved.networkId;
            }
            wm.disconnect();
            boolean ok = wm.enableNetwork(id, true);
            wm.reconnect();
            return ok ? "ok" : "no";
        } catch (Exception e) {
            return openSettings(Settings.ACTION_WIFI_SETTINGS);
        }
    }

    // Forgets a network this launcher added; one the phone saved itself can only be forgotten in its own Wi-Fi page.
    @SuppressWarnings("deprecation")
    private String wifiForget(String name) {
        WifiManager wm = wifi();
        if (wm == null || name == null) return "no";
        if (Build.VERSION.SDK_INT < 29) {
            android.net.wifi.WifiConfiguration saved = configured(wm, name);
            try {
                if (saved != null && wm.removeNetwork(saved.networkId)) { wm.saveConfiguration(); return "ok"; }
            } catch (Exception ignored) { }
        }
        return openSettings(Build.VERSION.SDK_INT >= 29 ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS);
    }

    private boolean wifiConnected() {
        return !wifiNetworks.isEmpty();
    }

    private void tellPageWifi() {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.gbRealWifi && window.gbRealWifi(" + wifiConnected() + ")", null); });
    }

    // Follows the phone's Wi-Fi: the page's status bar shows the Wi-Fi icon only while it is connected.
    private void watchWifi() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;
        wifiCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                wifiNetworks.add(network);
                tellPageWifi();
            }

            @Override
            public void onLost(Network network) {
                wifiNetworks.remove(network);
                tellPageWifi();
            }
        };
        try {
            cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), wifiCallback);
        } catch (RuntimeException e) {
            wifiCallback = null;
        }
        // The state right now, before the first callback arrives.
        for (Network network : cm.getAllNetworks()) {
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) wifiNetworks.add(network);
        }
    }

    // Only the camera is ever granted to the page, and only after Android's own permission prompt.
    private void handleCameraRequest(PermissionRequest request) {
        boolean wantsCamera = false;
        for (String resource : request.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)) wantsCamera = true;
        }
        if (!wantsCamera) { request.deny(); return; }
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            request.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
            return;
        }
        if (pendingCamera != null) pendingCamera.deny();
        pendingCamera = request;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_REQUEST);
    }

    // ---- Gingerbread Launcher as the phone app -------------------------------------------------------------------

    boolean isDefaultDialer() {
        TelecomManager telecom = (TelecomManager) getSystemService(Context.TELECOM_SERVICE);
        return telecom != null && getPackageName().equals(telecom.getDefaultDialerPackage());
    }

    // The default Home app, so Samsung's (or any other) home screen never comes up in place of the launcher.
    boolean isDefaultHome() {
        ResolveInfo home = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return home != null && home.activityInfo != null && getPackageName().equals(home.activityInfo.packageName);
    }

    private boolean askedHome;

    void askDefaultHome() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                android.app.role.RoleManager roles = getSystemService(android.app.role.RoleManager.class);
                if (roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
                    startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), DIALER_REQUEST + 1);
                    return;
                }
            }
            // Android 9 and older: the Home app chooser in Settings (Samsung: Apps > Default apps > Home screen).
            Intent settings = new Intent(Settings.ACTION_HOME_SETTINGS);
            if (settings.resolveActivity(getPackageManager()) == null) settings = new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS);
            startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { }
    }

    // On start and on return: first make sure the launcher is the Home app, then the phone app. Once per run each.
    private void offerDefaults() {
        if (!askedHome && !isDefaultHome()) { askedHome = true; askDefaultHome(); return; }
        offerDefaultDialer();
    }

    // Asks once (per run of the launcher) to become the default phone app, so calls use the launcher's call screen.
    private void offerDefaultDialer() {
        if (askedDialer || isDefaultDialer()) return;
        askedDialer = true;
        askDefaultDialer(false);
    }

    // A number waiting for the answer to "make Gingerbread Launcher the default phone app?" before it is called.
    private String callAfterDialerAsk;
    // Asked from Launcher settings: if Android shows no prompt or the answer is no, its default-apps screen opens.
    private boolean dialerAskExplicit;

    private boolean askDefaultDialer(boolean settingsFallback) {
        try {
            Intent ask = null;
            if (Build.VERSION.SDK_INT >= 29) {
                android.app.role.RoleManager roles = getSystemService(android.app.role.RoleManager.class);
                if (roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_DIALER)) ask = roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_DIALER);
            } else {
                ask = new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, getPackageName());
            }
            if (ask != null && ask.resolveActivity(getPackageManager()) != null) {
                startActivityForResult(ask, DIALER_REQUEST);
                return true;
            }
        } catch (Exception ignored) { }
        if (settingsFallback) openDefaultAppsSettings();
        return false;
    }

    // Android's own Default apps screen (Samsung: Settings > Apps > Default apps > Phone app / Calling app).
    private void openDefaultAppsSettings() {
        try {
            Toast.makeText(this, "Choose Gingerbread Launcher as the Phone app", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VOICE_REQUEST) {
            // The words Google's speech recognition heard go to the page's search box (window.apkHeard).
            String heard = "";
            if (resultCode == RESULT_OK && data != null) {
                java.util.ArrayList<String> list = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
                if (list != null && !list.isEmpty()) heard = list.get(0);
            }
            if (web != null && !heard.isEmpty()) web.evaluateJavascript("window.apkHeard && window.apkHeard(" + JSONObject.quote(heard) + ")", null);
            return;
        }
        if (requestCode != DIALER_REQUEST) return;
        boolean ours = isDefaultDialer();
        if (!ours && dialerAskExplicit) openDefaultAppsSettings();
        dialerAskExplicit = false;
        String number = callAfterDialerAsk;
        callAfterDialerAsk = null;
        if (number != null) placeCall(number);
    }

    /* Safety net: the page confirms each call it shows (AndroidLauncher.callShown). A call it has not confirmed within
       3 s (the page failed to load, or froze) gets a plain Android dialog instead, so a call can always be answered,
       declined or ended. */
    private final java.util.Set<String> shownCalls = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private final java.util.Map<String, android.app.AlertDialog> fallbackDialogs = new java.util.HashMap<>();
    private final java.util.Map<String, String> callStates = new java.util.HashMap<>();
    private final java.util.Map<String, String> callNumbers = new java.util.HashMap<>();
    private final java.util.Set<String> fallbackScheduled = new java.util.HashSet<>();

    private void watchCallShown(String id) {
        if (shownCalls.contains(id) || !fallbackScheduled.add(id)) return;
        keys.postDelayed(() -> {
            String st = callStates.get(id);
            if (shownCalls.contains(id) || st == null || "disconnected".equals(st) || "disconnecting".equals(st)) return;
            showFallbackCall(id);
        }, 3000);
    }

    private void showFallbackCall(String id) {
        android.app.AlertDialog old = fallbackDialogs.remove(id);
        if (old != null) old.dismiss();
        String st = callStates.get(id), number = callNumbers.get(id);
        boolean ringing = "ringing".equals(st);
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this)
                .setTitle(ringing ? "Incoming call" : "Call")
                .setMessage(number == null ? "" : number)
                .setCancelable(false);
        if (ringing) {
            b.setPositiveButton("Answer", (d, w) -> { CallService.act(id, "answer", ""); fallbackDialogs.remove(id); if (!shownCalls.contains(id)) keys.postDelayed(() -> showFallbackCall(id), 500); });
            b.setNegativeButton("Decline", (d, w) -> { CallService.act(id, "reject", ""); fallbackDialogs.remove(id); });
        } else {
            b.setNegativeButton("End call", (d, w) -> { CallService.act(id, "hangup", ""); fallbackDialogs.remove(id); });
        }
        try { android.app.AlertDialog dialog = b.show(); fallbackDialogs.put(id, dialog); } catch (Exception ignored) { }
    }

    // A call's state from CallService: to the page, plus the lock-screen and proximity handling around calls.
    private void onCallReport(String json, boolean anyLive) {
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
                if (fallbackDialogs.containsKey(id) && !"ringing".equals(st)) showFallbackCall(id);
                watchCallShown(id);
            }
        } catch (Exception ignored) { }
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(anyLive); setTurnScreenOn(anyLive); }
        else if (anyLive) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        updateProximity();
    }

    @SuppressWarnings("WakelockTimeout")
    private void updateProximity() {
        boolean wanted = CallService.onEarpiece();
        try {
            if (proximityLock == null) {
                android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm == null || !pm.isWakeLockLevelSupported(android.os.PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return;
                proximityLock = pm.newWakeLock(android.os.PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "gingerbread:incall");
            }
            if (wanted && !proximityLock.isHeld()) proximityLock.acquire();
            else if (!wanted && proximityLock.isHeld()) proximityLock.release();
        } catch (Exception ignored) { }
    }

    // A "tel:" link or the dial pad opened by another app: the Gingerbread dial pad with the number filled in.
    private boolean handleDialIntent(Intent intent) {
        if (intent == null || web == null) return false;
        String action = intent.getAction();
        if (!Intent.ACTION_DIAL.equals(action) && !Intent.ACTION_VIEW.equals(action)) return false;
        Uri data = intent.getData();
        String number = data != null && "tel".equals(data.getScheme()) ? data.getSchemeSpecificPart() : "";
        org.json.JSONObject arg = new org.json.JSONObject();
        try { arg.put("number", number == null ? "" : number); } catch (Exception ignored) { }
        web.evaluateJavascript("window.gbOpenDialer && window.gbOpenDialer(" + arg + ".number)", null);
        intent.setAction(Intent.ACTION_MAIN);
        return true;
    }

    // Calls the number straight away once the call permission is allowed; otherwise opens the phone's dialer with it.
    // As the default phone app the call goes through Android's Telecom and comes back on the Gingerbread call screen.
    private void placeCall(String number) {
        String digits = number == null ? "" : number.replaceAll("[^0-9+*#,;]", "");
        if (digits.isEmpty()) return;
        Uri tel = Uri.fromParts("tel", digits, null);
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            // Not the default phone app yet: ask first (once per run), so the call shows on the launcher's call screen
            // and not on the phone maker's. The call goes ahead whatever the answer (onActivityResult).
            if (!isDefaultDialer() && !askedDialerForCall) {
                askedDialerForCall = true;
                askedDialer = true;
                callAfterDialerAsk = digits;
                if (askDefaultDialer(false)) return;
                callAfterDialerAsk = null;
            }
            if (isDefaultDialer()) {
                try {
                    ((TelecomManager) getSystemService(Context.TELECOM_SERVICE)).placeCall(tel, new Bundle());
                    return;
                } catch (Exception ignored) { }
            }
            startSafely(new Intent(Intent.ACTION_CALL, tel));
            return;
        }
        pendingCall = digits;
        requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, CALL_REQUEST);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == SMS_PERMISSION_REQUEST) {
            tellPageInbox();
            return;
        }
        if (requestCode == PHONE_DATA_REQUEST) {
            if (web != null) web.evaluateJavascript("window.gbRealPhoneChanged && window.gbRealPhoneChanged()", null);
            return;
        }
        if (requestCode == SEND_SMS_REQUEST) {
            boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            java.util.List<String[]> waiting = new java.util.ArrayList<>(pendingSms);
            pendingSms.clear();
            for (String[] sms : waiting) {
                if (ok) sendSmsNow(sms[0], sms[1], sms[2]);
                else tellPageSms(sms[2], "failed");
            }
            return;
        }
        if (requestCode == STORAGE_REQUEST) {
            String[] d = pendingDownload;
            pendingDownload = null;
            if (d == null) return;
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startDownload(d[0], d[1], d[2], d[3]);
            else Toast.makeText(this, "Storage permission is needed to download files", Toast.LENGTH_LONG).show();
            return;
        }
        if (requestCode == VOICE_PERMISSION_REQUEST) {
            String language = pendingVoiceLanguage;
            pendingVoiceLanguage = null;
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startRecognizer(language);
            else voiceEnded();
            return;
        }
        if (requestCode == GEO_PERMISSION_REQUEST) {
            boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            if (pendingGeo != null) pendingGeo.invoke(pendingGeoOrigin, ok, false);
            pendingGeo = null; pendingGeoOrigin = null;
            return;
        }
        if (requestCode == WIFI_SCAN_REQUEST) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) wifiScan();
            tellPageWifiList();
            return;
        }
        if (requestCode == CALL_REQUEST) {
            String number = pendingCall;
            pendingCall = null;
            if (number == null) return;
            Uri tel = Uri.fromParts("tel", number, null);
            boolean allowed = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            if (allowed) { placeCall(number); return; }
            if (!isDefaultDialer()) startSafely(new Intent(Intent.ACTION_DIAL, tel));
            return;
        }
        if (requestCode != CAMERA_REQUEST || pendingCamera == null) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            pendingCamera.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
        } else {
            pendingCamera.deny();
            Toast.makeText(this, "Camera permission is needed for the live camera", Toast.LENGTH_LONG).show();
        }
        pendingCamera = null;
    }

    // Leaving the launcher releases the camera; coming back lets the Camera app take it again.
    @Override
    protected void onPause() {
        keys.removeCallbacks(trafficCheck);
        if (recognizer != null) recognizer.cancel();
        if (realWeb != null) realWeb.onPause();
        if (web != null) web.evaluateJavascript("window.gbOnPause && window.gbOnPause()", null);
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.evaluateJavascript("window.gbOnResume && window.gbOnResume()", null);
        if (realWeb != null) realWeb.onResume();
        offerDefaults();
        offerNotificationAccess();
        NotifyService current = NotifyService.current;
        if (current != null && NotifyService.sink != null) NotifyService.sink.notes(current.json());
        tellPageWifi();
        tellPagePhone();
        lastMobileBytes = -1;
        keys.removeCallbacks(trafficCheck);
        keys.post(trafficCheck);
        if (web != null) web.evaluateJavascript("window.gbRealAlarm && window.gbRealAlarm(" + alarmSet() + ")", null);
    }

    // A JPEG from the Gingerbread Camera into the phone's gallery (Pictures/Gingerbread).
    private boolean savePicture(byte[] jpeg) {
        String name = "IMG_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".jpg";
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver resolver = getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Gingerbread");
                values.put(MediaStore.Images.Media.IS_PENDING, 1);
                Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (uri == null) return false;
                try (OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null) return false;
                    out.write(jpeg);
                }
                values.clear();
                values.put(MediaStore.Images.Media.IS_PENDING, 0);
                resolver.update(uri, values, null, null);
                return true;
            }
            // Android 9 and older: ask once for storage, then write the file and announce it to the gallery.
            if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, CAMERA_REQUEST + 1));
                return false;
            }
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Gingerbread");
            if (!dir.exists() && !dir.mkdirs()) return false;
            File file = new File(dir, name);
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(jpeg);
            }
            sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(file)));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void hideStatusBar() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(true);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            // Sticky immersive: a swipe from the top shows Android's bar see-through for a moment instead of pulling
            // its notification shade down over the launcher.
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideStatusBar();
    }

    // The phone's Home button while the launcher is already open: go to the simulator's home screen.
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra(EXTRA_CALL, false)) { CallService.reportAll(); return; }
        if (handleDialIntent(intent)) return;
        pressKey(".touch-home");
    }

    /* The phone's own keys drive the simulator (a Galaxy J7 Prime 2 has Recents, Home and Back, and no Menu key):
       a tap on Back is the Gingerbread Back key, holding Back is the Gingerbread Menu key, and a Menu key, where a
       phone has one, is Menu too. Recents stays the phone's own. A launcher never closes itself on Back. */
    private boolean backHeld;
    // Two quick Back presses open the Gingerbread recent apps, so a single Back waits this long for a second one.
    private static final long DOUBLE_BACK_MS = 300;
    private boolean backWaiting;
    private final Runnable singleBack = () -> { backWaiting = false; pressKey(".touch-back"); };

    private void openRecents() {
        // 2.1 opens its RecentApplicationsDialog through window.gbxRecents; 2.3.6 takes a data-action="recent" click.
        if (web != null) web.evaluateJavascript("(function(){if(window.gbxRecents){window.gbxRecents();return;}var s=document.querySelector('#screen');if(!s)return;var b=document.createElement('button');b.hidden=true;b.dataset.action='recent';s.appendChild(b);b.click();b.remove();})()", null);
    }

    private void backTapped() {
        if (backWaiting) {
            keys.removeCallbacks(singleBack);
            backWaiting = false;
            openRecents();
            return;
        }
        backWaiting = true;
        keys.postDelayed(singleBack, DOUBLE_BACK_MS);
    }

    // A key of the simulator: versions 4.0.4 and later take it through window.launcherKey (launcher-mode.js),
    // 2.1 and 2.3.6 through their on-screen key's button.
    private void pressKey(String selector) {
        String name = selector.replace(".touch-", "");
        if (web != null) web.evaluateJavascript("(function(){if('" + name + "'==='back'&&window.apkKeyboardBack&&window.apkKeyboardBack())return;if(window.launcherKey&&window.launcherKey('" + name + "'))return;var k=document.querySelector('" + selector + "');if(k&&!k.disabled)k.click();})()", null);
    }

    // Back and Menu come here before the WebView, so a page that is focused cannot swallow them.
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_MENU) {
            return event.dispatch(this, getWindow().getDecorView().getKeyDispatcherState(), this);
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.getRepeatCount() == 0) { backHeld = false; event.startTracking(); }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            backHeld = true;
            pressKey(".touch-menu");
            if (web != null) web.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            return true;
        }
        return super.onKeyLongPress(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (!backHeld && !event.isCanceled()) backTapped();
            backHeld = false;
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            pressKey(".touch-menu");
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        backTapped();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (web != null) web.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        if (CallService.sink != null) CallService.sink = null;
        NotifyService.sink = null;
        NotifyService.inboxChanged = null;
        if (recognizer != null) { recognizer.destroy(); recognizer = null; }
        if (realWeb != null) { realWeb.destroy(); realWeb = null; }
        if (proximityLock != null && proximityLock.isHeld()) proximityLock.release();
        if (packageReceiver != null) unregisterReceiver(packageReceiver);
        if (statusReceiver != null) unregisterReceiver(statusReceiver);
        if (signalListener != null) {
            TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) tm.listen(signalListener, PhoneStateListener.LISTEN_NONE);
        }
        if (cellCallback != null) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            try { if (cm != null) cm.unregisterNetworkCallback(cellCallback); } catch (RuntimeException ignored) { }
        }
        if (wifiCallback != null) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            try { if (cm != null) cm.unregisterNetworkCallback(wifiCallback); } catch (RuntimeException ignored) { }
        }
        try { if (downloadReceiver != null) unregisterReceiver(downloadReceiver); } catch (RuntimeException ignored) { }
        try { if (smsSentReceiver != null) unregisterReceiver(smsSentReceiver); } catch (RuntimeException ignored) { }
        if (web != null) web.destroy();
        super.onDestroy();
    }

    // ---- Real web (Browser and Maps) -----------------------------------------------------------------------------------
    @SuppressLint("SetJavaScriptEnabled")
    private void ensureRealWeb() {
        if (realWeb != null) return;
        realWeb = new WebView(this);
        realWeb.setBackgroundColor(Color.WHITE);
        WebSettings s = realWeb.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setGeolocationEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(realWeb, true);
        realWeb.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                String scheme = url.getScheme() == null ? "" : url.getScheme().toLowerCase(Locale.ROOT);
                if (scheme.equals("http") || scheme.equals("https")) return false;
                if (scheme.equals("intent")) {
                    try {
                        Intent intent = Intent.parseUri(url.toString(), Intent.URI_INTENT_SCHEME);
                        intent.addCategory(Intent.CATEGORY_BROWSABLE);
                        intent.setComponent(null);
                        intent.setSelector(null);
                        if (intent.resolveActivity(getPackageManager()) != null) { startActivity(intent); return true; }
                        String fallback = intent.getStringExtra("browser_fallback_url");
                        if (fallback != null && fallback.startsWith("http")) view.loadUrl(fallback);
                    } catch (Exception ignored) { }
                    return true;
                }
                startSafely(new Intent(Intent.ACTION_VIEW, url));
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) { realProgress = 10; tellPageWeb(); }

            @Override
            public void onPageFinished(WebView view, String url) { realProgress = 100; tellPageWeb(); }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) { tellPageWeb(); }
        });
        realWeb.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int progress) { realProgress = progress; tellPageWeb(); }

            @Override
            public void onReceivedTitle(WebView view, String title) { tellPageWeb(); }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, android.webkit.GeolocationPermissions.Callback callback) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    callback.invoke(origin, true, false);
                    return;
                }
                pendingGeo = callback; pendingGeoOrigin = origin;
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, GEO_PERMISSION_REQUEST);
            }
        });
        realWeb.setDownloadListener((url, agent, disposition, mime, length) -> startDownload(url, agent, disposition, mime));
        realWeb.setVisibility(View.INVISIBLE);
        stage.addView(realWeb, new android.widget.FrameLayout.LayoutParams(1, 1));
    }

    private void tellPageWeb() {
        if (realWeb == null || web == null) return;
        realBack = realWeb.canGoBack();
        realForward = realWeb.canGoForward();
        try {
            JSONObject state = new JSONObject().put("url", realWeb.getUrl() == null ? "" : realWeb.getUrl())
                    .put("title", realWeb.getTitle() == null ? "" : realWeb.getTitle()).put("progress", realProgress)
                    .put("back", realBack).put("forward", realForward);
            web.evaluateJavascript("window.gbRealWebState && window.gbRealWebState(" + state + ")", null);
        } catch (Exception ignored) { }
    }

    // x, y, width and height are CSS pixels of the simulator page; the page is laid out at the screen's density.
    private void placeRealWeb(double x, double y, double width, double height, boolean visible) {
        if (realWeb == null) return;
        float density = getResources().getDisplayMetrics().density;
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                Math.max(1, (int) Math.round(width * density)), Math.max(1, (int) Math.round(height * density)));
        lp.leftMargin = (int) Math.round(x * density);
        lp.topMargin = (int) Math.round(y * density);
        realWeb.setLayoutParams(lp);
        realWeb.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        if (!visible && realWeb.hasFocus()) web.requestFocus();
    }

    // ---- Messaging and email inboxes ------------------------------------------------------------------------------------
    private void tellPageInbox() {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.gbRealInboxChanged && window.gbRealInboxChanged()", null); });
    }

    // The phone's recent texts (newest first): id, address, contact name, body, date, type (1 received, 2 sent), read.
    private String smsJson() {
        if (checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return "[]";
        org.json.JSONArray list = new org.json.JSONArray();
        java.util.Map<String, String> names = new java.util.HashMap<>();
        boolean contacts = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        try (android.database.Cursor c = getContentResolver().query(android.provider.Telephony.Sms.CONTENT_URI,
                new String[]{"_id", "address", "body", "date", "type", "read"}, "type IN (1,2)", null, "date DESC")) {
            while (c != null && c.moveToNext() && list.length() < 400) {
                String address = c.getString(1) == null ? "" : c.getString(1);
                String name = names.get(address);
                if (name == null) { name = contacts ? contactName(address) : ""; names.put(address, name); }
                list.put(new JSONObject().put("id", c.getLong(0)).put("address", address).put("name", name)
                        .put("body", c.getString(2) == null ? "" : c.getString(2)).put("date", c.getLong(3)).put("type", c.getInt(4)).put("read", c.getInt(5) == 1));
            }
        } catch (Exception ignored) { }
        return list.toString();
    }

    private String contactName(String address) {
        if (address.isEmpty()) return "";
        try (android.database.Cursor c = getContentResolver().query(Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address)),
                new String[]{android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0) == null ? "" : c.getString(0);
        } catch (Exception ignored) { }
        return "";
    }

    // ---- Real downloads, contacts, call log and text messages -----------------------------------------------------------
    private void watchDownloadsAndSms() {
        downloadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                long id = intent.getLongExtra(android.app.DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (!ourDownloads().contains(String.valueOf(id))) return;
                tellPageDownloads(id);
            }
        };
        smsSentReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String token = intent.getStringExtra("token");
                tellPageSms(token, getResultCode() == Activity.RESULT_OK ? "sent" : "failed");
                keys.postDelayed(MainActivity.this::tellPageInbox, 800);
            }
        };
        IntentFilter dl = new IntentFilter(android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        IntentFilter sent = new IntentFilter(SMS_SENT);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(downloadReceiver, dl, Context.RECEIVER_EXPORTED);
            registerReceiver(smsSentReceiver, sent, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(downloadReceiver, dl);
            registerReceiver(smsSentReceiver, sent);
        }
    }

    private java.util.Set<String> ourDownloads() {
        return new java.util.HashSet<>(getSharedPreferences("launcher", MODE_PRIVATE).getStringSet("downloads", new java.util.HashSet<>()));
    }

    private void saveDownloads(java.util.Set<String> ids) {
        getSharedPreferences("launcher", MODE_PRIVATE).edit().putStringSet("downloads", ids).apply();
    }

    // A file the Browser's page asked to download: Android's download manager saves it to Download/, with its own
    // notification, and the Gingerbread Downloads app lists it.
    private void startDownload(String url, String agent, String disposition, String mime) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            Toast.makeText(this, "This file cannot be downloaded", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT <= 28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = new String[]{url, agent, disposition, mime};
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, STORAGE_REQUEST);
            return;
        }
        try {
            String name = android.webkit.URLUtil.guessFileName(url, disposition, mime);
            android.app.DownloadManager.Request request = new android.app.DownloadManager.Request(Uri.parse(url));
            if (mime != null && !mime.isEmpty()) request.setMimeType(mime);
            String cookies = android.webkit.CookieManager.getInstance().getCookie(url);
            if (cookies != null) request.addRequestHeader("Cookie", cookies);
            if (agent != null) request.addRequestHeader("User-Agent", agent);
            request.setTitle(name);
            request.setDescription(Uri.parse(url).getHost());
            request.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            if (Build.VERSION.SDK_INT < 29) request.allowScanningByMediaScanner();
            android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            long id = dm.enqueue(request);
            java.util.Set<String> ids = ourDownloads();
            ids.add(String.valueOf(id));
            saveDownloads(ids);
            getSharedPreferences("launcher", MODE_PRIVATE).edit().putString("download-url-" + id, url).apply();
            Toast.makeText(this, "Starting download…", Toast.LENGTH_SHORT).show();
            tellPageDownloads(-1);
        } catch (Exception e) {
            Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show();
        }
    }

    private void tellPageDownloads(long finished) {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.gbRealDownloads && window.gbRealDownloads(" + finished + ")", null); });
    }

    // The launcher's downloads, newest first: id, title, domain (or address), size, status, mime, time.
    private String downloadsJson() {
        JSONArray list = new JSONArray();
        java.util.Set<String> ids = ourDownloads();
        if (ids.isEmpty()) return "[]";
        long[] arr = new long[ids.size()];
        int i = 0;
        for (String id : ids) { try { arr[i++] = Long.parseLong(id); } catch (NumberFormatException ignored) { } }
        android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        java.util.Set<String> alive = new java.util.HashSet<>();
        try (android.database.Cursor c = dm.query(new android.app.DownloadManager.Query().setFilterById(java.util.Arrays.copyOf(arr, i)))) {
            while (c != null && c.moveToNext()) {
                long id = c.getLong(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_ID));
                int status = c.getInt(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS));
                String state = status == android.app.DownloadManager.STATUS_SUCCESSFUL ? "success" : status == android.app.DownloadManager.STATUS_FAILED ? "failed"
                        : status == android.app.DownloadManager.STATUS_RUNNING ? "running" : "queued";
                String uri = c.getString(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_URI));
                String host = uri == null ? "" : Uri.parse(uri).getHost();
                long total = c.getLong(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                long done = c.getLong(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                list.put(new JSONObject().put("id", id).put("title", c.getString(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_TITLE)))
                        .put("domain", host == null ? "" : host).put("size", Math.max(total, done)).put("done", done).put("status", state)
                        .put("mime", c.getString(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_MEDIA_TYPE)))
                        .put("time", c.getLong(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP))));
                alive.add(String.valueOf(id));
            }
        } catch (Exception ignored) { }
        if (alive.size() != ids.size()) saveDownloads(alive);   // removed in Android's own Downloads
        return list.toString();
    }

    private void openDownload(long id) {
        android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        Uri uri = dm.getUriForDownloadedFile(id);
        if (uri == null) { Toast.makeText(this, "The file is not available", Toast.LENGTH_SHORT).show(); return; }
        String mime = dm.getMimeTypeForDownloadedFile(id);
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime == null ? "*/*" : mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(view); } catch (ActivityNotFoundException e) { Toast.makeText(this, "No app can open this file", Toast.LENGTH_SHORT).show(); }
    }

    // The phone's contacts with a number: id, name, number, starred.
    private String contactsJson() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "[]";
        JSONArray list = new JSONArray();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        try (android.database.Cursor c = getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.CONTACT_ID, android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, android.provider.ContactsContract.CommonDataKinds.Phone.STARRED,
                        android.provider.ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY},
                null, null, android.provider.ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")) {
            while (c != null && c.moveToNext() && list.length() < 3000) {
                long id = c.getLong(0);
                if (!seen.add(id)) continue;
                String number = c.getString(2);
                if (number == null || number.trim().isEmpty()) { seen.remove(id); continue; }
                list.put(new JSONObject().put("id", id).put("name", c.getString(1) == null ? number : c.getString(1)).put("phone", number).put("starred", c.getInt(3) == 1));
            }
        } catch (Exception ignored) { }
        return list.toString();
    }

    // The phone's call log, newest first: number, name, type (incoming / outgoing / missed), date, duration (s).
    private String callLogJson() {
        if (checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return "[]";
        JSONArray list = new JSONArray();
        try (android.database.Cursor c = getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,
                new String[]{android.provider.CallLog.Calls._ID, android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.CACHED_NAME,
                        android.provider.CallLog.Calls.TYPE, android.provider.CallLog.Calls.DATE, android.provider.CallLog.Calls.DURATION},
                null, null, android.provider.CallLog.Calls.DATE + " DESC")) {
            while (c != null && c.moveToNext() && list.length() < 300) {
                int t = c.getInt(3);
                String type = t == android.provider.CallLog.Calls.OUTGOING_TYPE ? "outgoing" : t == android.provider.CallLog.Calls.INCOMING_TYPE ? "incoming" : "missed";
                list.put(new JSONObject().put("id", c.getLong(0)).put("number", c.getString(1) == null ? "" : c.getString(1)).put("name", c.getString(2) == null ? "" : c.getString(2))
                        .put("type", type).put("date", c.getLong(4)).put("duration", c.getLong(5)));
            }
        } catch (Exception ignored) { }
        return list.toString();
    }

    @SuppressWarnings("deprecation")
    private void sendSmsNow(String address, String body, String token) {
        try {
            android.telephony.SmsManager sms = Build.VERSION.SDK_INT >= 31 ? getSystemService(android.telephony.SmsManager.class) : android.telephony.SmsManager.getDefault();
            java.util.ArrayList<String> parts = sms.divideMessage(body);
            java.util.ArrayList<android.app.PendingIntent> sent = new java.util.ArrayList<>();
            for (int i = 0; i < parts.size(); i++) {
                Intent done = new Intent(SMS_SENT).setPackage(getPackageName()).putExtra("token", token);
                // Only the last part reports back, so one message gives one answer.
                sent.add(i == parts.size() - 1 ? android.app.PendingIntent.getBroadcast(this, (int) (System.nanoTime() & 0x7fffffff), done,
                        android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT) : null);
            }
            if (parts.size() > 1) sms.sendMultipartTextMessage(address, null, parts, sent, null);
            else sms.sendTextMessage(address, null, body, sent.get(0), null);
        } catch (Exception e) {
            tellPageSms(token, "failed");
        }
    }

    private void tellPageSms(String token, String state) {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.gbRealSmsState && window.gbRealSmsState(" + JSONObject.quote(token == null ? "" : token) + "," + JSONObject.quote(state) + ")", null); });
    }

    // ---- Voice Search -------------------------------------------------------------------------------------------------
    private void startRecognizer(String language) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingVoiceLanguage = language == null ? "" : language;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, VOICE_PERMISSION_REQUEST);
            return;
        }
        try {
            if (recognizer == null) {
                recognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
                recognizer.setRecognitionListener(new android.speech.RecognitionListener() {
                    private long lastLevel;
                    @Override public void onReadyForSpeech(Bundle params) { voiceState("listening"); }
                    @Override public void onBeginningOfSpeech() { voiceState("speech"); }
                    // The microphone's loudness (about -2 to 10 dB) for the Voice Search mic icon, ten times a second.
                    @Override public void onRmsChanged(float rmsdB) {
                        long now = android.os.SystemClock.uptimeMillis();
                        if (now - lastLevel < 90 || web == null) return;
                        lastLevel = now;
                        float level = Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f));
                        web.evaluateJavascript("window.apkVoiceLevel && window.apkVoiceLevel(" + level + ")", null);
                    }
                    @Override public void onBufferReceived(byte[] buffer) { }
                    @Override public void onEndOfSpeech() { voiceState("working"); }
                    @Override public void onPartialResults(Bundle partialResults) { }
                    @Override public void onEvent(int eventType, Bundle params) { }
                    @Override public void onError(int error) { voiceEnded(); }
                    @Override public void onResults(Bundle results) {
                        java.util.ArrayList<String> words = results.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                        String heard = words == null || words.isEmpty() ? "" : words.get(0);
                        if (web != null && !heard.isEmpty()) web.evaluateJavascript("window.apkHeard && window.apkHeard(" + JSONObject.quote(heard) + ")", null);
                        else voiceEnded();
                    }
                });
            } else {
                recognizer.cancel();
            }
            Intent ask = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            if (language != null && !language.isEmpty()) ask.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, language);
            recognizer.startListening(ask);
        } catch (Exception e) {
            voiceEnded();
        }
    }

    private void voiceState(String state) {
        if (web != null) web.evaluateJavascript("window.apkVoiceState && window.apkVoiceState(" + JSONObject.quote(state) + ")", null);
    }

    private void voiceEnded() {
        if (web != null) web.evaluateJavascript("window.apkVoiceEnded && window.apkVoiceEnded()", null);
    }

    // ---- Messages and email in the simulator's shade --------------------------------------------------------------------
    // Asks once, after the default Home app question, for Notification access (Android's own settings screen).
    private void offerNotificationAccess() {
        if (NotifyService.allowed(this) || !isDefaultHome()) return;
        android.content.SharedPreferences prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        if (prefs.getBoolean("askedNotifyAccess", false)) return;
        prefs.edit().putBoolean("askedNotifyAccess", true).apply();
        new android.app.AlertDialog.Builder(this)
                .setTitle("Messages and email")
                .setMessage("Let Gingerbread Launcher show your text messages and emails in its status bar and notification shade? On the next screen, turn on Notification access for Gingerbread Launcher.")
                .setPositiveButton("Allow", (d, w) -> startSafely(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
                .setNegativeButton("Not now", null)
                .show();
    }

    private void startSafely(Intent intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "App not found", Toast.LENGTH_SHORT).show();
        }
    }

    // "com.example/.Main" -> "com.example__.Main.png": the icon's file name under /assets/site/real-icon/.
    static String iconFile(String component) {
        return component.replace("/", "__") + ".png";
    }

    // An app's icon from "<package>__<activity>" (or "<package>/<activity>"); the app's own icon if the activity is gone.
    private Drawable appIcon(String component) {
        String c = component.contains("/") ? component : component.replaceFirst("__", "/");
        ComponentName cn = ComponentName.unflattenFromString(c);
        if (cn == null) return null;
        try { return getPackageManager().getActivityIcon(cn); } catch (Exception e) { /* try the package */ }
        try { return getPackageManager().getApplicationIcon(cn.getPackageName()); } catch (Exception e) { return null; }
    }

    private static byte[] iconPng(Drawable icon) {
        Bitmap bitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        icon.setBounds(0, 0, ICON_PX, ICON_PX);
        icon.draw(canvas);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        bitmap.recycle();
        return out.toByteArray();
    }

    // Serves one app's launcher icon as a 96 px PNG for /assets/site/real-icon/<file>.
    private WebResourceResponse appIconResponse(String path) {
        try {
            String name = Uri.decode(path);
            if (!name.endsWith(".png")) return null;
            Drawable icon = appIcon(name.substring(0, name.length() - 4));
            if (icon == null) return null;
            java.util.Map<String, String> headers = new java.util.HashMap<>();
            headers.put("Cache-Control", "max-age=86400");
            headers.put("Access-Control-Allow-Origin", "*");
            return new WebResourceResponse("image/png", null, 200, "OK", headers, new java.io.ByteArrayInputStream(iconPng(icon)));
        } catch (Exception e) {
            return null;
        }
    }

    // A version page with the launcher's add-ons: launcher-apk.js first (it skips the boot animation), then
    // launcher-mode.css and launcher-mode.js after the page's own deferred scripts.
    private WebResourceResponse launcherPage(String version) {
        try (java.io.InputStream in = getAssets().open("site/versions/" + version + "/index.html")) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            for (int n; (n = in.read(chunk)) > 0; ) buf.write(chunk, 0, n);
            String html = buf.toString("UTF-8");
            html = html.replaceFirst("(?i)<head>", "<head><script src=\"../../launcher-apk.js\"></script>");
            int end = html.toLowerCase(java.util.Locale.ROOT).lastIndexOf("</body>");
            String tail = "<link rel=\"stylesheet\" href=\"../../launcher-mode.css\"><script defer src=\"../../launcher-mode.js\"></script>";
            html = end >= 0 ? html.substring(0, end) + tail + html.substring(end) : html + tail;
            java.util.Map<String, String> headers = new java.util.HashMap<>();
            headers.put("Cache-Control", "no-cache");
            return new WebResourceResponse("text/html", "UTF-8", 200, "OK", headers, new java.io.ByteArrayInputStream(html.getBytes("UTF-8")));
        } catch (Exception e) {
            return null;
        }
    }

    private static String iconData(Drawable drawable) {
        Bitmap bitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, ICON_PX, ICON_PX);
        drawable.draw(canvas);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        bitmap.recycle();
        return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    /** window.AndroidLauncher in the page. Methods run on a background thread. */
    private class Bridge {
        @JavascriptInterface
        public String apps() {
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> found = pm.queryIntentActivities(main, 0);
            JSONArray list = new JSONArray();
            for (ResolveInfo info : found) {
                String pkg = info.activityInfo.packageName;
                if (pkg.equals(getPackageName())) continue;
                try {
                    JSONObject app = new JSONObject();
                    app.put("id", "real:" + pkg + "/" + info.activityInfo.name);
                    app.put("label", String.valueOf(info.loadLabel(pm)));
                    app.put("file", iconFile(pkg + "/" + info.activityInfo.name));
                    list.put(app);
                } catch (Exception ignored) {
                    // Skip an app whose label or icon cannot be read.
                }
            }
            return list.toString();
        }

        // Launcher settings: the Android version, and the default Home / phone app.
        @JavascriptInterface
        public String version() {
            return getSharedPreferences("launcher", MODE_PRIVATE).getString("version", "2.3.6");
        }

        @JavascriptInterface
        public void setVersion(String version) {
            if (!java.util.Arrays.asList(VERSIONS).contains(version)) return;
            getSharedPreferences("launcher", MODE_PRIVATE).edit().putString("version", version).apply();
            runOnUiThread(() -> { if (web != null) web.loadUrl(startUrl()); });
        }

        // An app's icon as a data: address, for an <img> that could not load /real-icon/.
        @JavascriptInterface
        public String iconData(String component) {
            try {
                Drawable icon = appIcon(component);
                return icon == null ? "" : "data:image/png;base64," + Base64.encodeToString(iconPng(icon), Base64.NO_WRAP);
            } catch (Exception e) {
                return "";
            }
        }

        // The microphone of a Google search bar: Android's speech recognition ("Speak now"). False when the phone has none.
        @JavascriptInterface
        public boolean listen(String language) {
            Intent ask = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            if (language != null && !language.isEmpty()) ask.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, language);
            if (ask.resolveActivity(getPackageManager()) == null) return false;
            runOnUiThread(() -> { try { startActivityForResult(ask, VOICE_REQUEST); } catch (Exception ignored) { } });
            return true;
        }

        @JavascriptInterface
        public String defaults() {
            return "{\"home\":" + isDefaultHome() + ",\"phone\":" + isDefaultDialer() + "}";
        }

        @JavascriptInterface
        public void makeDefault(String which) {
            runOnUiThread(() -> {
                if ("home".equals(which)) askDefaultHome();
                else if (isDefaultDialer()) Toast.makeText(MainActivity.this, "Gingerbread Launcher is the Phone app", Toast.LENGTH_SHORT).show();
                else { askedDialer = true; dialerAskExplicit = true; askDefaultDialer(true); }
            });
        }

        @JavascriptInterface
        public void launch(String component) {
            runOnUiThread(() -> {
                ComponentName name = ComponentName.unflattenFromString(component);
                if (name == null) return;
                Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(name);
                intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startSafely(intent);
            });
        }

        @JavascriptInterface
        public String battery() {
            return "{\"level\":" + batteryLevel + ",\"charging\":" + batteryCharging + "}";
        }

        @JavascriptInterface
        public String phone() {
            return phoneJson();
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
        public boolean savePhoto(String dataUrl) {
            int comma = dataUrl == null ? -1 : dataUrl.indexOf(',');
            if (comma < 0 || !dataUrl.startsWith("data:image/jpeg;base64")) return false;
            try {
                return savePicture(Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT));
            } catch (IllegalArgumentException e) {
                return false;
            }
        }

        @JavascriptInterface
        public String wifiScan() {
            final String[] result = {"no"};
            final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            runOnUiThread(() -> { try { result[0] = MainActivity.this.wifiScan(); } catch (Exception e) { result[0] = "no"; } done.countDown(); });
            try { done.await(3, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            return result[0];
        }

        @JavascriptInterface
        public String wifiNetworks() {
            return wifiNetworksJson();
        }

        @JavascriptInterface
        public String wifiCurrent() {
            return MainActivity.this.wifiCurrent();
        }

        @JavascriptInterface
        public String wifiConnect(String name, String password) {
            return onUi(() -> MainActivity.this.wifiConnect(name, password));
        }

        @JavascriptInterface
        public String wifiForget(String name) {
            return onUi(() -> MainActivity.this.wifiForget(name));
        }

        private String onUi(java.util.concurrent.Callable<String> work) {
            final String[] result = {"no"};
            final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            runOnUiThread(() -> { try { result[0] = work.call(); } catch (Exception e) { result[0] = "no"; } done.countDown(); });
            try { done.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            return result[0];
        }

        @JavascriptInterface
        public String settings() {
            return settingsJson();
        }

        // Runs on the UI thread and waits for the answer, since some settings open Android's own pages.
        @JavascriptInterface
        public String setSetting(String key, String value) {
            final String[] result = {"no"};
            final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            runOnUiThread(() -> { try { result[0] = MainActivity.this.setSetting(key, value); } catch (Exception e) { result[0] = "no"; } done.countDown(); });
            try { done.await(3, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            return result[0];
        }

        // 'incall' when the call will show on the Gingerbread call screen (the launcher is the default phone app).
        @JavascriptInterface
        public String call(String number) {
            boolean ours = isDefaultDialer();
            runOnUiThread(() -> placeCall(number));
            return ours ? "incall" : "system";
        }

        @JavascriptInterface
        public String callAction(String id, String action, String value) {
            return onUi(() -> CallService.act(id, action, value));
        }

        // The page has put this call on its call screen.
        @JavascriptInterface
        public void callShown(String id) {
            shownCalls.add(id);
            runOnUiThread(() -> { android.app.AlertDialog dialog = fallbackDialogs.remove(id); if (dialog != null) dialog.dismiss(); });
        }

        @JavascriptInterface
        public String callNow() {
            runOnUiThread(CallService::reportAll);
            return "";
        }

        @JavascriptInterface
        public void openDialer() {
            runOnUiThread(() -> startSafely(new Intent(Intent.ACTION_DIAL)));
        }

        @JavascriptInterface
        public void webLoad(String url) {
            runOnUiThread(() -> { ensureRealWeb(); realProgress = 10; realWeb.loadUrl(url); });
        }

        @JavascriptInterface
        public void webPlace(double x, double y, double width, double height, boolean visible) {
            runOnUiThread(() -> placeRealWeb(x, y, width, height, visible));
        }

        @JavascriptInterface
        public boolean webBack() {
            boolean can = realBack;
            if (can) runOnUiThread(() -> { if (realWeb != null && realWeb.canGoBack()) realWeb.goBack(); });
            return can;
        }

        @JavascriptInterface
        public void webForward() {
            runOnUiThread(() -> { if (realWeb != null && realWeb.canGoForward()) realWeb.goForward(); });
        }

        @JavascriptInterface
        public void webReload() {
            runOnUiThread(() -> { if (realWeb != null) realWeb.reload(); });
        }

        @JavascriptInterface
        public void webStop() {
            runOnUiThread(() -> { if (realWeb != null) { realWeb.stopLoading(); realProgress = 100; tellPageWeb(); } });
        }

        @JavascriptInterface
        public void webClose() {
            runOnUiThread(() -> {
                if (realWeb == null) return;
                realWeb.setVisibility(View.INVISIBLE);
                realWeb.stopLoading();
                realWeb.loadUrl("about:blank");
                realWeb.clearHistory();
                realBack = false; realForward = false;
                web.requestFocus();
            });
        }

        @JavascriptInterface
        public boolean recognize(String language) {
            if (!android.speech.SpeechRecognizer.isRecognitionAvailable(MainActivity.this)) return false;
            runOnUiThread(() -> startRecognizer(language));
            return true;
        }

        @JavascriptInterface
        public String notifications() {
            NotifyService current = NotifyService.current;
            return current == null ? "[]" : current.json();
        }

        @JavascriptInterface
        public void openNotification(String key) {
            NotifyService current = NotifyService.current;
            if (current != null) runOnUiThread(() -> current.open(key));
        }

        @JavascriptInterface
        public void clearNotifications() {
            NotifyService current = NotifyService.current;
            if (current != null) runOnUiThread(current::clearShown);
        }

        @JavascriptInterface
        public boolean notificationAccess() {
            return NotifyService.allowed(MainActivity.this);
        }

        @JavascriptInterface
        public void askNotificationAccess() {
            runOnUiThread(() -> startSafely(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        }

        @JavascriptInterface
        public void cancelVoice() {
            runOnUiThread(() -> { if (recognizer != null) recognizer.cancel(); });
        }

        @JavascriptInterface
        public boolean smsAccess() {
            return checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void askSms() {
            runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.READ_SMS, Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE}, SMS_PERMISSION_REQUEST));
        }

        @JavascriptInterface
        public String smsList() {
            return smsJson();
        }

        // A reply goes out through the phone's own Messages app, with the text already typed in.
        @JavascriptInterface
        public void smsReply(String address, String body) {
            runOnUiThread(() -> startSafely(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(address))).putExtra("sms_body", body == null ? "" : body)));
        }

        @JavascriptInterface
        public String emails() {
            return NotifyService.emailHistory(MainActivity.this);
        }

        @JavascriptInterface
        public String downloads() {
            return downloadsJson();
        }

        @JavascriptInterface
        public void openDownload(String id) {
            runOnUiThread(() -> { try { MainActivity.this.openDownload(Long.parseLong(id)); } catch (NumberFormatException ignored) { } });
        }

        @JavascriptInterface
        public void removeDownloads(String idsCsv) {
            android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            java.util.Set<String> ids = ourDownloads();
            for (String id : (idsCsv == null ? "" : idsCsv).split(",")) {
                try { dm.remove(Long.parseLong(id.trim())); ids.remove(id.trim()); } catch (Exception ignored) { }
            }
            saveDownloads(ids);
        }

        @JavascriptInterface
        public void retryDownload(String id) {
            String url = getSharedPreferences("launcher", MODE_PRIVATE).getString("download-url-" + id, null);
            removeDownloads(id);
            if (url != null) runOnUiThread(() -> startDownload(url, null, null, null));
        }

        // A link the simulator's own pages want saved (the Browser's "Save link").
        @JavascriptInterface
        public void download(String url) {
            runOnUiThread(() -> startDownload(url, null, null, null));
        }

        @JavascriptInterface
        public boolean phoneDataAccess() {
            return checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void askPhoneData() {
            runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE}, PHONE_DATA_REQUEST));
        }

        @JavascriptInterface
        public String contacts() {
            return contactsJson();
        }

        @JavascriptInterface
        public String callLog() {
            return callLogJson();
        }

        // A text sent from Gingerbread Messaging: 'sending' (the answer comes through window.gbRealSmsState), or
        // 'asking' while Android asks for the Send SMS permission.
        @JavascriptInterface
        public String smsSend(String address, String body, String token) {
            if (address == null || address.trim().isEmpty() || body == null || body.isEmpty()) return "no";
            if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> {
                    pendingSms.add(new String[]{address, body, token});
                    if (pendingSms.size() == 1) requestPermissions(new String[]{Manifest.permission.SEND_SMS, Manifest.permission.READ_SMS, Manifest.permission.READ_CONTACTS}, SEND_SMS_REQUEST);
                });
                return "asking";
            }
            runOnUiThread(() -> sendSmsNow(address, body, token));
            return "sending";
        }

        @JavascriptInterface
        public void uninstallSelf() {
            runOnUiThread(() -> startSafely(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName()))));
        }

        @JavascriptInterface
        public void openBrowser() {
            runOnUiThread(() -> startSafely(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)));
        }
    }
}
