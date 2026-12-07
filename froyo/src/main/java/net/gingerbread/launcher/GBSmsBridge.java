package net.gingerbread.launcher;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.telephony.SmsManager;
import android.telephony.TelephonyManager;
import android.view.inputmethod.InputMethodManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import java.util.ArrayList;
import java.util.concurrent.Callable;

/* loaded from: classes2.dex */
public class GBSmsBridge {
    static final String SENT = "net.gingerbread.launcher.GB_SMS_SENT";
    final Activity activity;
    int next = 1;
    final WebView web;

    public GBSmsBridge(Activity activity, WebView webView) {
        this.activity = activity;
        this.web = webView;
        BroadcastReceiver broadcastReceiver = new BroadcastReceiver() { // from class: net.gingerbread.launcher.GBSmsBridge.1
            @Override // android.content.BroadcastReceiver
            public void onReceive(Context context, Intent intent) {
                final String valueOf = String.valueOf(intent.getStringExtra("id"));
                final boolean z = getResultCode() == -1;
                GBSmsBridge.this.web.post(new Runnable() { // from class: net.gingerbread.launcher.GBSmsBridge.1.1
                    @Override // java.lang.Runnable
                    public void run() {
                        GBSmsBridge.this.web.evaluateJavascript("window.gbSmsSent&&window.gbSmsSent(" + GBSmsBridge.quote(valueOf) + "," + z + ")", null);
                    }
                });
            }
        };
        IntentFilter intentFilter = new IntentFilter(SENT);
        if (Build.VERSION.SDK_INT >= 26) {
            if (android.os.Build.VERSION.SDK_INT >= 26) activity.registerReceiver(broadcastReceiver, intentFilter, null, null, 4); else activity.registerReceiver(broadcastReceiver, intentFilter, null, null);
        } else {
            activity.registerReceiver(broadcastReceiver, intentFilter);
        }
        try {
            final Handler handler = new Handler(Looper.getMainLooper());
            final Runnable runnable = new Runnable() { // from class: net.gingerbread.launcher.GBSmsBridge.2
                @Override // java.lang.Runnable
                public void run() {
                    GBSmsBridge.this.web.evaluateJavascript("window.gbRealInboxChanged && window.gbRealInboxChanged()", null);
                }
            };
            activity.getContentResolver().registerContentObserver(Uri.parse("content://sms"), true, new ContentObserver(handler) { // from class: net.gingerbread.launcher.GBSmsBridge.3
                @Override // android.database.ContentObserver
                public void onChange(boolean z) {
                    handler.removeCallbacks(runnable);
                    handler.postDelayed(runnable, 150L);
                }
            });
            activity.getContentResolver().registerContentObserver(Uri.parse("content://mms-sms"), true, new ContentObserver(handler) { // from class: net.gingerbread.launcher.GBSmsBridge.4
                @Override // android.database.ContentObserver
                public void onChange(boolean z) {
                    handler.removeCallbacks(runnable);
                    handler.postDelayed(runnable, 150L);
                }
            });
        } catch (Exception e) {
        }
        webView.postDelayed(new Runnable() { // from class: net.gingerbread.launcher.GBSmsBridge.5
            // The "Recents key" question is asked by the 2.2 theme (window.gbAskAccess), as a 2.2 dialog.
            @Override
            public void run() { }
        }, 9000L);
    }

    @JavascriptInterface
    public void hideKeyboard() {
        this.activity.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.GBSmsBridge.6
            @Override // java.lang.Runnable
            public void run() {
                try {
                    ((InputMethodManager) GBSmsBridge.this.activity.getSystemService("input_method")).hideSoftInputFromWindow(GBSmsBridge.this.web.getWindowToken(), 0);
                } catch (Exception e) {
                }
            }
        });
    }

    @JavascriptInterface
    public String carrier() {
        try {
            TelephonyManager telephonyManager = (TelephonyManager) this.activity.getSystemService("phone");
            String networkOperatorName = telephonyManager.getNetworkOperatorName();
            if (networkOperatorName == null || networkOperatorName.trim().isEmpty()) {
                networkOperatorName = telephonyManager.getSimOperatorName();
            }
            if (networkOperatorName == null || networkOperatorName.trim().isEmpty()) {
                return telephonyManager.getSimState() == 1 ? "No SIM card" : "No service";
            }
            return networkOperatorName.trim();
        } catch (Exception e) {
            return "";
        }
    }

    @JavascriptInterface
    public boolean keysOn() {
        return GBKeyService.enabled(this.activity);
    }

    @JavascriptInterface
    public boolean realPowerMenu() {
        return GBKeyService.realPowerMenu();
    }

    @JavascriptInterface
    public boolean airplane() {
        return GBKeyService.airplane();
    }

    @JavascriptInterface
    public boolean secureSettings() {
        return Compat.granted(this.activity, "android.permission.WRITE_SECURE_SETTINGS");
    }

    void mailAsync(final String str, final Callable<String> callable) {
        new Thread(new Runnable() { // from class: net.gingerbread.launcher.GBSmsBridge.7
            @Override // java.lang.Runnable
            public void run() {
                String result;
                try {
                    result = (String) callable.call();
                } catch (Exception e) {
                    result = "{\"ok\":false,\"error\":\"failed\"}";
                }
                final String str2 = result;
                GBSmsBridge.this.web.post(new Runnable() { // from class: net.gingerbread.launcher.GBSmsBridge.7.1
                    @Override // java.lang.Runnable
                    public void run() {
                        GBSmsBridge.this.web.evaluateJavascript("window.gbMail&&window.gbMail(" + GBSmsBridge.quote(str) + "," + str2 + ")", null);
                    }
                });
            }
        }).start();
    }

    @JavascriptInterface
    public void mailSignIn(final String str, final String str2, final String str3) {
        mailAsync(str, new Callable<String>() { // from class: net.gingerbread.launcher.GBSmsBridge.8
            @Override // java.util.concurrent.Callable
            public String call() {
                return GBMail.signIn(GBSmsBridge.this.activity, str, str2, str3);
            }
        });
    }

    @JavascriptInterface
    public void mailFetch(final String str) {
        mailAsync(str, new Callable<String>() { // from class: net.gingerbread.launcher.GBSmsBridge.9
            @Override // java.util.concurrent.Callable
            public String call() {
                return GBMail.fetch(GBSmsBridge.this.activity, str);
            }
        });
    }

    @JavascriptInterface
    public String mailAccount(String str) {
        return GBMail.prefs(this.activity).getString(str + "_user", "");
    }

    @JavascriptInterface
    public void mailSignOut(String str) {
        GBMail.prefs(this.activity).edit().remove(str + "_user").remove(str + "_pass").remove(str + "_host").apply();
    }

    @JavascriptInterface
    public void askKeys() {
        this.activity.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.GBSmsBridge.10
            @Override // java.lang.Runnable
            public void run() {
                try {
                    GBSmsBridge.this.activity.startActivity(new Intent("android.settings.ACCESSIBILITY_SETTINGS").addFlags(268435456));
                } catch (Exception e) {
                }
            }
        });
    }

    static String quote(String str) {
        return "\"" + str.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    @JavascriptInterface
    public boolean canSend() {
        return Compat.granted(this.activity, "android.permission.SEND_SMS");
    }

    @JavascriptInterface
    public void askSend() {
        this.activity.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.GBSmsBridge.11
            @Override // java.lang.Runnable
            public void run() {
                Compat.request(GBSmsBridge.this.activity, new String[]{"android.permission.SEND_SMS"}, 7311);
            }
        });
    }

    @JavascriptInterface
    public String send(String str, String str2) {
        if (str == null || str2 == null || str.trim().isEmpty() || str2.isEmpty() || !canSend()) {
            return "";
        }
        try {
            SmsManager smsManager = SmsManager.getDefault();
            ArrayList<String> divideMessage = smsManager.divideMessage(str2);
            StringBuilder append = new StringBuilder().append(String.valueOf(System.currentTimeMillis())).append("-");
            int i = this.next;
            this.next = i + 1;
            String sb = append.append(i).toString();
            PendingIntent broadcast = PendingIntent.getBroadcast(this.activity, this.next, new Intent(SENT).setPackage(this.activity.getPackageName()).putExtra("id", sb), (Build.VERSION.SDK_INT >= 23 ? 67108864 : 0) | 134217728);
            ArrayList<PendingIntent> arrayList = new ArrayList<>();
            int i2 = 0;
            while (i2 < divideMessage.size()) {
                arrayList.add(i2 == divideMessage.size() + (-1) ? broadcast : null);
                i2++;
            }
            smsManager.sendMultipartTextMessage(str.trim(), null, divideMessage, arrayList, null);
            return sb;
        } catch (Exception e) {
            return "";
        }
    }
}
