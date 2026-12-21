package com.khelendra.airtouch;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayDeque;

public class MainActivity extends Activity {
    private Engine eng;
    private TextView status, big, log, sensLabel, warn;
    private Button startBtn;
    private Graph graph;
    private final StringBuilder logBuf = new StringBuilder();
    private float dp;

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        eng = Engine.get(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int)(18*dp), (int)(18*dp), (int)(18*dp), (int)(24*dp));
        root.setBackgroundColor(Color.rgb(8,14,24));

        root.addView(tv("AirTouch ✋", 28, Color.WHITE, true));
        root.addView(tv("Bina camera, bina chhuye — ultrasound air-tap se phone chalao", 13, Color.rgb(150,180,200), false));
        warn = tv("", 13, Color.rgb(255,190,60), false); root.addView(warn);

        big = tv("SCROLL mode  •  taps 0", 20, Color.rgb(80,240,220), true);
        big.setPadding(0,(int)(14*dp),0,(int)(4*dp)); root.addView(big);
        status = tv("Band hai", 13, Color.rgb(170,190,205), false); root.addView(status);

        graph = new Graph(this);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, (int)(170*dp));
        gp.topMargin = (int)(10*dp); gp.bottomMargin = (int)(6*dp);
        root.addView(graph, gp);
        root.addView(tv("Graph: teal = motion, peeli line = threshold, hara = haath paas (Doppler up), laal = haath door. "
                + "Haath hilane par teal line peeli se upar jaani chahiye — nahi ja rahi to sensitivity badhao ya Auto-tune chalao.",
                12, Color.rgb(130,155,175), false));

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
        row.addView(cal, new LinearLayout.LayoutParams(0,-2,1));
        row.addView(tune, new LinearLayout.LayoutParams(0,-2,1));
        root.addView(row);

        sensLabel = tv("", 14, Color.WHITE, true);
        sensLabel.setPadding(0,(int)(12*dp),0,0); root.addView(sensLabel);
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
        root.addView(tv("Detect na ho → slider BAayein (kam threshold). Apne aap trigger ho → DAayein. "
                + "Code edit karne ki zaroorat nahi, ye live badalta hai.", 12, Color.rgb(130,155,175), false));
        updateSens();

        final CheckBox ctrl = new CheckBox(this);
        ctrl.setText("Phone control ON  (band = sirf test, kuch hoga nahi)");
        ctrl.setTextColor(Color.WHITE); ctrl.setTextSize(14);
        ctrl.setChecked(State.control);
        ctrl.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean on) {
                State.control = on;
                if (on && AirAccessibilityService.instance == null)
                    toast("Accessibility me AirTouch ON karo, tabhi control chalega");
            }});
        root.addView(ctrl);

        Button acc = btn("♿  Accessibility settings kholo", Color.rgb(30,50,75));
        acc.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } });
        root.addView(acc);

        Button bg = btn("🌙  Background me chalao (dusri apps me use karo)", Color.rgb(0,120,90));
        bg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (!hasMic()) { askMic(); return; }
            State.control = true; ctrl.setChecked(true);
            Intent i = new Intent(MainActivity.this, TouchService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
            refresh();
            toast("Chal raha hai — notification me STOP hamesha rahega");
        }});
        root.addView(bg);

        Button stop = btn("⏹  SAB BAND KARO", Color.rgb(160,45,45));
        stop.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            startService(new Intent(MainActivity.this, TouchService.class).setAction("STOP"));
            eng.stop(); State.control = false; ctrl.setChecked(false); refresh();
        }});
        root.addView(stop);

        root.addView(tv("\nGestures\n"
                + "Air tap = haath phone ke mic/speaker ki taraf ek baar le jao, phir wapas aur ek pal shaant.\n\n"
                + "SCROLL mode:   1 tap = scroll down   •   2 tap = scroll up   •   3 tap = SELECT\n"
                + "SELECT mode:   1 tap = agla icon   •   2 tap = icon open   •   3 tap = SCROLL\n"
                + "Proximity sensor 1 second dhako = Back\n\n"
                + "Setup: mic allow karo → Accessibility me AirTouch ON karo. Android 13+ par option greyed ho to: "
                + "App info → ⋮ (3 dots) → Allow restricted settings. Media volume badhao, headphones/Bluetooth audio hata do.\n\n"
                + "⚠️ Sach baat: phone ka speaker/mic 19 kHz par kamzor hota hai. Range lagbhag 20–50 cm, shaant kamra chahiye, "
                + "aur kuch phones par ye theek se kaam hi nahi karta. Graph hi sach batayega — haath hilane par teal line saaf uthti hai to chalega, "
                + "nahi uthti to hardware ki limit hai, code ki nahi. Koi audio record/save/bheja nahi jata.",
                13, Color.rgb(180,200,215), false));

        root.addView(tv("\nLog", 15, Color.WHITE, true));
        log = tv("", 12, Color.rgb(150,220,200), false);
        root.addView(log);

        ScrollView sv = new ScrollView(this); sv.addView(root);
        sv.setBackgroundColor(Color.rgb(8,14,24));
        setContentView(sv);

        State.listener = new State.Listener() { public void onEvent(String s) {
            logBuf.insert(0, "• " + s + "\n");
            if (logBuf.length() > 4000) logBuf.setLength(4000);
            log.setText(logBuf.toString()); refresh();
        }};
        eng.ui = new Engine.Ui() { public void frame(double m, double u, double d, double c) {
            graph.push(m, u, d); status.setText(eng.status + "   •   carrier " + String.format("%.3f", c)
                    + "   •   motion " + String.format("%.2f", m));
        }};
        refresh();
    }

    private void toggle() {
        if (eng.running) { eng.stop(); refresh(); return; }
        if (!hasMic()) { askMic(); return; }
        if (!eng.start()) toast(eng.status);
        refresh();
    }
    private boolean hasMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }
    private void askMic() {
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, 1);
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
    }
    public void onRequestPermissionsResult(int q, String[] p, int[] r) {
        if (hasMic()) { eng.start(); refresh(); } else toast("Mic ke bina ultrasound sunai nahi dega");
    }

    private void refresh() {
        big.setText(State.modeName() + " mode  •  taps " + State.totalTaps
                + (AirAccessibilityService.instance != null ? "  •  Accessibility ✓" : "  •  Accessibility OFF"));
        status.setText(eng.status);
        startBtn.setText(eng.running ? "⏸  Test band karo" : "▶  Test shuru karo");
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        String w = "";
        if (am != null) {
            int v = am.getStreamVolume(AudioManager.STREAM_MUSIC), mx = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (mx > 0 && v < mx * 0.6) w += "🔊 Media volume kam hai (" + v + "/" + mx + ") — badhao, warna tone mic tak nahi pahunchegi.\n";
            if (am.isWiredHeadsetOn() || am.isBluetoothA2dpOn()) w += "🎧 Headphones/Bluetooth audio laga hai — hata do, tone phone ke speaker se aani chahiye.";
        }
        warn.setText(w);
    }
    protected void onResume() { super.onResume(); refresh(); }

    private void updateSens() {
        sensLabel.setText("Sensitivity threshold: " + String.format("%.2f", eng.threshold)
                + (eng.threshold < 0.18 ? "   (bahut sensitive)" : eng.threshold > 0.7 ? "   (kam sensitive)" : ""));
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private TextView tv(String s, int sp, int col, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(col);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.15f); return t;
    }
    private Button btn(String s, int col) {
        Button b = new Button(this); b.setText(s); b.setTextColor(Color.WHITE);
        b.setBackgroundColor(col); b.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int)(52*dp));
        lp.topMargin = (int)(8*dp); lp.rightMargin = (int)(4*dp); lp.leftMargin = (int)(4*dp);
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
            p.setTextSize(11 * dp); p.setColor(Color.rgb(255,190,60));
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
