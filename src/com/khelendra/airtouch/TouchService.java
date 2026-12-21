package com.khelendra.airtouch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/** Background me engine zinda rakhta hai. Notification me mode + hamesha dikhta STOP. */
public class TouchService extends Service {
    public static TouchService instance;
    private static final String CH = "airtouch";

    public IBinder onBind(Intent i) { return null; }

    public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            Engine.get(this).stop();
            State.control = false;
            if (AirAccessibilityService.instance != null) AirAccessibilityService.instance.clearHighlight();
            stopForeground(true); stopSelf();
            State.emit("AirTouch band kar diya");
            return START_NOT_STICKY;
        }
        instance = this;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(new NotificationChannel(CH, "AirTouch", NotificationManager.IMPORTANCE_LOW));
        startForeground(7, build());
        Engine.get(this).start();
        return START_STICKY;
    }

    private Notification build() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent po = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, TouchService.class).setAction("STOP");
        PendingIntent ps = PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        return b.setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("AirTouch • " + State.modeName() + " mode")
                .setContentText(State.lastEvent)
                .setContentIntent(po).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "STOP", ps).build())
                .build();
    }

    public static void refreshNotification() {
        if (instance == null) return;
        try {
            NotificationManager nm = (NotificationManager) instance.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(7, instance.build());
        } catch (Exception e) {}
    }

    public void onDestroy() { instance = null; super.onDestroy(); }
}
