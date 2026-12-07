package net.gingerbread.launcher;

import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;

/* loaded from: classes2.dex */
class GBPeek {
    static boolean on;

    GBPeek() {
    }

    static boolean secure(Context context) {
        return context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == 0;
    }

    static void on(Context context) {
        if (!on) {
            if (secure(context)) {
                try {
                    SharedPreferences sharedPreferences = context.getSharedPreferences("gbpeek", 0);
                    if (!sharedPreferences.getBoolean("hu", false)) {
                        sharedPreferences.edit().putBoolean("hu", true).putInt("huWas", Settings.Global.getInt(context.getContentResolver(), "heads_up_notifications_enabled", 1)).commit();
                    }
                    Settings.Global.putInt(context.getContentResolver(), "heads_up_notifications_enabled", 0);
                    on = true;
                    return;
                } catch (Exception e) {
                }
            }
            if (Build.VERSION.SDK_INT >= 28) {
                try {
                    NotificationManager notificationManager = (NotificationManager) context.getSystemService("notification");
                    if (notificationManager != null && notificationManager.isNotificationPolicyAccessGranted()) {
                        int currentInterruptionFilter = notificationManager.getCurrentInterruptionFilter();
                        if (context.getSharedPreferences("gbpeek", 0).getBoolean("active", false) && currentInterruptionFilter == 2) {
                            on = true;
                        } else if (currentInterruptionFilter == 1) {
                            NotificationManager.Policy notificationPolicy = notificationManager.getNotificationPolicy();
                            context.getSharedPreferences("gbpeek", 0).edit().putBoolean("active", true).putInt("cat", notificationPolicy.priorityCategories).putInt("calls", notificationPolicy.priorityCallSenders).putInt("msgs", notificationPolicy.priorityMessageSenders).putInt("fx", notificationPolicy.suppressedVisualEffects).commit();
                            notificationManager.setNotificationPolicy(new NotificationManager.Policy(255, 0, 0, 16));
                            notificationManager.setInterruptionFilter(2);
                            on = true;
                        }
                    }
                } catch (Exception e2) {
                }
            }
        }
    }

    static void off(Context context) {
        try {
            SharedPreferences sharedPreferences = context.getSharedPreferences("gbpeek", 0);
            if (sharedPreferences.getBoolean("hu", false) && secure(context)) {
                Settings.Global.putInt(context.getContentResolver(), "heads_up_notifications_enabled", sharedPreferences.getInt("huWas", 1));
                sharedPreferences.edit().putBoolean("hu", false).commit();
                on = false;
            }
        } catch (Exception e) {
        }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                SharedPreferences sharedPreferences2 = context.getSharedPreferences("gbpeek", 0);
                if (sharedPreferences2.getBoolean("active", false)) {
                    NotificationManager notificationManager = (NotificationManager) context.getSystemService("notification");
                    if (notificationManager != null && notificationManager.isNotificationPolicyAccessGranted()) {
                        notificationManager.setInterruptionFilter(1);
                        notificationManager.setNotificationPolicy(new NotificationManager.Policy(sharedPreferences2.getInt("cat", 0), sharedPreferences2.getInt("calls", 0), sharedPreferences2.getInt("msgs", 0), sharedPreferences2.getInt("fx", 0)));
                        sharedPreferences2.edit().putBoolean("active", false).commit();
                        on = false;
                    }
                } else {
                    on = false;
                }
            } catch (Exception e2) {
            }
        }
    }
}
