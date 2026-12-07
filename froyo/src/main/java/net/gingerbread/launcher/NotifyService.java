package net.gingerbread.launcher;

import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import androidx.core.app.NotificationCompat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/* loaded from: classes.dex */
public class NotifyService extends NotificationListenerService {
    private static final String HISTORY = "emailHistory";
    static volatile NotifyService current;
    static volatile Runnable inboxChanged;
    static volatile Sink sink;
    private static final Set<String> EMAIL = new HashSet(Arrays.asList("com.google.android.gm", "com.google.android.gm.lite", "com.samsung.android.email.provider", "com.android.email", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail", "ch.protonmail.android", "com.yandex.mail", "me.bluemail.mail", "com.easilydo.mail", "com.fsck.k9", "com.huawei.email", "com.mi.android.globalmail"));
    private static final Set<String> SMS = new HashSet(Arrays.asList("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms", "com.android.messaging", "com.sonyericsson.conversations", "com.motorola.messaging", "com.oneplus.mms"));
    private static final Set<String> STORES = new HashSet(Arrays.asList("com.android.vending", "com.sec.android.app.samsungapps"));
    private static final Set<String> UPDATERS = new HashSet(Arrays.asList("com.sec.android.soagent", "com.wssyncmldm", "com.android.updater", "com.google.android.gms", "com.samsung.android.fmm", "com.oneplus.opbackup", "com.huawei.android.hwouc", "com.miui.updater"));
    private static final Set<String> SYSTEM = new HashSet(Arrays.asList("android", "com.android.systemui", "com.android.settings", "com.android.phone"));

    interface Sink {
        void notes(String str);
    }

    static String emailHistory(Context context) {
        return context.getSharedPreferences("launcher", 0).getString(HISTORY, "[]");
    }

    private void remember(StatusBarNotification statusBarNotification) {
        try {
            Bundle bundle = statusBarNotification.getNotification().extras;
            CharSequence charSequence = bundle.getCharSequence(NotificationCompat.EXTRA_TITLE);
            CharSequence charSequence2 = bundle.getCharSequence(NotificationCompat.EXTRA_TEXT);
            CharSequence charSequence3 = bundle.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT);
            if (charSequence == null && charSequence2 == null) {
                return;
            }
            String str = "";
            String obj = charSequence2 == null ? "" : charSequence2.toString();
            String obj2 = charSequence3 == null ? obj : charSequence3.toString();
            JSONObject put = new JSONObject().put("key", statusBarNotification.getKey()).put("app", statusBarNotification.getPackageName());
            if (charSequence != null) {
                str = charSequence.toString();
            }
            JSONObject put2 = put.put("from", str).put("subject", obj).put("body", obj2).put("when", statusBarNotification.getPostTime());
            JSONArray jSONArray = new JSONArray(emailHistory(this));
            JSONArray put3 = new JSONArray().put(put2);
            for (int i = 0; i < jSONArray.length() && put3.length() < 60; i++) {
                JSONObject jSONObject = jSONArray.getJSONObject(i);
                if (!jSONObject.optString("key").equals(statusBarNotification.getKey())) {
                    put3.put(jSONObject);
                }
            }
            getSharedPreferences("launcher", 0).edit().putString(HISTORY, put3.toString()).apply();
        } catch (Exception unused) {
        }
    }

    static boolean allowed(Context context) {
        String string = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
        return string != null && string.contains(new ComponentName(context, (Class<?>) NotifyService.class).flattenToString());
    }

    @Override // android.service.notification.NotificationListenerService
    public void onListenerConnected() {
        current = this;
        report();
    }

    @Override // android.service.notification.NotificationListenerService
    public void onListenerDisconnected() {
        if (current == this) {
            current = null;
        }
    }

    @Override // android.service.notification.NotificationListenerService
    public void onNotificationPosted(StatusBarNotification statusBarNotification) {
        if ("com.sec.android.app.launcher".equals(statusBarNotification.getPackageName())) {
            if (statusBarNotification.isClearable()) {
                cancelNotification(statusBarNotification.getKey());
                return;
            }
            return;
        }
        String kind = kind(statusBarNotification);
        if (kind == null) {
            return;
        }
        if (kind.equals(NotificationCompat.CATEGORY_EMAIL)) {
            remember(statusBarNotification);
        }
        report();
        Runnable runnable = inboxChanged;
        if (runnable != null) {
            runnable.run();
        }
    }

    @Override // android.service.notification.NotificationListenerService
    public void onNotificationRemoved(StatusBarNotification statusBarNotification) {
        if (kind(statusBarNotification) != null) {
            report();
        }
    }

    private String kind(StatusBarNotification statusBarNotification) {
        String str;
        if (statusBarNotification == null) {
            return null;
        }
        Notification notification = statusBarNotification.getNotification();
        if ((notification.flags & 512) != 0) {
            return null;
        }
        String packageName = statusBarNotification.getPackageName();
        String str2 = "";
        String str3 = notification.category == null ? "" : notification.category;
        Bundle bundle = notification.extras;
        CharSequence charSequence = bundle.getCharSequence(NotificationCompat.EXTRA_TITLE);
        CharSequence charSequence2 = bundle.getCharSequence(NotificationCompat.EXTRA_TEXT);
        StringBuilder sb = new StringBuilder();
        if (charSequence == null) {
            charSequence = "";
        }
        StringBuilder append = sb.append((Object) charSequence).append(" ");
        if (charSequence2 == null) {
            charSequence2 = "";
        }
        String lowerCase = append.append((Object) charSequence2).toString().toLowerCase(Locale.ROOT);
        if (Build.VERSION.SDK_INT >= 26 && notification.getChannelId() != null) {
            str2 = notification.getChannelId().toLowerCase(Locale.ROOT);
        }
        boolean isOngoing = statusBarNotification.isOngoing();
        if (NotificationCompat.CATEGORY_TRANSPORT.equals(str3)) {
            return "music";
        }
        if (NotificationCompat.CATEGORY_PROGRESS.equals(str3) || packageName.equals("com.android.providers.downloads")) {
            if (isOngoing) {
                return lowerCase.contains("upload") ? "upload" : "download";
            }
            if (lowerCase.contains("upload")) {
                return null;
            }
            return "downloaded";
        }
        if (isOngoing) {
            return null;
        }
        try {
            str = Telephony.Sms.getDefaultSmsPackage(this);
        } catch (Exception unused) {
            str = null;
        }
        if ("missed_call".equals(str3)) {
            return "missed";
        }
        if (str2.contains("voicemail") || lowerCase.contains("voicemail")) {
            return "voicemail";
        }
        if (packageName.equals(str) || SMS.contains(packageName)) {
            return (lowerCase.contains("not sent") || lowerCase.contains("failed")) ? "smsfail" : "sms";
        }
        if (EMAIL.contains(packageName) || NotificationCompat.CATEGORY_EMAIL.equals(str3)) {
            return NotificationCompat.CATEGORY_EMAIL;
        }
        if (NotificationCompat.CATEGORY_EVENT.equals(str3) || NotificationCompat.CATEGORY_REMINDER.equals(str3)) {
            return NotificationCompat.CATEGORY_EVENT;
        }
        if (NotificationCompat.CATEGORY_MESSAGE.equals(str3)) {
            return "chat";
        }
        if (STORES.contains(packageName) && lowerCase.contains("update")) {
            return "update";
        }
        if ((UPDATERS.contains(packageName) || NotificationCompat.CATEGORY_SYSTEM.equals(str3)) && (lowerCase.contains("system update") || lowerCase.contains("software update") || lowerCase.contains("update available"))) {
            return "sysupdate";
        }
        Set<String> set = SYSTEM;
        if (set.contains(packageName) && (lowerCase.contains("data limit") || lowerCase.contains("data warning") || lowerCase.contains("data usage"))) {
            return "datalimit";
        }
        if (set.contains(packageName) && lowerCase.contains("sync")) {
            return "syncerr";
        }
        return null;
    }

    String json() {
        StatusBarNotification[] statusBarNotificationArr;
        JSONArray jSONArray = new JSONArray();
        try {
            statusBarNotificationArr = getActiveNotifications();
        } catch (Exception unused) {
            statusBarNotificationArr = null;
        }
        if (statusBarNotificationArr == null) {
            return "[]";
        }
        Arrays.sort(statusBarNotificationArr, new Comparator() { // from class: net.gingerbread.launcher.NotifyService$$ExternalSyntheticLambda0
            @Override // java.util.Comparator
            public final int compare(Object obj, Object obj2) {
                int compare;
                compare = Long.compare(((StatusBarNotification) obj2).getPostTime(), ((StatusBarNotification) obj).getPostTime());
                return compare;
            }
        });
        for (StatusBarNotification statusBarNotification : statusBarNotificationArr) {
            String kind = kind(statusBarNotification);
            if (kind != null) {
                Bundle bundle = statusBarNotification.getNotification().extras;
                CharSequence charSequence = bundle.getCharSequence(NotificationCompat.EXTRA_TITLE);
                CharSequence charSequence2 = bundle.getCharSequence(NotificationCompat.EXTRA_TEXT);
                if (charSequence2 == null) {
                    charSequence2 = bundle.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT);
                }
                if (charSequence != null || charSequence2 != null) {
                    try {
                        String str = "";
                        JSONObject put = new JSONObject().put("key", statusBarNotification.getKey()).put("kind", kind).put("app", statusBarNotification.getPackageName()).put("title", charSequence == null ? "" : charSequence.toString());
                        if (charSequence2 != null) {
                            str = charSequence2.toString();
                        }
                        jSONArray.put(put.put("text", str).put("when", statusBarNotification.getPostTime()));
                    } catch (Exception unused2) {
                    }
                }
            }
        }
        return jSONArray.toString();
    }

    private void report() {
        Sink sink2 = sink;
        if (sink2 != null) {
            sink2.notes(json());
        }
    }

    boolean open(String str) {
        try {
            for (StatusBarNotification statusBarNotification : getActiveNotifications()) {
                if (statusBarNotification.getKey().equals(str)) {
                    PendingIntent pendingIntent = statusBarNotification.getNotification().contentIntent;
                    if (pendingIntent != null) {
                        if (Build.VERSION.SDK_INT >= 34) {
                            pendingIntent.send(this, 0, null, null, null, null, ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(1).toBundle());
                        } else {
                            pendingIntent.send();
                        }
                    }
                    if ((statusBarNotification.getNotification().flags & 16) != 0) {
                        cancelNotification(str);
                    }
                    return pendingIntent != null;
                }
            }
            return false;
        } catch (Exception unused) {
            return false;
        }
    }

    void clearShown() {
        try {
            for (StatusBarNotification statusBarNotification : getActiveNotifications()) {
                if (kind(statusBarNotification) != null && statusBarNotification.isClearable()) {
                    cancelNotification(statusBarNotification.getKey());
                }
            }
        } catch (Exception unused) {
        }
    }
}
