package net.gingerbread.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileReader;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * window.GBSys for the 2.2 theme's Settings > Applications > Running services:
 * running() - the processes Android really runs for other apps that a normal app can see:
 *   the keyboard, the live wallpaper, the Home app (One UI Home included), accessibility services and
 *   notification listeners (all bound by the system), this launcher's own services, and - with Usage access -
 *   the apps used in the last 3 hours.
 * memory()  - the phone's real RAM (ActivityManager.MemoryInfo and /proc/meminfo).
 * Register in MainActivity next to GBSms:  web.addJavascriptInterface(new GBSystemBridge(this), "GBSys");
 */
public class GBSystemBridge {
    private final Activity activity;
    private final Map<String, String> icons = new HashMap<>();

    public GBSystemBridge(Activity activity) { this.activity = activity; }

    private static final class Proc {
        String pkg, label, icon; long pss;
        final JSONArray services = new JSONArray();
    }

    @JavascriptInterface
    public String memory() {
        JSONObject o = new JSONObject();
        try {
            ActivityManager am = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            o.put("total", mi.totalMem);
            o.put("avail", mi.availMem);
            o.put("threshold", mi.threshold);
            o.put("low", mi.lowMemory);
            long free = 0, cached = 0;
            try (BufferedReader r = new BufferedReader(new FileReader("/proc/meminfo"))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.startsWith("MemFree:")) free = kb(line);
                    else if (line.startsWith("Cached:")) cached = kb(line);
                }
            } catch (Exception ignored) { /* not readable */ }
            if (free > 0) o.put("free", free);
            if (cached > 0) o.put("cached", cached);
        } catch (Exception ignored) { /* keep what we have */ }
        return o.toString();
    }

    private static long kb(String line) {
        String digits = line.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? 0 : Long.parseLong(digits) * 1024L;
    }

    @JavascriptInterface
    public String running() {
        PackageManager pm = activity.getPackageManager();
        long now = System.currentTimeMillis(), boot = now - SystemClock.elapsedRealtime();
        LinkedHashMap<String, Proc> procs = new LinkedHashMap<>();
        try {
            // The keyboard (InputMethodManagerService binds it).
            String ime = Settings.Secure.getString(activity.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (ime != null) addService(pm, procs, ComponentName.unflattenFromString(ime), "Input method", boot);
            // The live wallpaper (WallpaperManagerService binds it).
            try {
                WallpaperInfo wp = WallpaperManager.getInstance(activity).getWallpaperInfo();
                if (wp != null) addService(pm, procs, wp.getComponent(), "Wallpaper", boot);
            } catch (Exception ignored) { /* static wallpaper */ }
            // Accessibility services and notification listeners the system keeps bound.
            for (String key : new String[]{"enabled_accessibility_services", "enabled_notification_listeners"}) {
                String list = Settings.Secure.getString(activity.getContentResolver(), key);
                if (list == null) continue;
                for (String part : list.split(":")) {
                    ComponentName cn = ComponentName.unflattenFromString(part);
                    if (cn != null) addService(pm, procs, cn, key.startsWith("enabled_access") ? "Accessibility" : "Notification access", boot);
                }
            }
            // The Home apps: the default one, and One UI Home on Samsung (it also hosts the recent apps, so it always runs).
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo def = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            if (def != null && def.activityInfo != null && !"android".equals(def.activityInfo.packageName))
                addApp(pm, procs, def.activityInfo.packageName, "Home", boot);
            if (installed(pm, "com.sec.android.app.launcher")) addApp(pm, procs, "com.sec.android.app.launcher", "Home", boot);
            // This launcher's own services (getRunningServices only reports our own since Android 8).
            ActivityManager am = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningServiceInfo> own = am.getRunningServices(100);
            if (own != null) for (ActivityManager.RunningServiceInfo rs : own) {
                if (rs.service == null || !activity.getPackageName().equals(rs.service.getPackageName())) continue;
                Proc p = proc(pm, procs, rs.service.getPackageName());
                String cls = rs.service.getClassName();
                p.services.put(new JSONObject().put("label", cls.substring(cls.lastIndexOf('.') + 1))
                        .put("since", now - (SystemClock.elapsedRealtime() - rs.activeSince))
                        .put("client", rs.started ? "" : "System"));
            }
            Proc self = procs.get(activity.getPackageName());
            if (self != null) {
                Debug.MemoryInfo dm = new Debug.MemoryInfo();
                Debug.getMemoryInfo(dm);
                self.pss = dm.getTotalPss() * 1024L;
            }
            // With Usage access: the apps used in the last 3 hours, as "Started by application".
            if (usageAccess()) {
                UsageStatsManager usm = (UsageStatsManager) activity.getSystemService(Context.USAGE_STATS_SERVICE);
                List<UsageStats> stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 3 * 3600_000L, now);
                if (stats != null) for (UsageStats u : stats) {
                    if (u.getLastTimeUsed() < now - 3 * 3600_000L || u.getTotalTimeInForeground() <= 0) continue;
                    String pkg = u.getPackageName();
                    if (procs.containsKey(pkg) || pm.getLaunchIntentForPackage(pkg) == null) continue;
                    Proc p = proc(pm, procs, pkg);
                    p.services.put(new JSONObject().put("label", p.label).put("since", Math.max(boot, u.getFirstTimeStamp())).put("client", ""));
                }
            }
        } catch (Exception ignored) { /* send what we have */ }
        JSONArray out = new JSONArray();
        for (Proc p : procs.values()) {
            try {
                JSONObject o = new JSONObject().put("pkg", p.pkg).put("process", p.pkg).put("label", p.label).put("services", p.services);
                if (p.icon != null) o.put("icon", p.icon);
                if (p.pss > 0) o.put("pss", p.pss);
                out.put(o);
            } catch (Exception ignored) { /* skip */ }
        }
        return out.toString();
    }

    private void addService(PackageManager pm, Map<String, Proc> procs, ComponentName cn, String client, long since) throws Exception {
        if (cn == null) return;
        Proc p = proc(pm, procs, cn.getPackageName());
        String label;
        try {
            ServiceInfo si = pm.getServiceInfo(cn, 0);
            label = String.valueOf(si.loadLabel(pm));
        } catch (Exception e) { label = cn.getShortClassName(); }
        p.services.put(new JSONObject().put("label", label).put("since", since).put("client", client));
    }

    private void addApp(PackageManager pm, Map<String, Proc> procs, String pkg, String client, long since) throws Exception {
        if (procs.containsKey(pkg)) return;
        Proc p = proc(pm, procs, pkg);
        p.services.put(new JSONObject().put("label", p.label).put("since", since).put("client", client));
    }

    private Proc proc(PackageManager pm, Map<String, Proc> procs, String pkg) {
        Proc p = procs.get(pkg);
        if (p != null) return p;
        p = new Proc();
        p.pkg = pkg;
        p.label = pkg;
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            p.label = String.valueOf(ai.loadLabel(pm));
            p.icon = icon(pm, ai);
        } catch (Exception ignored) { /* hidden package */ }
        procs.put(pkg, p);
        return p;
    }

    private static boolean installed(PackageManager pm, String pkg) {
        try { pm.getApplicationInfo(pkg, 0); return true; } catch (Exception e) { return false; }
    }

    private String icon(PackageManager pm, ApplicationInfo ai) {
        String cached = icons.get(ai.packageName);
        if (cached != null) return cached;
        try {
            Drawable d = ai.loadIcon(pm);
            Bitmap b = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            d.setBounds(0, 0, 72, 72);
            d.draw(cv);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, bytes);
            String url = "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
            icons.put(ai.packageName, url);
            return url;
        } catch (Exception e) { return null; }
    }

    @JavascriptInterface
    public boolean usageAccess() {
        if (android.os.Build.VERSION.SDK_INT < 21) return false;   // Usage access came with Android 5.0
        try {
            AppOpsManager ops = (AppOpsManager) activity.getSystemService(Context.APP_OPS_SERVICE);
            return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), activity.getPackageName()) == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) { return false; }
    }

    @JavascriptInterface
    public void askUsageAccess() {
        if (android.os.Build.VERSION.SDK_INT < 21) return;
        activity.runOnUiThread(() -> {
            try { activity.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); } catch (Exception ignored) { /* no screen */ }
        });
    }

    /** "Stop service?" > Stop: Android lets an app end another app's background processes; then its App info opens. */
    @JavascriptInterface
    public void stop(String pkg) {
        if (pkg == null || pkg.equals(activity.getPackageName())) return;
        try { ((ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE)).killBackgroundProcesses(pkg); } catch (Exception ignored) { /* refused */ }
        manage(pkg);
    }

    /** A bound service's client settings: the keyboard's Language & input, else the app's App info. */
    @JavascriptInterface
    public void manage(String pkg) {
        activity.runOnUiThread(() -> {
            try {
                String ime = Settings.Secure.getString(activity.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
                Intent i = ime != null && ime.startsWith(pkg + "/")
                        ? new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
                        : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
                activity.startActivity(i);
            } catch (Exception ignored) { /* no screen */ }
        });
    }
}
