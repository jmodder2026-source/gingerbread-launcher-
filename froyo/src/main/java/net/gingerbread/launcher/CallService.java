package net.gingerbread.launcher;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import androidx.core.view.MotionEventCompat;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.json.JSONArray;
import org.json.JSONObject;

/* loaded from: classes.dex */
public class CallService extends InCallService {
    static CallService instance;
    static Sink sink;
    private static final Map<Call, String> ids = new IdentityHashMap();
    private static final Map<Call, Boolean> incoming = new IdentityHashMap();
    private static int nextId = 1;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Call.Callback callback = new Call.Callback() { // from class: net.gingerbread.launcher.CallService.1
        @Override // android.telecom.Call.Callback
        public void onStateChanged(Call call, int i) {
            CallService.this.report(call);
        }

        @Override // android.telecom.Call.Callback
        public void onDetailsChanged(Call call, Call.Details details) {
            CallService.this.report(call);
        }
    };

    public interface Sink {
        void onCall(String str, boolean z);
    }

    @Override // android.app.Service
    public void onCreate() {
        super.onCreate();
        instance = this;
    }

    @Override // android.app.Service
    public void onDestroy() {
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
    }

    @Override // android.telecom.InCallService
    public void onCallAdded(Call call) {
        super.onCallAdded(call);
        Map<Call, String> map = ids;
        synchronized (map) {
            StringBuilder sb = new StringBuilder("c");
            int i = nextId;
            nextId = i + 1;
            map.put(call, sb.append(i).toString());
            incoming.put(call, Boolean.valueOf(state(call) == 2));
        }
        call.registerCallback(this.callback);
        report(call);
        try {
            startActivity(new Intent(this, (Class<?>) MainActivity.class).addFlags(268566528).putExtra("gb_call", true));
        } catch (Exception unused) {
        }
    }

    @Override // android.telecom.InCallService
    public void onCallRemoved(Call call) {
        super.onCallRemoved(call);
        call.unregisterCallback(this.callback);
        String json = json(call, "disconnected");
        Map<Call, String> map = ids;
        synchronized (map) {
            map.remove(call);
            incoming.remove(call);
        }
        send(json);
    }

    @Override // android.telecom.InCallService
    public void onCallAudioStateChanged(CallAudioState callAudioState) {
        super.onCallAudioStateChanged(callAudioState);
        Iterator<Call> it = calls().iterator();
        while (it.hasNext()) {
            report(it.next());
        }
    }

    private static int state(Call call) {
        return Build.VERSION.SDK_INT >= 31 ? call.getDetails().getState() : call.getState();
    }

    static List<Call> calls() {
        ArrayList arrayList;
        Map<Call, String> map = ids;
        synchronized (map) {
            arrayList = new ArrayList(map.keySet());
        }
        return arrayList;
    }

    static boolean anyLive() {
        Iterator<Call> it = calls().iterator();
        while (it.hasNext()) {
            int state = state(it.next());
            if (state != 7 && state != 10) {
                return true;
            }
        }
        return false;
    }

    /* JADX WARN: Code restructure failed: missing block: B:23:0x0042, code lost:
    
        if (r0.getRoute() != 1) goto L31;
     */
    /* JADX WARN: Code restructure failed: missing block: B:24:?, code lost:
    
        return false;
    /** True while a call is connecting or talking on the earpiece (the screen may go dark at the ear). */
    static boolean onEarpiece() {
        CallService service = instance;
        CallAudioState audio = service == null ? null : service.getCallAudioState();
        if (audio != null && audio.getRoute() != CallAudioState.ROUTE_EARPIECE && audio.getRoute() != CallAudioState.ROUTE_WIRED_HEADSET) return false;
        for (Call call : calls()) {
            int s = state(call);
            if (s == Call.STATE_ACTIVE || s == Call.STATE_DIALING || s == Call.STATE_CONNECTING) return audio == null || audio.getRoute() == CallAudioState.ROUTE_EARPIECE;
        }
        return false;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void report(Call call) {
        send(json(call, null));
    }

    static /* synthetic */ void lambda$send$0(String str) {
        Sink sink2 = sink;
        if (sink2 == null || str == null) {
            return;
        }
        sink2.onCall(str, anyLive());
    }

    private void send(final String str) {
        this.main.post(new Runnable() { // from class: net.gingerbread.launcher.CallService$$ExternalSyntheticLambda1
            @Override // java.lang.Runnable
            public final void run() {
                CallService.lambda$send$0(str);
            }
        });
    }

    static void reportAll() {
        CallService callService = instance;
        if (callService == null) {
            return;
        }
        Iterator<Call> it = calls().iterator();
        while (it.hasNext()) {
            callService.report(it.next());
        }
    }

    static String stateName(int i) {
        if (i == 0 || i == 1) {
            return "dialing";
        }
        if (i == 2) {
            return "ringing";
        }
        if (i == 3) {
            return "holding";
        }
        switch (i) {
            case 7:
                return "disconnected";
            case 8:
                return "select-account";
            case 9:
            case MotionEventCompat.AXIS_Z /* 11 */:
                return "dialing";
            case 10:
                return "disconnecting";
            default:
                return "active";
        }
    }

    private String json(Call call, String str) {
        String str2;
        boolean equals;
        try {
            Map<Call, String> map = ids;
            synchronized (map) {
                str2 = map.get(call);
                equals = Boolean.TRUE.equals(incoming.get(call));
            }
            if (str2 == null) {
                return null;
            }
            Call.Details details = call.getDetails();
            Uri handle = details == null ? null : details.getHandle();
            String schemeSpecificPart = handle == null ? "" : handle.getSchemeSpecificPart();
            if (schemeSpecificPart == null || schemeSpecificPart.isEmpty()) {
                schemeSpecificPart = "Private number";
            }
            boolean z = true;
            if (Build.VERSION.SDK_INT >= 29 && details != null) {
                equals = details.getCallDirection() == 0;
            }
            JSONObject jSONObject = new JSONObject();
            jSONObject.put("id", str2);
            jSONObject.put("number", schemeSpecificPart);
            if (str == null) {
                str = stateName(state(call));
            }
            jSONObject.put("state", str);
            jSONObject.put("incoming", equals);
            if (details != null && details.getConnectTimeMillis() > 0) {
                jSONObject.put("connectTime", details.getConnectTimeMillis());
            }
            CallAudioState callAudioState = getCallAudioState();
            if (callAudioState != null) {
                jSONObject.put("mute", callAudioState.isMuted());
                jSONObject.put("speaker", callAudioState.getRoute() == 8);
                jSONObject.put("bluetooth", callAudioState.getRoute() == 2);
                if ((callAudioState.getSupportedRouteMask() & 2) == 0) {
                    z = false;
                }
                jSONObject.put("bluetoothAvailable", z);
            }
            if ("select-account".equals(str)) {
                JSONArray jSONArray = new JSONArray();
                Iterator<PhoneAccountHandle> it = accounts(call).iterator();
                while (it.hasNext()) {
                    jSONArray.put(label(it.next()));
                }
                jSONObject.put("accounts", jSONArray);
            }
            return jSONObject.toString();
        } catch (Exception unused) {
            return null;
        }
    }

    private static List<PhoneAccountHandle> accounts(Call call) {
        ArrayList arrayList = null;
        Bundle intentExtras = call.getDetails() == null ? null : call.getDetails().getIntentExtras();
        try {
            if (call.getDetails() != null && call.getDetails().getExtras() != null) {
                arrayList = call.getDetails().getExtras().getParcelableArrayList("selectPhoneAccountAccounts");
            }
        } catch (Exception unused) {
        }
        if (arrayList == null && intentExtras != null) {
            try {
                arrayList = intentExtras.getParcelableArrayList("selectPhoneAccountAccounts");
            } catch (Exception unused2) {
            }
        }
        return arrayList == null ? new ArrayList() : arrayList;
    }

    private String label(PhoneAccountHandle phoneAccountHandle) {
        try {
            TelecomManager telecomManager = (TelecomManager) getSystemService("telecom");
            PhoneAccount phoneAccount = telecomManager == null ? null : telecomManager.getPhoneAccount(phoneAccountHandle);
            return (phoneAccount == null || phoneAccount.getLabel() == null) ? "SIM" : phoneAccount.getLabel().toString();
        } catch (Exception unused) {
            return "SIM";
        }
    }

    private static Call find(String str) {
        Map<Call, String> map = ids;
        synchronized (map) {
            for (Map.Entry<Call, String> entry : map.entrySet()) {
                if (entry.getValue().equals(str)) {
                    return entry.getKey();
                }
            }
            return null;
        }
    }

    /* JADX INFO: Access modifiers changed from: package-private */
    public static String act(String str, String str2, String str3) {
        boolean equals;
        final Call find = find(str);
        CallService callService = instance;
        if (find == null || callService == null) {
            return "no";
        }
        equals = "true".equals(str3);
        str2.hashCode();
        switch (str2) {
            case "speaker":
                callService.setAudioRoute(equals ? 8 : 5);
                return "ok";
            case "answer":
                find.answer(0);
                return "ok";
            case "hangup":
                find.disconnect();
                return "ok";
            case "account":
                List<PhoneAccountHandle> accounts = accounts(find);
                try {
                    int parseInt = Integer.parseInt(str3);
                    if (parseInt >= 0 && parseInt < accounts.size()) {
                        find.phoneAccountSelected(accounts.get(parseInt), false);
                        return "ok";
                    }
                } catch (NumberFormatException unused) {
                }
                return "no";
            case "reject":
                find.reject(false, null);
                return "ok";
            case "unhold":
                find.unhold();
                return "ok";
            case "dtmf":
                if (str3 == null || str3.isEmpty()) {
                    return "no";
                }
                find.playDtmfTone(str3.charAt(0));
                Handler handler = callService.main;
                Objects.requireNonNull(find);
                handler.postDelayed(new Runnable() { // from class: net.gingerbread.launcher.CallService$$ExternalSyntheticLambda0
                    @Override // java.lang.Runnable
                    public final void run() {
                        find.stopDtmfTone();
                    }
                }, 150L);
                return "ok";
            case "hold":
                find.hold();
                return "ok";
            case "mute":
                callService.setMuted(equals);
                return "ok";
            case "bluetooth":
                callService.setAudioRoute(equals ? 2 : 5);
                return "ok";
            default:
                return "no";
        }
    }
}
