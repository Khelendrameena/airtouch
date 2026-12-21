package com.khelendra.airtouch.test;

import android.os.Handler;
import android.os.Looper;

/**
 * Test version ka state. Koi Accessibility nahi — gestures sirf is app ke
 * andar wale demo area ko chalate hain (list scroll / item select).
 */
public class State {
    public interface Listener { void onEvent(String s); }
    public interface Action {
        void scroll(boolean down);
        void highlightNext(boolean first);
        void openHighlighted();
        void clearHighlight();
        void backDemo();
    }

    public static boolean selectMode = false;
    public static Listener listener;
    public static Action action;
    public static String lastEvent = "—";
    public static int totalTaps = 0;
    private static final Handler H = new Handler(Looper.getMainLooper());

    public static String modeName() { return selectMode ? "SELECT" : "SCROLL"; }

    public static void emit(final String s) {
        lastEvent = s;
        H.post(new Runnable() { public void run() {
            if (listener != null) listener.onEvent(s);
        }});
    }

    /** count = 1, 2 ya 3 air taps. Engine thread se aata hai, isliye UI kaam main thread par. */
    public static void gesture(final int count) {
        H.post(new Runnable() { public void run() {
            String what;
            if (count >= 3) {
                selectMode = !selectMode;
                if (action != null) { if (selectMode) action.highlightNext(true); else action.clearHighlight(); }
                what = "Mode badla → " + modeName();
            } else if (!selectMode) {
                what = count == 1 ? "Demo list scroll DOWN" : "Demo list scroll UP";
                if (action != null) action.scroll(count == 1);
            } else {
                what = count == 1 ? "Agla item highlight" : "Highlighted item OPEN";
                if (action != null) { if (count == 1) action.highlightNext(false); else action.openHighlighted(); }
            }
            emit(count + " tap  •  " + what);
        }});
    }

    public static void back() {
        H.post(new Runnable() { public void run() {
            if (action != null) action.backDemo();
            emit("Proximity 1s  •  BACK (demo me: selection saaf, list upar)");
        }});
    }
}
