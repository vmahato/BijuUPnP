package com.biju.upnp;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.*;
import android.widget.Toast;
import androidx.core.app.NotificationCompat;

public class ServerService extends Service {
    static String url;               // null when stopped
    static String startedName;
    static int startedPort;
    static Runnable listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private UpnpServer server;
    private WifiManager.MulticastLock multicast;
    private WifiManager.WifiLock wifi;
    private PowerManager.WakeLock wake;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && "STOP".equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("srv", "Server", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, ServerService.class).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new NotificationCompat.Builder(this, "srv").setSmallIcon(R.drawable.ic_fg).setContentTitle(Shares.name(this))
            .setContentText("Media server is running").setContentIntent(open).setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW).addAction(0, "Stop", stop).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
        if (i != null && "RESTART".equals(i.getAction()) && server != null) {
            server.stop();
            server = null;
            url = null;
            // Short delay so the old "goodbye" message goes out before the new "alive"
            handler.postDelayed(this::startServer, 1000);
            if (listener != null) listener.run();
        } else startServer();
        return START_STICKY;
    }

    @Override public void onCreate() {
        super.onCreate();
        WifiManager w = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        multicast = w.createMulticastLock("upnp"); multicast.acquire();
        wifi = w.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "upnp"); wifi.acquire();
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "upnp:srv"); wake.acquire();
    }

    private void startServer() {
        if (server != null) return;
        try {
            UpnpServer s = new UpnpServer(getApplicationContext());
            startedName = Shares.name(this);
            startedPort = Shares.port(this);
            s.start();
            server = s;
            url = s.base;
            if (listener != null) listener.run();
        } catch (Exception e) {
            Toast.makeText(this, "Could not start: " + e.getMessage(), Toast.LENGTH_LONG).show();
            stopSelf();
        }
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (server != null) server.stop();
        if (multicast != null && multicast.isHeld()) multicast.release();
        if (wifi != null && wifi.isHeld()) wifi.release();
        if (wake != null && wake.isHeld()) wake.release();
        url = null;
        if (listener != null) listener.run();
    }
}
