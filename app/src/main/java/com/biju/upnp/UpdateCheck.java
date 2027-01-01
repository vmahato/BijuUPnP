package com.biju.upnp;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;

/** Asks GitHub for the latest release. */
final class UpdateCheck {
    private static final String API = "https://api.github.com/repos/vmahato/BijuUPnP/releases/latest";
    static final String PAGE = "https://github.com/vmahato/BijuUPnP/releases/latest";
    /** latest is null if the check failed. Called on a background thread. */
    interface Result { void done(String latest, boolean newer); }

    static void run(String installed, Result result) {
        new Thread(() -> {
            String latest = null;
            boolean newer = false;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(API).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "BijuUPnP");
                if (c.getResponseCode() == 200) {
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                        for (String l; (l = r.readLine()) != null; ) body.append(l);
                    }
                    String tag = new JSONObject(body.toString()).getString("tag_name").replaceFirst("^v", "");
                    newer = isNewer(tag, installed);
                    latest = tag;
                }
            } catch (Exception ignored) {} // offline or GitHub unavailable
            result.done(latest, newer);
        }).start();
    }

    /** Handles versions like 1.2.0 and 1.2.0-beta.1; a final release is newer than its beta. */
    private static boolean isNewer(String a, String b) {
        String[] x = a.split("-")[0].split("\\."), y = b.split("-")[0].split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int m = i < x.length ? Integer.parseInt(x[i]) : 0, n = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (m != n) return m > n;
        }
        return !a.contains("-") && b.contains("-");
    }
}
