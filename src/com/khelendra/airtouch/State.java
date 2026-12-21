package com.khelendra.airtouch;

import android.os.Handler;
import android.os.Looper;

/** Shared app state + gesture -> action controller. */
public class State {
    public interface Listener { void onEvent(String s); }

    public static boolean selectMode = false;
    public static boolean control = false;      // false = sirf test, phone control nahi
    public static Listener listener;
    public static String lastEvent = "—";
    public static int totalTaps = 0;
    private static final Handler H = new Handler(Looper.getMainLooper());

    public static String modeName() { return selectMode ? "SELECT" : "SCROLL"; }

    public static void emit(final String s) {
        lastEvent = s;
        H.post(new Runnable() { public void run() {
            if (listener != null) listener.onEvent(s);
            TouchService.refreshNotification();
        }});
    }

    /** count = 1, 2 ya 3 air taps (ek window ke andar gine gaye) */
    public static void gesture(int count) {
        AirAccessibilityService a = AirAccessibilityService.instance;
        boolean canAct = control && a != null;
        String what;
        if (count >= 3) {
            selectMode = !selectMode;
            if (a != null) { if (selectMode && canAct) a.highlightNext(true); else a.clearHighlight(); }
            what = "Mode badla → " + modeName();
        } else if (!selectMode) {
            what = count == 1 ? "Scroll DOWN" : "Scroll UP";
            if (canAct) a.scroll(count == 1);
        } else {
            what = count == 1 ? "Agla icon highlight" : "Highlighted icon OPEN";
            if (canAct) { if (count == 1) a.highlightNext(false); else a.clickHighlighted(); }
        }
        if (!canAct) what += control ? "  (Accessibility ON nahi hai)" : "  (test mode)";
        emit(count + " tap  •  " + what);
    }

    public static void back() {
        AirAccessibilityService a = AirAccessibilityService.instance;
        if (control && a != null) { a.goBack(); emit("Proximity 1s  •  BACK"); }
        else emit("Proximity 1s  •  BACK" + (control ? "  (Accessibility ON nahi hai)" : "  (test mode)"));
    }
}
