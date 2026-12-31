package com.biju.upnp;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.*;
import android.net.wifi.WifiManager;
import android.os.*;
import android.widget.Toast;
import androidx.core.app.NotificationCompat;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Map;

public class ServerService extends Service {
    static boolean active;           // started and not stopped by the user
    static String url;               // null while stopped or waiting for a network
    static String startedName;
    static int startedPort;
    static Runnable listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private UpnpServer server;
    private WifiManager.MulticastLock multicast;
    private WifiManager.WifiLock wifi;
    private PowerManager.WakeLock wake;
    private ConnectivityManager connectivity;

    // Polling also covers Hotspot, which has no reliable system callback
    private final Runnable monitor = new Runnable() {
        public void run() {
            if (server != null && !hasAddress(url)) dropServer();
            else if (server == null && !UpnpServer.lans().isEmpty()) startServer(false);
            handler.postDelayed(this, 3000);
        }
    };
    private final Runnable restartTask = () -> { startServer(true); handler.post(monitor); };
    // Catches quick Wi-Fi reconnects that polling could miss
    private final ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
        @Override public void onLost(Network network) { handler.post(() -> { if (active) dropServer(); }); }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        WifiManager w = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        multicast = w.createMulticastLock("upnp"); multicast.acquire();
        wifi = w.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "upnp"); wifi.acquire();
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "upnp:srv"); wake.acquire();
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager.class)
            .createNotificationChannel(new NotificationChannel("srv", "Server", NotificationManager.IMPORTANCE_LOW));
        connectivity = getSystemService(ConnectivityManager.class);
        connectivity.registerNetworkCallback(new NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET).build(), networkCallback);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && "STOP".equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
        active = true;
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, notification());
        handler.removeCallbacks(monitor);
        handler.removeCallbacks(restartTask);
        if (i != null && "RESTART".equals(i.getAction()) && server != null) {
            dropServer();
            // Short delay so the old "goodbye" goes out before the new "alive"
            handler.postDelayed(restartTask, 1000);
        } else {
            startServer(i != null);
            handler.postDelayed(monitor, 3000);
        }
        return START_STICKY;
    }

    private void startServer(boolean byUser) {
        if (server != null) return;
        try {
            UpnpServer s = new UpnpServer(getApplicationContext());
            startedName = Shares.name(this);
            startedPort = Shares.port(this);
            s.start();
            server = s;
            url = s.base;
            changed();
        } catch (Exception e) {
            // With no network, keep waiting. Other errors on a manual start are reported.
            if (byUser && !UpnpServer.lans().isEmpty()) {
                Toast.makeText(this, "Could not start: " + e.getMessage(), Toast.LENGTH_LONG).show();
                stopSelf();
            }
        }
    }

    private void dropServer() {
        if (server == null) return;
        server.stop();
        server = null;
        url = null;
        changed();
    }

    private static boolean hasAddress(String base) {
        for (Map.Entry<NetworkInterface, InetAddress> e : UpnpServer.lans())
            if (base.startsWith("http://" + e.getValue().getHostAddress() + ":")) return true;
        return false;
    }

    private Notification notification() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, ServerService.class).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, "srv").setSmallIcon(R.drawable.ic_fg).setContentTitle(Shares.name(this))
            .setContentText(url != null ? "Media server is running" : "Waiting for Wi-Fi or Hotspot")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW).addAction(0, "Stop", stop).build();
    }

    private void changed() {
        getSystemService(NotificationManager.class).notify(1, notification());
        if (listener != null) listener.run();
    }

    @Override public void onDestroy() {
        active = false;
        handler.removeCallbacksAndMessages(null);
        connectivity.unregisterNetworkCallback(networkCallback);
        if (server != null) server.stop();
        if (multicast.isHeld()) multicast.release();
        if (wifi.isHeld()) wifi.release();
        if (wake.isHeld()) wake.release();
        url = null;
        if (listener != null) listener.run();
    }
}
