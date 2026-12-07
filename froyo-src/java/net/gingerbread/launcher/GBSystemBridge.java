package net.gingerbread.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Process;
import android.provider.Settings;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileReader;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/* loaded from: classes3.dex */
public class GBSystemBridge {
    private final Activity activity;
    private final Map<String, String> icons = new HashMap();

    public GBSystemBridge(Activity activity) {
        this.activity = activity;
    }

    private static final class Proc {
        String icon;
        String label;
        String pkg;
        long pss;
        final JSONArray services;

        private Proc() {
            this.services = new JSONArray();
        }
    }

    @JavascriptInterface
    public String memory() {
        long j;
        long j2;
        JSONObject jSONObject = new JSONObject();
        try {
            ActivityManager activityManager = (ActivityManager) this.activity.getSystemService("activity");
            ActivityManager.MemoryInfo memoryInfo = new ActivityManager.MemoryInfo();
            activityManager.getMemoryInfo(memoryInfo);
            jSONObject.put("total", memoryInfo.totalMem);
            jSONObject.put("avail", memoryInfo.availMem);
            jSONObject.put("threshold", memoryInfo.threshold);
            jSONObject.put("low", memoryInfo.lowMemory);
            try {
                BufferedReader bufferedReader = new BufferedReader(new FileReader("/proc/meminfo"));
                j = 0;
                j2 = 0;
                while (true) {
                    try {
                        try {
                            String readLine = bufferedReader.readLine();
                            if (readLine == null) {
                                break;
                            }
                            if (readLine.startsWith("MemFree:")) {
                                j = kb(readLine);
                            } else if (readLine.startsWith("Cached:")) {
                                j2 = kb(readLine);
                            }
                        } finally {
                        }
                    } catch (Exception unused) {
                    }
                }
                bufferedReader.close();
            } catch (Exception unused2) {
                j = 0;
                j2 = 0;
            }
            if (j > 0) {
                jSONObject.put("free", j);
            }
            if (j2 > 0) {
                jSONObject.put("cached", j2);
            }
        } catch (Exception unused3) {
        }
        return jSONObject.toString();
    }

    private static long kb(String str) {
        String replaceAll = str.replaceAll("[^0-9]", "");
        if (replaceAll.isEmpty()) {
            return 0L;
        }
        return Long.parseLong(replaceAll) * 1024;
    }

    /*  JADX ERROR: Type inference failed
        jadx.core.utils.exceptions.JadxOverflowException: Type inference error: updates count limit reached
        	at jadx.core.utils.ErrorsCounter.addError(ErrorsCounter.java:59)
        	at jadx.core.utils.ErrorsCounter.error(ErrorsCounter.java:31)
        	at jadx.core.dex.attributes.nodes.NotificationAttrNode.addError(NotificationAttrNode.java:19)
        	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:77)
        */
    @android.webkit.JavascriptInterface
    public java.lang.String running() {
        /*
            Method dump skipped, instructions count: 614
            To view this dump add '--comments-level debug' option
        */
        throw new UnsupportedOperationException("Method not decompiled: net.gingerbread.launcher.GBSystemBridge.running():java.lang.String");
    }

    private void addService(PackageManager packageManager, Map<String, Proc> map, ComponentName componentName, String str, long j) throws Exception {
        String shortClassName;
        if (componentName == null) {
            return;
        }
        Proc proc = proc(packageManager, map, componentName.getPackageName());
        try {
            shortClassName = String.valueOf(packageManager.getServiceInfo(componentName, 0).loadLabel(packageManager));
        } catch (Exception unused) {
            shortClassName = componentName.getShortClassName();
        }
        proc.services.put(new JSONObject().put("label", shortClassName).put("since", j).put("client", str));
    }

    private void addApp(PackageManager packageManager, Map<String, Proc> map, String str, String str2, long j) throws Exception {
        if (map.containsKey(str)) {
            return;
        }
        Proc proc = proc(packageManager, map, str);
        proc.services.put(new JSONObject().put("label", proc.label).put("since", j).put("client", str2));
    }

    private Proc proc(PackageManager packageManager, Map<String, Proc> map, String str) {
        Proc proc = map.get(str);
        if (proc != null) {
            return proc;
        }
        Proc proc2 = new Proc();
        proc2.pkg = str;
        proc2.label = str;
        try {
            ApplicationInfo applicationInfo = packageManager.getApplicationInfo(str, 0);
            proc2.label = String.valueOf(applicationInfo.loadLabel(packageManager));
            proc2.icon = icon(packageManager, applicationInfo);
        } catch (Exception unused) {
        }
        map.put(str, proc2);
        return proc2;
    }

    private static boolean installed(PackageManager packageManager, String str) {
        try {
            packageManager.getApplicationInfo(str, 0);
            return true;
        } catch (Exception unused) {
            return false;
        }
    }

    private String icon(PackageManager packageManager, ApplicationInfo applicationInfo) {
        String str = this.icons.get(applicationInfo.packageName);
        if (str != null) {
            return str;
        }
        try {
            Drawable loadIcon = applicationInfo.loadIcon(packageManager);
            Bitmap createBitmap = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(createBitmap);
            loadIcon.setBounds(0, 0, 72, 72);
            loadIcon.draw(canvas);
            ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
            createBitmap.compress(Bitmap.CompressFormat.PNG, 100, byteArrayOutputStream);
            String str2 = "data:image/png;base64," + Base64.encodeToString(byteArrayOutputStream.toByteArray(), 2);
            this.icons.put(applicationInfo.packageName, str2);
            return str2;
        } catch (Exception unused) {
            return null;
        }
    }

    @JavascriptInterface
    public boolean usageAccess() {
        return ((AppOpsManager) this.activity.getSystemService("appops")).checkOpNoThrow("android:get_usage_stats", Process.myUid(), this.activity.getPackageName()) == 0;
    }

    @JavascriptInterface
    public void askUsageAccess() {
        this.activity.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.GBSystemBridge.0
            @Override // java.lang.Runnable
            public final void run() {
                GBSystemBridge.this.m5lambda$askUsageAccess$0$netgingerbreadlauncherGBSystemBridge();
            }
        });
    }

    /* renamed from: lambda$askUsageAccess$0$net-gingerbread-launcher-GBSystemBridge, reason: not valid java name */
    /* synthetic */ void m5lambda$askUsageAccess$0$netgingerbreadlauncherGBSystemBridge() {
        try {
            this.activity.startActivity(new Intent("android.settings.USAGE_ACCESS_SETTINGS"));
        } catch (Exception unused) {
        }
    }

    @JavascriptInterface
    public void stop(String str) {
        if (str == null || str.equals(this.activity.getPackageName())) {
            return;
        }
        try {
            ((ActivityManager) this.activity.getSystemService("activity")).killBackgroundProcesses(str);
        } catch (Exception unused) {
        }
        manage(str);
    }

    @JavascriptInterface
    public void manage(final String str) {
        this.activity.runOnUiThread(new Runnable() { // from class: net.gingerbread.launcher.GBSystemBridge.2
            @Override // java.lang.Runnable
            public final void run() {
                GBSystemBridge.this.m6lambda$manage$1$netgingerbreadlauncherGBSystemBridge(str);
            }
        });
    }

    /* renamed from: lambda$manage$1$net-gingerbread-launcher-GBSystemBridge, reason: not valid java name */
    /* synthetic */ void m6lambda$manage$1$netgingerbreadlauncherGBSystemBridge(String str) {
        Intent intent;
        try {
            String string = Settings.Secure.getString(this.activity.getContentResolver(), "default_input_method");
            if (string != null) {
                if (string.startsWith(str + "/")) {
                    intent = new Intent("android.settings.INPUT_METHOD_SETTINGS");
                    this.activity.startActivity(intent);
                }
            }
            intent = new Intent("android.settings.APPLICATION_DETAILS_SETTINGS", Uri.parse("package:" + str));
            this.activity.startActivity(intent);
        } catch (Exception unused) {
        }
    }
}
