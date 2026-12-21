package com.khelendra.airtouch.test;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.os.Handler;
import android.os.Looper;

/**
 * Ultrasonic air-tap engine (SoundWave style, original implementation).
 *
 * Speaker ek lagatar ~19 kHz tone bajata hai, mic sunta hai. Haath phone ki
 * taraf aata hai to echo ki frequency upar shift hoti hai (Doppler, ~50-150 Hz),
 * door jaata hai to neeche. Har 2048-sample block par carrier ke dono taraf
 * sidebands naape jaate hain (Goertzel), calibration baseline se zyada energy
 * = motion. Carrier amplitude ka badlav bhi joda jata hai, kyunki phone ke
 * paas haath aane se direct+echo interference badalta hai — kamzor phone
 * speaker/mic par yahi aksar zyada bharosemand signal hota hai.
 *
 * Ek "air tap" = motion ka ek episode (threshold ke upar, phir shaant).
 * 1 second ki window me episodes gin kar 1 / 2 / 3 tap gesture banta hai.
 */
public class Engine implements SensorEventListener {
    public interface Ui { void frame(double motion, double up, double down, double carrier); }

    private static Engine I;
    public static synchronized Engine get(Context c) {
        if (I == null) I = new Engine(c.getApplicationContext());
        return I;
    }

    private final Context ctx;
    private final Handler H = new Handler(Looper.getMainLooper());
    public Ui ui;
    public volatile boolean running = false;
    public volatile int freq = 19000;
    public volatile double threshold = 0.30;   // live slider se badalta hai
    public volatile double motion = 0, upE = 0, downE = 0, carrier = 0;
    public volatile String status = "Band hai";
    public volatile boolean calibrating = false, tuning = false;

    private static final int N = 2048;
    private static final int[] OFFS = {-210, -130, -70, 0, 70, 130, 210};
    private int fs = 48000;
    private AudioTrack track;
    private AudioRecord rec;
    private Thread thread;
    private double[] base = null, smooth = null;
    private double[] calSum; private int calN = 0;
    private final double[] hann = new double[N];

    // tap state machine
    private boolean inEpisode = false;
    private int aboveN = 0, quietN = 0, tapCount = 0;
    private long episodeStart = 0, lastTapEnd = 0, refractoryTill = 0;

    // proximity
    private SensorManager sm; private Sensor prox;
    private long coveredSince = 0; private boolean backFired = false;

    private Engine(Context c) {
        ctx = c;
        for (int i = 0; i < N; i++) hann[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (N - 1));
    }

    // ---------- tone ----------
    private void startTone(int f) {
        stopTone();
        int len = fs; // 1 second, f poora number hai to loop saaf judta hai
        short[] buf = new short[len];
        for (int i = 0; i < len; i++)
            buf[i] = (short) (Math.sin(2 * Math.PI * f * i / (double) fs) * 30000);
        track = new AudioTrack(
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                new AudioFormat.Builder().setSampleRate(fs)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                len * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
        track.write(buf, 0, len);
        track.setLoopPoints(0, len, -1);
        track.play();
    }
    private void stopTone() {
        if (track != null) { try { track.pause(); track.flush(); track.release(); } catch (Exception e) {} track = null; }
    }

    // ---------- start/stop ----------
    public synchronized boolean start() {
        if (running) return true;
        fs = 48000;
        int min = AudioRecord.getMinBufferSize(fs, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) { fs = 44100; min = AudioRecord.getMinBufferSize(fs, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT); }
        int[] sources = {MediaRecorder.AudioSource.UNPROCESSED, MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC};
        rec = null;
        for (int s : sources) {
            try {
                AudioRecord r = new AudioRecord(s, fs, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, Math.max(min, N * 4));
                if (r.getState() == AudioRecord.STATE_INITIALIZED) { rec = r; break; }
                r.release();
            } catch (Exception e) {}
        }
        if (rec == null) { status = "Mic nahi khula — permission check karo"; return false; }
        // AGC / noise suppression / echo cancel ultrasonic signal ko kha jate hain
        try { int id = rec.getAudioSessionId();
            if (AutomaticGainControl.isAvailable()) { AutomaticGainControl e = AutomaticGainControl.create(id); if (e != null) e.setEnabled(false); }
            if (NoiseSuppressor.isAvailable()) { NoiseSuppressor e = NoiseSuppressor.create(id); if (e != null) e.setEnabled(false); }
            if (AcousticEchoCanceler.isAvailable()) { AcousticEchoCanceler e = AcousticEchoCanceler.create(id); if (e != null) e.setEnabled(false); }
        } catch (Exception e) {}

        running = true; base = null; smooth = null; tapCount = 0; inEpisode = false;
        startTone(freq);
        rec.startRecording();
        calibrate();
        sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        prox = sm != null ? sm.getDefaultSensor(Sensor.TYPE_PROXIMITY) : null;
        if (prox != null) sm.registerListener(this, prox, SensorManager.SENSOR_DELAY_UI);
        thread = new Thread(new Runnable() { public void run() { loop(); } }, "airtouch");
        thread.start();
        status = "Chal raha hai • " + freq + " Hz";
        return true;
    }

    public synchronized void stop() {
        running = false; tuning = false; calibrating = false;
        if (sm != null) sm.unregisterListener(this);
        stopTone();
        if (rec != null) { try { rec.stop(); rec.release(); } catch (Exception e) {} rec = null; }
        motion = upE = downE = carrier = 0;
        status = "Band hai";
    }

    public void calibrate() {
        calSum = new double[OFFS.length]; calN = 0; calibrating = true;
        State.emit("Calibration — haath door rakho, 2 second shaant…");
    }

    /** 17.5-20 kHz sweep karke wo frequency chunta hai jahan carrier sabse saaf mile. */
    public void autoTune() {
        if (!running || tuning) return;
        tuning = true;
        new Thread(new Runnable() { public void run() {
            int bestF = freq; double bestScore = -1;
            StringBuilder sb = new StringBuilder();
            for (int f = 17500; f <= 20000 && running; f += 250) {
                freq = f; startTone(f); base = null; smooth = null;
                status = "Auto-tune… " + f + " Hz";
                try { Thread.sleep(450); } catch (Exception e) {}
                double[] m = lastMags;
                if (m == null) continue;
                double side = m[0] + m[1] + m[2] + m[4] + m[5] + m[6];
                double score = m[3] / Math.sqrt(side + 1e-9);
                sb.append(f / 1000.0).append("k:").append(String.format("%.3f", m[3])).append("  ");
                if (score > bestScore) { bestScore = score; bestF = f; }
            }
            freq = bestF; startTone(bestF); tuning = false;
            status = "Chal raha hai • " + bestF + " Hz";
            State.emit("Auto-tune: sabse saaf " + bestF + " Hz  [" + sb.toString().trim() + "]");
            calibrate();
        }}).start();
    }

    private volatile double[] lastMags;

    private void loop() {
        short[] buf = new short[N];
        while (running) {
            int got = 0;
            while (got < N && running) {
                int r = rec == null ? -1 : rec.read(buf, got, N - got);
                if (r <= 0) break;
                got += r;
            }
            if (got < N) { if (running) try { Thread.sleep(20); } catch (Exception e) {} continue; }
            double[] m = mags(buf);
            lastMags = m;
            if (smooth == null) smooth = m.clone();
            else for (int i = 0; i < m.length; i++) smooth[i] += 0.45 * (m[i] - smooth[i]);
            carrier = smooth[3];

            if (calibrating) {
                for (int i = 0; i < m.length; i++) calSum[i] += m[i];
                if (++calN >= 45) {   // ~2 second
                    base = new double[m.length];
                    for (int i = 0; i < m.length; i++) base[i] = calSum[i] / calN;
                    calibrating = false;
                    State.emit(base[3] < 0.003
                        ? "⚠️ Tone mic tak lagbhag pahunch hi nahi rahi (carrier " + String.format("%.4f", base[3]) + ") — volume full karo, headphones hatao, Auto-tune chalao"
                        : "Calibration ho gaya ✓ carrier " + String.format("%.3f", base[3]) + " — ab haath phone ki taraf le jao");
                }
                postUi(); continue;
            }
            if (base == null || tuning) { postUi(); continue; }

            double sideBase = base[0] + base[1] + base[2] + base[4] + base[5] + base[6];
            double den = Math.max(sideBase, base[3] * 0.004 + 1e-6);
            double up = 0, down = 0;
            for (int i = 4; i < 7; i++) up += Math.max(0, smooth[i] - base[i] * 1.08);
            for (int i = 0; i < 3; i++) down += Math.max(0, smooth[i] - base[i] * 1.08);
            upE = up / den; downE = down / den;
            double carrierDev = base[3] > 1e-6 ? Math.abs(smooth[3] - base[3]) / base[3] : 0;
            motion = upE + downE + carrierDev * 2.0;

            // shaant halat me baseline ko bahut dheere drift hone do (garmi/volume badlav)
            if (motion < threshold * 0.4 && !inEpisode)
                for (int i = 0; i < m.length; i++) base[i] += 0.004 * (smooth[i] - base[i]);

            detect();
            postUi();
        }
    }

    private void detect() {
        long now = System.currentTimeMillis();
        if (!inEpisode) {
            if (motion > threshold && now > refractoryTill) {
                if (++aboveN >= 2) { inEpisode = true; episodeStart = now; quietN = 0; }
            } else aboveN = 0;
        } else {
            if (motion < threshold * 0.5) quietN++; else quietN = 0;
            boolean ended = quietN >= 3;                    // ~130 ms shaant
            boolean tooLong = now - episodeStart > 1400;    // lagatar hilna tap nahi hai
            if (ended || tooLong) {
                inEpisode = false; aboveN = 0;
                refractoryTill = now + 180;
                if (!tooLong && now - episodeStart >= 70) {
                    tapCount++; State.totalTaps++; lastTapEnd = now;
                    State.emit("✋ Air tap " + tapCount + "  (aur tap ke liye 1s ke andar phir karo)");
                    if (tapCount >= 3) { int c = 3; tapCount = 0; State.gesture(c); }
                } else if (tooLong) State.emit("Bahut lambi movement — tap nahi gina");
            }
        }
        if (tapCount > 0 && !inEpisode && now - lastTapEnd > 1000) {
            int c = tapCount; tapCount = 0; State.gesture(c);
        }
    }

    private double[] mags(short[] buf) {
        double[] out = new double[OFFS.length];
        for (int k = 0; k < OFFS.length; k++) {
            double f = freq + OFFS[k];
            double w = 2 * Math.PI * f / fs, cw = Math.cos(w), coeff = 2 * cw, sw = Math.sin(w);
            double s0 = 0, s1 = 0, s2 = 0;
            for (int i = 0; i < N; i++) {
                s0 = buf[i] / 32768.0 * hann[i] + coeff * s1 - s2;
                s2 = s1; s1 = s0;
            }
            double re = s1 - s2 * cw, im = s2 * sw;
            out[k] = Math.sqrt(re * re + im * im) * 4.0 / N;
        }
        return out;
    }

    private long lastUi = 0;
    private void postUi() {
        long now = System.currentTimeMillis();
        if (ui == null || now - lastUi < 45) return;
        lastUi = now;
        final double mo = motion, u = upE, d = downE, c = carrier;
        H.post(new Runnable() { public void run() { if (ui != null) ui.frame(mo, u, d, c); } });
    }

    // ---------- proximity = Back ----------
    public void onSensorChanged(SensorEvent e) {
        float v = e.values[0], max = prox != null ? prox.getMaximumRange() : 5;
        boolean covered = v < Math.min(max, 5f) * 0.9f;
        long now = System.currentTimeMillis();
        if (covered) {
            if (coveredSince == 0) coveredSince = now;
            else if (!backFired && now - coveredSince >= 1000) { backFired = true; State.back(); }
        } else { coveredSince = 0; backFired = false; }
    }
    public void onAccuracyChanged(Sensor s, int a) {}
}
