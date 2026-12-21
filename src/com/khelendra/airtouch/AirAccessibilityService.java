package com.khelendra.airtouch;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Scroll / icon highlight+click / Back. Highlight accessibility overlay se banta hai,
 *  isliye alag "draw over apps" permission nahi chahiye. */
public class AirAccessibilityService extends AccessibilityService {
    public static AirAccessibilityService instance;
    private final Handler H = new Handler(Looper.getMainLooper());
    private List<AccessibilityNodeInfo> nodes = new ArrayList<AccessibilityNodeInfo>();
    private int index = -1;
    private HighlightView overlay;
    private WindowManager wm;

    public void onServiceConnected() { instance = this; State.emit("Accessibility ON ✓"); }
    public boolean onUnbind(android.content.Intent i) { clearHighlight(); instance = null; return super.onUnbind(i); }
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) index = -1;
    }
    public void onInterrupt() {}

    public void goBack() { H.post(new Runnable() { public void run() { performGlobalAction(GLOBAL_ACTION_BACK); } }); }

    public void scroll(final boolean down) {
        H.post(new Runnable() { public void run() {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            AccessibilityNodeInfo s = root == null ? null : findScrollable(root);
            boolean ok = false;
            if (s != null) ok = s.performAction(down ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                                                      : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
            if (!ok) swipe(down);   // scrollable node na mile to asli swipe gesture
        }});
    }

    private AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isScrollable() && n.isVisibleToUser()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findScrollable(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }

    private void swipe(boolean down) {
        DisplayMetrics d = getResources().getDisplayMetrics();
        float x = d.widthPixels / 2f;
        float y1 = d.heightPixels * (down ? 0.75f : 0.30f);
        float y2 = d.heightPixels * (down ? 0.30f : 0.75f);
        Path p = new Path(); p.moveTo(x, y1); p.lineTo(x, y2);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 280)).build();
        dispatchGesture(g, null, null);
    }

    // ---------- SELECT mode ----------
    public void highlightNext(final boolean restart) {
        H.post(new Runnable() { public void run() {
            List<AccessibilityNodeInfo> fresh = collect();
            if (fresh.isEmpty()) { State.emit("Is screen par clickable icon nahi mile"); clearHighlight(); return; }
            if (restart || fresh.size() != nodes.size()) index = -1;
            nodes = fresh;
            index = (index + 1) % nodes.size();
            Rect r = new Rect(); nodes.get(index).getBoundsInScreen(r);
            showHighlight(r);
            CharSequence t = nodes.get(index).getText();
            if (t == null) t = nodes.get(index).getContentDescription();
            State.emit("Highlight " + (index + 1) + "/" + nodes.size() + (t != null ? "  •  " + t : ""));
        }});
    }

    public void clickHighlighted() {
        H.post(new Runnable() { public void run() {
            if (index < 0 || index >= nodes.size()) { State.emit("Pehle 1 tap se icon highlight karo"); return; }
            AccessibilityNodeInfo n = nodes.get(index);
            boolean ok = n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            if (!ok) {   // node purana pad gaya ho to us jagah tap gesture
                Rect r = new Rect(); n.getBoundsInScreen(r);
                Path p = new Path(); p.moveTo(r.centerX(), r.centerY());
                dispatchGesture(new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build(), null, null);
            }
            clearHighlight(); index = -1;
        }});
    }

    private List<AccessibilityNodeInfo> collect() {
        List<AccessibilityNodeInfo> out = new ArrayList<AccessibilityNodeInfo>();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) walk(root, out, 0);
        Collections.sort(out, new Comparator<AccessibilityNodeInfo>() {
            public int compare(AccessibilityNodeInfo a, AccessibilityNodeInfo b) {
                Rect ra = new Rect(), rb = new Rect();
                a.getBoundsInScreen(ra); b.getBoundsInScreen(rb);
                if (Math.abs(ra.top - rb.top) > 40) return ra.top - rb.top;
                return ra.left - rb.left;
            }
        });
        return out;
    }

    private void walk(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int depth) {
        if (n == null || depth > 25 || out.size() > 200) return;
        Rect r = new Rect(); n.getBoundsInScreen(r);
        if (n.isClickable() && n.isVisibleToUser() && n.isEnabled() && r.width() > 24 && r.height() > 24)
            out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out, depth + 1);
    }

    // ---------- highlight overlay ----------
    private void showHighlight(Rect r) {
        if (wm == null) wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (overlay == null) {
            overlay = new HighlightView(this);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            try { wm.addView(overlay, lp); } catch (Exception e) { overlay = null; return; }
        }
        overlay.rect = new Rect(r); overlay.invalidate();
    }

    public void clearHighlight() {
        H.post(new Runnable() { public void run() {
            if (overlay != null && wm != null) { try { wm.removeView(overlay); } catch (Exception e) {} overlay = null; }
        }});
    }

    static class HighlightView extends View {
        Rect rect = new Rect();
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        HighlightView(Context c) { super(c); }
        protected void onDraw(Canvas c) {
            if (rect.isEmpty()) return;
            float d = getResources().getDisplayMetrics().density;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4 * d); p.setColor(Color.rgb(255, 190, 60));
            c.drawRoundRect(rect.left - 6 * d, rect.top - 6 * d, rect.right + 6 * d, rect.bottom + 6 * d, 16 * d, 16 * d, p);
            p.setStrokeWidth(1.5f * d); p.setColor(Color.argb(180, 0, 220, 220));
            c.drawRoundRect(rect.left - 12 * d, rect.top - 12 * d, rect.right + 12 * d, rect.bottom + 12 * d, 20 * d, 20 * d, p);
        }
    }
}
