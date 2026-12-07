package net.gingerbread.launcher;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Iterator;
import java.util.List;

/* loaded from: classes2.dex */
public class GBKeyService extends AccessibilityService {
    static long allowPowerUntil;
    static GBKeyService instance;
    long blockShadeUntil;
    final Handler handler = new Handler(Looper.getMainLooper());
    long lastBounce;
    long lastPower;
    boolean launcherFront;
    static final String[] BLOCKED = {"com.sec.android.app.launcher", "com.samsung.android.themestore"};
    static final String[] AIR = {"Airplane mode", "Flight mode", "Uçak modu", "Uçuş modu"};

    static boolean realPowerMenu() {
        GBKeyService gBKeyService = instance;
        if (gBKeyService == null) {
            return false;
        }
        allowPowerUntil = System.currentTimeMillis() + 8000;
        boolean performGlobalAction = gBKeyService.performGlobalAction(6);
        gBKeyService.pressLater(new String[]{"Power off", "Turn off", "Kapat", "Gücü kapat", "Cihazı kapat"}, 2, 0);
        return performGlobalAction;
    }

    static boolean airplane() {
        GBKeyService gBKeyService = instance;
        if (gBKeyService == null) {
            return false;
        }
        try {
            gBKeyService.startActivity(new Intent("android.settings.AIRPLANE_MODE_SETTINGS").addFlags(268500992));
            gBKeyService.handler.postDelayed(new Runnable() { // from class: net.gingerbread.launcher.GBKeyService.1
                int tries = 0;

                @Override // java.lang.Runnable
                public void run() {
                    if (GBKeyService.this.flipAirplane()) {
                        GBKeyService.this.handler.postDelayed(new Runnable() { // from class: net.gingerbread.launcher.GBKeyService.1.1
                            @Override // java.lang.Runnable
                            public void run() {
                                try {
                                    GBKeyService.this.startActivity(GBKeyService.this.launcher());
                                } catch (Exception e) {
                                }
                            }
                        }, 350L);
                        return;
                    }
                    int i = this.tries + 1;
                    this.tries = i;
                    if (i >= 12) {
                        try {
                            GBKeyService.this.startActivity(GBKeyService.this.launcher());
                        } catch (Exception e) {
                        }
                    } else {
                        GBKeyService.this.handler.postDelayed(this, 250L);
                    }
                }
            }, 400L);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    boolean flipAirplane() {
        AccessibilityNodeInfo rootInActiveWindow = getRootInActiveWindow();
        if (rootInActiveWindow == null) {
            return false;
        }
        for (String str : AIR) {
            List<AccessibilityNodeInfo> findAccessibilityNodeInfosByText = rootInActiveWindow.findAccessibilityNodeInfosByText(str);
            if (findAccessibilityNodeInfosByText != null) {
                Iterator<AccessibilityNodeInfo> it = findAccessibilityNodeInfosByText.iterator();
                while (it.hasNext()) {
                    AccessibilityNodeInfo next = it.next();
                    for (int i = 0; i < 4 && next != null; i++) {
                        AccessibilityNodeInfo findSwitch = findSwitch(next);
                        if (findSwitch != null) {
                            if (findSwitch.isClickable()) {
                                return findSwitch.performAction(16);
                            }
                            if (next.isClickable()) {
                                return next.performAction(16);
                            }
                        }
                        next = next.getParent();
                    }
                }
            }
        }
        AccessibilityNodeInfo findSwitch2 = findSwitch(rootInActiveWindow);
        return findSwitch2 != null && findSwitch2.performAction(16);
    }

    static AccessibilityNodeInfo findSwitch(AccessibilityNodeInfo accessibilityNodeInfo) {
        if (accessibilityNodeInfo == null) {
            return null;
        }
        CharSequence className = accessibilityNodeInfo.getClassName();
        if (className == null || (!className.toString().endsWith("Switch") && !className.toString().endsWith("SwitchCompat"))) {
            for (int i = 0; i < accessibilityNodeInfo.getChildCount(); i++) {
                AccessibilityNodeInfo findSwitch = findSwitch(accessibilityNodeInfo.getChild(i));
                if (findSwitch != null) {
                    return findSwitch;
                }
            }
            return null;
        }
        return accessibilityNodeInfo;
    }

    void pressLater(final String[] strArr, final int i, final int i2) {
        this.handler.postDelayed(new Runnable() { // from class: net.gingerbread.launcher.GBKeyService.2
            int tries = 0;

            @Override // java.lang.Runnable
            public void run() {
                AccessibilityNodeInfo rootInActiveWindow = GBKeyService.this.getRootInActiveWindow();
                if (rootInActiveWindow != null) {
                    for (String str : strArr) {
                        List<AccessibilityNodeInfo> findAccessibilityNodeInfosByText = rootInActiveWindow.findAccessibilityNodeInfosByText(str);
                        if (findAccessibilityNodeInfosByText != null) {
                            for (AccessibilityNodeInfo accessibilityNodeInfo : findAccessibilityNodeInfosByText) {
                                while (accessibilityNodeInfo != null && !accessibilityNodeInfo.isClickable()) {
                                    accessibilityNodeInfo = accessibilityNodeInfo.getParent();
                                }
                                if (accessibilityNodeInfo != null && accessibilityNodeInfo.performAction(16)) {
                                    if (i2 + 1 < i) {
                                        GBKeyService.this.pressLater(strArr, i, i2 + 1);
                                        return;
                                    }
                                    return;
                                }
                            }
                        }
                    }
                }
                int i3 = this.tries + 1;
                this.tries = i3;
                if (i3 < 16) {
                    GBKeyService.this.handler.postDelayed(this, 200L);
                }
            }
        }, i2 == 0 ? 450L : 600L);
    }

    static boolean enabled(Context context) {
        try {
            String string = Settings.Secure.getString(context.getContentResolver(), "enabled_accessibility_services");
            if (string != null) {
                return string.contains(new StringBuilder().append(context.getPackageName()).append("/").append(GBKeyService.class.getName()).toString());
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    @Override // android.accessibilityservice.AccessibilityService
    protected void onServiceConnected() {
        instance = this;
        try {
            AccessibilityServiceInfo serviceInfo = getServiceInfo();
            serviceInfo.flags |= 32;
            serviceInfo.eventTypes = 32;
            setServiceInfo(serviceInfo);
        } catch (Exception e) {
        }
    }

    Intent launcher() {
        return new Intent("android.intent.action.MAIN").setClassName(this, "net.gingerbread.launcher.MainActivity").addFlags(805437440);
    }

    @Override // android.accessibilityservice.AccessibilityService
    protected boolean onKeyEvent(KeyEvent keyEvent) {
        if (keyEvent.getKeyCode() != 187) {
            return false;
        }
        if (keyEvent.getAction() != 1 || keyEvent.isCanceled()) {
            return true;
        }
        try {
            startActivity(launcher().putExtra("gb_recents", true));
            return true;
        } catch (Exception e) {
            return true;
        }
    }

    @Override // android.accessibilityservice.AccessibilityService
    public void onAccessibilityEvent(AccessibilityEvent accessibilityEvent) {
        CharSequence packageName;
        boolean z;
        if (accessibilityEvent != null && accessibilityEvent.getEventType() == 32 && (packageName = accessibilityEvent.getPackageName()) != null) {
            String charSequence = packageName.toString();
            if (charSequence.equals(getPackageName())) {
                this.launcherFront = true;
            } else if (!charSequence.equals("com.android.systemui") && !charSequence.equals("android") && !charSequence.contains("globalactions") && !charSequence.contains("inputmethod") && !charSequence.contains("honeyboard")) {
                this.launcherFront = false;
            }
            if (this.launcherFront && charSequence.equals("com.android.systemui")) {
                String charSequence2 = accessibilityEvent.getClassName() == null ? "" : accessibilityEvent.getClassName().toString();
                String lowerCase = String.valueOf(accessibilityEvent.getText()).toLowerCase();
                boolean z2 = charSequence2.contains("Volume") || lowerCase.contains("volume") || lowerCase.contains("ses");
                boolean z3 = charSequence2.contains("Recents") || charSequence2.contains("recents");
                long currentTimeMillis = System.currentTimeMillis();
                try {
                    z = ((KeyguardManager) getSystemService("keyguard")).isKeyguardLocked();
                } catch (Exception e) {
                    z = false;
                }
                if ((lowerCase.contains("notification") || lowerCase.contains("quick setting") || lowerCase.contains("bildirim") || lowerCase.contains("hızlı") || lowerCase.contains("hizli") || charSequence2.contains("NotificationPanel") || charSequence2.contains("PanelView") || charSequence2.contains("QSPanel") || charSequence2.contains("StatusBarWindow")) && !z && !z2 && !z3 && currentTimeMillis > this.blockShadeUntil) {
                    this.blockShadeUntil = currentTimeMillis + 800;
                    performGlobalAction(1);
                    try {
                        startActivity(launcher().putExtra("gb_shade", true));
                        return;
                    } catch (Exception e2) {
                        return;
                    }
                }
            }
            if (((accessibilityEvent.getClassName() == null ? "" : accessibilityEvent.getClassName().toString()).contains("GlobalActions") || charSequence.contains("globalactions")) && System.currentTimeMillis() > allowPowerUntil) {
                long currentTimeMillis2 = System.currentTimeMillis();
                if (currentTimeMillis2 - this.lastPower > 800) {
                    this.lastPower = currentTimeMillis2;
                    performGlobalAction(1);
                    try {
                        startActivity(launcher().putExtra("gb_power", true));
                        return;
                    } catch (Exception e3) {
                        return;
                    }
                }
                return;
            }
            if (charSequence.equals("com.samsung.android.messaging") || charSequence.equals("com.android.mms")) {
                String charSequence3 = accessibilityEvent.getClassName() == null ? "" : accessibilityEvent.getClassName().toString();
                StringBuilder sb = new StringBuilder();
                for (CharSequence charSequence4 : accessibilityEvent.getText()) {
                    if (charSequence4 != null) {
                        sb.append(charSequence4).append(' ');
                    }
                }
                String lowerCase2 = sb.toString().toLowerCase();
                if (charSequence3.contains("ClassZero") || charSequence3.contains("ClassO") || lowerCase2.contains("turkcell") || lowerCase2.contains("kullanim miktari")) {
                    performGlobalAction(1);
                    return;
                }
            }
            for (String str : BLOCKED) {
                if (str.equals(charSequence)) {
                    long currentTimeMillis3 = System.currentTimeMillis();
                    if (currentTimeMillis3 - this.lastBounce >= 700) {
                        this.lastBounce = currentTimeMillis3;
                        try {
                            startActivity(launcher().addCategory("android.intent.category.HOME"));
                            return;
                        } catch (Exception e4) {
                            return;
                        }
                    }
                    return;
                }
            }
        }
    }

    @Override // android.app.Service
    public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override // android.accessibilityservice.AccessibilityService
    public void onInterrupt() {
    }
}
