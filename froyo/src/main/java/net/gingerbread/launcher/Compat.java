package net.gingerbread.launcher;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

/**
 * Android 4.4.2 (HTC Desire 320, API 19) and up: the calls that changed after KitKat, each with what KitKat does.
 */
final class Compat {
    private Compat() { }

    /** Runtime permissions came with Android 6.0; before it every permission in the manifest is granted at install. */
    static boolean granted(Context context, String permission) {
        if (Build.VERSION.SDK_INT >= 23) return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
        return context.checkCallingOrSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** Asks for permissions on Android 6.0+; before it there is nothing to ask (already granted at install). */
    static void request(Activity activity, String[] permissions, int code) {
        if (Build.VERSION.SDK_INT >= 23) activity.requestPermissions(permissions, code);
    }

    /** Do Not Disturb access (Android 6.0+); before it apps may always set the ringer. */
    static boolean policyAccess(NotificationManager nm) {
        if (Build.VERSION.SDK_INT < 23) return true;
        return nm == null || nm.isNotificationPolicyAccessGranted();
    }

    /** Settings.System writes need the user's OK from Android 6.0; before it WRITE_SETTINGS is enough. */
    static boolean canWrite(Context context) {
        return Build.VERSION.SDK_INT < 23 || Settings.System.canWrite(context);
    }

    /** Is an alarm set: AlarmManager.getNextAlarmClock (5.0+), else the next alarm Android 4.4 shows. */
    @SuppressWarnings("deprecation")
    static boolean alarmSet(Context context) {
        if (Build.VERSION.SDK_INT >= 21) {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            return am != null && am.getNextAlarmClock() != null;
        }
        try {
            return !TextUtils.isEmpty(Settings.System.getString(context.getContentResolver(), Settings.System.NEXT_ALARM_FORMATTED));
        } catch (Exception e) {
            return false;
        }
    }

    /** A notification's key (Android 4.4W+ has getKey; KitKat: the same parts by hand). */
    static String key(StatusBarNotification sbn) {
        if (Build.VERSION.SDK_INT >= 20) return sbn.getKey();
        return sbn.getUserId() + "|" + sbn.getPackageName() + "|" + sbn.getId() + "|" + sbn.getTag();
    }

    /** Dismisses a notification (by key on 5.0+, by package / tag / id on KitKat). */
    @SuppressWarnings("deprecation")
    static void cancel(NotificationListenerService service, StatusBarNotification sbn) {
        try {
            if (Build.VERSION.SDK_INT >= 21) service.cancelNotification(sbn.getKey());
            else service.cancelNotification(sbn.getPackageName(), sbn.getTag(), sbn.getId());
        } catch (Exception ignored) { }
    }

    /** The in-call service (Telecom InCallService) exists from Android 6.0. */
    static boolean telecom() {
        return Build.VERSION.SDK_INT >= 23;
    }
}
