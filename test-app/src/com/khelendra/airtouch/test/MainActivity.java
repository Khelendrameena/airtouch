package com.khelendra.airtouch.test;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayDeque;
import java.util.ArrayList;

/**
 * AirTouch Test — Play Protect-safe version.
 * Wahi ultrasonic engine, graph, auto-tune aur sensitivity, lekin
 * Accessibility / overlay / background service bilkul nahi. Gestures
 * neeche wale demo area ko chalate hain, taaki phone control se pehle
 * pata chal jaye ki is phone par air-tap detect hota bhi hai ya nahi.
 */
public class MainActivity extends Activity implements State.Action {
    private Engine eng;
    private TextView status, big, log, sensLabel, warn, demoTitle;
    private Button startBtn;
    private Graph graph;
    private ScrollView demoScroll;
    private final ArrayList<TextView> items = new ArrayList<TextView>();
    private final StringBuilder logBuf = new StringBuilder();
    private int highlighted = -1, opened = -1;
    private float dp;

    private static final String[] NAMES = {
        "📷 Camera", "🖼️ Gallery", "🎵 Music", "💬 Messages", "📞 Phone",
        "🌐 Browser", "⚙️ Settings", "🕐 Clock", "📅 Calendar", "🧮 Calculator",
        "📝 Notes", "🗺️ Maps", "☀️ Weather", "✉️ Mail", "🔦 Torch",
        "📁 Files", "🎮 Games", "📺 Video", "🛒 Store", "❤️ Health",
        "📚 Books", "🎙️ Recorder", "🔐 Passwords", "🧭 Compass", "💡 Ideas",
        "🏃 Fitness", "🍔 Food", "✈️ Travel", "💰 Wallet", "⭐ Favourites"
    };

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        eng = Engine.get(this);
        State.action = this;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int)(16*dp), (int)(14*dp), (int)(16*dp), (int)(12*dp));
        root.setBackgroundColor(Color.rgb(8,14,24));

        root.addView(tv("AirTouch Test ✋", 24, Color.WHITE, true));
        root.addView(tv("Bina camera ultrasound air-tap — ye test version hai, phone control nahi karta. "
                + "Gestures neeche wali demo list ko chalayenge.", 12, Color.rgb(150,180,200), false));
        warn = tv("", 12, Color.rgb(255,190,60), false); root.addView(warn);

        big = tv("SCROLL mode  •  taps 0", 18, Color.rgb(80,240,220), true);
        big.setPadding(0,(int)(8*dp),0,0); root.addView(big);
        status = tv("Band hai", 12, Color.rgb(170,190,205), false); root.addView(status);

        graph = new Graph(this);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, (int)(125*dp));
        gp.topMargin = (int)(6*dp); gp.bottomMargin = (int)(4*dp);
        root.addView(graph, gp);
        root.addView(tv("Teal = motion, peeli = threshold, hara = haath paas, laal = haath door. "
                + "Haath hilane par teal peeli se upar jaani chahiye.", 11, Color.rgb(130,155,175), false));

        startBtn = btn("▶  Test shuru karo", Color.rgb(0,150,160));
        startBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggle(); } });
        root.addView(startBtn);

        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        Button cal = btn("🎯 Calibrate", Color.rgb(30,50,75));
        cal.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (eng.running) eng.calibrate(); else toast("Pehle test shuru karo"); } });
        Button tune = btn("📡 Auto-tune", Color.rgb(30,50,75));
        tune.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (eng.running) eng.autoTune(); else toast("Pehle test shuru karo"); } });
        Button stop = btn("⏹ Band", Color.rgb(160,45,45));
        stop.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            eng.stop(); refresh(); } });
        row.addView(cal, new LinearLayout.LayoutParams(0,-2,1.2f));
        row.addView(tune, new LinearLayout.LayoutParams(0,-2,1.2f));
        row.addView(stop, new LinearLayout.LayoutParams(0,-2,0.8f));
        root.addView(row);

        sensLabel = tv("", 13, Color.WHITE, true);
        sensLabel.setPadding(0,(int)(8*dp),0,0); root.addView(sensLabel);
        SeekBar sens = new SeekBar(this);
        sens.setMax(145);                       // 0.05 .. 1.50
        sens.setProgress((int)(eng.threshold*100) - 5);
        sens.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                eng.threshold = (p + 5) / 100.0; updateSens(); graph.invalidate(); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(sens);
        updateSens();

        demoTitle = tv("Demo area — 1 tap down • 2 tap up • 3 tap SELECT • proximity 1s = Back",
                12, Color.rgb(180,200,215), true);
        demoTitle.setPadding(0,(int)(6*dp),0,(int)(4*dp));
        root.addView(demoTitle);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding((int)(4*dp),(int)(4*dp),(int)(4*dp),(int)(4*dp));
        for (int i = 0; i < NAMES.length; i++) {
            final int idx = i;
            TextView t = tv((i+1) + ".   " + NAMES[i], 16, Color.WHITE, false);
            t.setPadding((int)(14*dp),(int)(13*dp),(int)(14*dp),(int)(13*dp));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                highlighted = idx; paintItems();
                State.emit("Haath se chuna: " + NAMES[idx] + "  (gesture test ke liye air-tap karo)");
            }});
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
            lp.bottomMargin = (int)(6*dp);
            list.addView(t, lp);
            items.add(t);
        }
        demoScroll = new ScrollView(this);
        demoScroll.addView(list);
        demoScroll.setBackgroundColor(Color.rgb(12,22,36));
        root.addView(demoScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        paintItems();

        log = tv("Log yahan dikhega…", 11, Color.rgb(150,220,200), false);
        log.setPadding(0,(int)(6*dp),0,0);
        root.addView(log, new LinearLayout.LayoutParams(-1, (int)(62*dp)));
        root.addView(tv("⚠️ Phone ka speaker/mic 19 kHz par kamzor hota hai — 20–50 cm, shaant kamra, volume full, "
                + "headphones hatao. Graph hi sach batayega. Koi audio save/bheja nahi jata, sirf mic permission hai.",
                11, Color.rgb(130,155,175), false));

        setContentView(root);

        State.listener = new State.Listener() { public void onEvent(String s) {
            logBuf.insert(0, "• " + s + "\n");
            if (logBuf.length() > 2500) logBuf.setLength(2500);
            log.setText(logBuf.toString()); refresh();
        }};
        eng.ui = new Engine.Ui() { public void frame(double m, double u, double d, double c) {
            graph.push(m, u, d); status.setText(eng.status + "   •   carrier " + String.format("%.3f", c)
                    + "   •   motion " + String.format("%.2f", m));
        }};
        refresh();
    }

    // ---------- demo actions (gestures yahi chalate hain) ----------
    public void scroll(final boolean down) {
        demoScroll.post(new Runnable() { public void run() {
            int step = Math.max((int)(220*dp), demoScroll.getHeight() * 2 / 3);
            demoScroll.smoothScrollBy(0, down ? step : -step);
        }});
    }
    public void highlightNext(boolean first) {
        if (first || highlighted < 0) {
            // jo item abhi screen par dikh raha hai, wahin se shuru karo
            int y = demoScroll.getScrollY(); highlighted = 0;
            for (int i = 0; i < items.size(); i++)
                if (items.get(i).getTop() + items.get(i).getHeight() > y + 8*dp) { highlighted = i; break; }
        } else highlighted = (highlighted + 1) % items.size();
        paintItems(); bringIntoView(highlighted);
    }
    public void openHighlighted() {
        if (highlighted < 0) { highlightNext(true); return; }
        opened = highlighted; paintItems(); bringIntoView(opened);
        toast("Khul gaya (demo): " + NAMES[opened]);
    }
    public void clearHighlight() { highlighted = -1; paintItems(); }
    public void backDemo() {
        highlighted = -1; opened = -1; State.selectMode = false; paintItems();
        demoScroll.post(new Runnable() { public void run() { demoScroll.smoothScrollTo(0, 0); } });
    }
    private void bringIntoView(final int i) {
        demoScroll.post(new Runnable() { public void run() {
            View t = items.get(i);
            int top = t.getTop(), bot = t.getBottom(), y = demoScroll.getScrollY(), h = demoScroll.getHeight();
            if (top < y + 8*dp) demoScroll.smoothScrollTo(0, Math.max(0, (int)(top - 8*dp)));
            else if (bot > y + h - 8*dp) demoScroll.smoothScrollTo(0, (int)(bot - h + 12*dp));
        }});
    }
    private void paintItems() {
        for (int i = 0; i < items.size(); i++) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(12*dp);
            if (i == opened) { g.setColor(Color.rgb(0,110,80)); g.setStroke((int)(3*dp), Color.rgb(90,255,190)); }
            else if (i == highlighted) { g.setColor(Color.rgb(10,70,85)); g.setStroke((int)(3*dp), Color.rgb(0,230,220)); }
            else { g.setColor(Color.rgb(22,36,56)); g.setStroke((int)(1*dp), Color.rgb(40,60,85)); }
            items.get(i).setBackground(g);
            items.get(i).setText((i+1) + ".   " + NAMES[i]
                    + (i == opened ? "     ✓ OPEN" : i == highlighted ? "     ◀ selected" : ""));
        }
    }

    private void toggle() {
        if (eng.running) { eng.stop(); refresh(); return; }
        if (!hasMic()) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1); return; }
        if (!eng.start()) toast(eng.status);
        refresh();
    }
    private boolean hasMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }
    public void onRequestPermissionsResult(int q, String[] p, int[] r) {
        if (hasMic()) { eng.start(); refresh(); } else toast("Mic ke bina ultrasound sunai nahi dega");
    }
    protected void onDestroy() { eng.stop(); super.onDestroy(); }

    private void refresh() {
        big.setText(State.modeName() + " mode  •  taps " + State.totalTaps
                + (highlighted >= 0 ? "  •  " + NAMES[highlighted] : ""));
        demoTitle.setText(State.selectMode
                ? "Demo area — SELECT: 1 tap agla item • 2 tap open • 3 tap SCROLL • proximity 1s = Back"
                : "Demo area — SCROLL: 1 tap down • 2 tap up • 3 tap SELECT • proximity 1s = Back");
        status.setText(eng.status);
        startBtn.setText(eng.running ? "⏸  Test band karo" : "▶  Test shuru karo");
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        String w = "";
        if (am != null) {
            int v = am.getStreamVolume(AudioManager.STREAM_MUSIC), mx = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (mx > 0 && v < mx * 0.6) w += "🔊 Media volume kam hai (" + v + "/" + mx + ") — badhao.\n";
            if (am.isWiredHeadsetOn() || am.isBluetoothA2dpOn()) w += "🎧 Headphones/Bluetooth laga hai — hata do.";
        }
        warn.setText(w);
    }
    protected void onResume() { super.onResume(); refresh(); }

    private void updateSens() {
        sensLabel.setText("Sensitivity threshold: " + String.format("%.2f", eng.threshold)
                + (eng.threshold < 0.18 ? "   (bahut sensitive)" : eng.threshold > 0.7 ? "   (kam sensitive)" : "")
                + "   — detect na ho to baayein, apne aap ho to daayein");
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    private TextView tv(String s, int sp, int col, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(col);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.12f); return t;
    }
    private Button btn(String s, int col) {
        Button b = new Button(this); b.setText(s); b.setTextColor(Color.WHITE);
        b.setBackgroundColor(col); b.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int)(48*dp));
        lp.topMargin = (int)(6*dp); lp.rightMargin = (int)(3*dp); lp.leftMargin = (int)(3*dp);
        b.setLayoutParams(lp); return b;
    }

    class Graph extends View {
        final ArrayDeque<double[]> hist = new ArrayDeque<double[]>();
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Graph(Context c) { super(c); setBackgroundColor(Color.rgb(12,22,36)); }
        void push(double m, double u, double d) {
            hist.addLast(new double[]{m, u, d});
            while (hist.size() > 140) hist.removeFirst();
            invalidate();
        }
        protected void onDraw(Canvas c) {
            int W = getWidth(), Hh = getHeight();
            double max = Math.max(1.2, eng.threshold * 2.2);
            for (double[] v : hist) max = Math.max(max, v[0] * 1.1);
            float ty = (float) (Hh - eng.threshold / max * (Hh - 12) - 6);
            p.setColor(Color.rgb(255,190,60)); p.setStrokeWidth(2.5f * dp);
            c.drawLine(0, ty, W, ty, p);
            p.setTextSize(11 * dp);
            c.drawText("threshold " + String.format("%.2f", eng.threshold), 8 * dp, ty - 5 * dp, p);
            if (hist.size() < 2) {
                p.setColor(Color.rgb(130,155,175)); p.setTextSize(13 * dp);
                c.drawText("Test shuru karo — signal yahan dikhega", 14 * dp, Hh / 2f, p); return;
            }
            int[] cols = {Color.rgb(0,230,220), Color.rgb(90,230,130), Color.rgb(255,100,90)};
            for (int k = 2; k >= 0; k--) {
                p.setColor(cols[k]); p.setStrokeWidth((k == 0 ? 3f : 1.6f) * dp);
                float px = -1, py = 0; int i = 0;
                for (double[] v : hist) {
                    float x = W * i / 139f;
                    float y = (float) (Hh - Math.min(v[k], max) / max * (Hh - 12) - 6);
                    if (px >= 0) c.drawLine(px, py, x, y, p);
                    px = x; py = y; i++;
                }
            }
        }
    }
}
