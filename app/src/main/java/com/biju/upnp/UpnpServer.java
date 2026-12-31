package com.biju.upnp;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** SSDP discovery + HTTP + ContentDirectory. */
final class UpnpServer {
    private static final String DEVICE = "urn:schemas-upnp-org:device:MediaServer:1",
        CDS = "urn:schemas-upnp-org:service:ContentDirectory:1", CM = "urn:schemas-upnp-org:service:ConnectionManager:1";
    private final Context ctx;
    private final String uuid;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private ServerSocket http;
    private MulticastSocket ssdp;
    private InetAddress ip;
    private NetworkInterface nif;
    private volatile boolean running;
    String base;

    UpnpServer(Context c) {
        ctx = c;
        String id = Shares.prefs(c).getString("uuid", null);
        if (id == null) Shares.prefs(c).edit().putString("uuid", id = UUID.randomUUID().toString()).apply();
        uuid = "uuid:" + id;
    }

    /** Wi-Fi, hotspot and Ethernet IPv4 addresses (never mobile data). */
    static List<Map.Entry<NetworkInterface, InetAddress>> lans() {
        List<Map.Entry<NetworkInterface, InetAddress>> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || !n.getName().matches("(wlan|swlan|softap|ap|eth).*")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses()))
                    if (a instanceof Inet4Address) out.add(new AbstractMap.SimpleEntry<>(n, a));
            }
        } catch (SocketException ignored) {}
        return out;
    }

    void start() throws IOException {
        try { open(); }
        catch (IOException e) { // release anything half-opened so a retry can succeed
            running = false;
            if (http != null) try { http.close(); } catch (IOException ignored) {}
            if (ssdp != null) ssdp.close();
            pool.shutdownNow();
            throw e;
        }
    }
    private void open() throws IOException {
        List<Map.Entry<NetworkInterface, InetAddress>> lans = lans();
        if (lans.isEmpty()) throw new IOException("Connect to Wi-Fi or turn on Hotspot first");
        nif = lans.get(0).getKey();
        ip = lans.get(0).getValue();
        int port = Shares.port(ctx);
        try { http = new ServerSocket(port, 50, ip); }
        catch (IOException e) {
            if (port != 8200) throw new IOException("Port " + port + " is busy, choose another");
            http = new ServerSocket(0, 50, ip); // default port busy: use any free one
        }
        base = "http://" + ip.getHostAddress() + ":" + http.getLocalPort();
        ssdp = new MulticastSocket(1900);
        ssdp.joinGroup(new InetSocketAddress("239.255.255.250", 1900), nif);
        ssdp.setNetworkInterface(nif);
        running = true;
        pool.execute(() -> { while (running) try { Socket s = http.accept(); pool.execute(() -> handle(s)); } catch (IOException ignored) {} });
        pool.execute(this::listen);
        pool.execute(() -> { try { while (running) { announce("ssdp:alive"); Thread.sleep(30000); } } catch (InterruptedException ignored) {} });
    }

    void stop() {
        running = false;
        try { http.close(); } catch (IOException ignored) {}
        new Thread(() -> {
            announce("ssdp:byebye");
            ssdp.close();
            pool.shutdownNow();
        }).start();
    }

    private String[] targets() { return new String[]{"upnp:rootdevice", uuid, DEVICE, CDS, CM}; }
    private String usn(String t) { return t.equals(uuid) ? uuid : uuid + "::" + t; }
    private void send(String msg, SocketAddress to) {
        byte[] b = msg.getBytes(StandardCharsets.UTF_8);
        try { ssdp.send(new DatagramPacket(b, b.length, to)); } catch (IOException ignored) {}
    }
    private void announce(String nts) {
        for (String t : targets())
            send("NOTIFY * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nCACHE-CONTROL: max-age=1800\r\nLOCATION: " + base + "/desc.xml\r\nNT: " + t
                + "\r\nNTS: " + nts + "\r\nSERVER: Android UPnP/1.0 BijuUPnP/1.0\r\nUSN: " + usn(t) + "\r\n\r\n",
                new InetSocketAddress("239.255.255.250", 1900));
    }
    private void listen() {
        byte[] buf = new byte[2048];
        while (running) try {
            DatagramPacket p = new DatagramPacket(buf, buf.length);
            ssdp.receive(p);
            String m = new String(buf, 0, p.getLength(), StandardCharsets.UTF_8);
            if (!m.startsWith("M-SEARCH")) continue;
            Matcher st = Pattern.compile("(?im)^ST:\\s*(\\S+)").matcher(m);
            if (!st.find()) continue;
            for (String t : targets())
                if (st.group(1).equals("ssdp:all") || st.group(1).equals(t))
                    send("HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nEXT:\r\nLOCATION: " + base + "/desc.xml\r\nSERVER: Android UPnP/1.0\r\nST: "
                        + t + "\r\nUSN: " + usn(t) + "\r\n\r\n", p.getSocketAddress());
        } catch (IOException ignored) {}
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder s = new StringBuilder();
        for (int c; (c = in.read()) != -1 && c != '\n' && s.length() < 8192; ) if (c != '\r') s.append((char) c);
        return s.toString();
    }
    private void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(30000);
            InputStream in = new BufferedInputStream(sock.getInputStream());
            OutputStream out = sock.getOutputStream();
            String[] req = line(in).split(" ");
            if (req.length < 2) return;
            Map<String, String> h = new HashMap<>();
            for (String l; !(l = line(in)).isEmpty(); ) {
                int i = l.indexOf(':');
                if (i > 0) h.put(l.substring(0, i).toLowerCase(Locale.ROOT), l.substring(i + 1).trim());
            }
            String path = req[1];
            if (req[0].equals("SUBSCRIBE")) head(out, "200 OK", "SID: " + uuid + "\r\nTIMEOUT: Second-1800\r\nContent-Length: 0\r\n");
            else if (req[0].equals("UNSUBSCRIBE")) head(out, "200 OK", "Content-Length: 0\r\n");
            else if (req[0].equals("POST")) {
                int len = Integer.parseInt(h.getOrDefault("content-length", "0"));
                if (len < 0 || len > 65536) return;
                byte[] body = new byte[len];
                new DataInputStream(in).readFully(body);
                soap(out, h.getOrDefault("soapaction", ""), new String(body, StandardCharsets.UTF_8), path);
            } else if (path.startsWith("/f?p=")) file(out, new File(Uri.decode(path.substring(5))), h.get("range"), req[0].equals("HEAD"));
            else if (path.equals("/desc.xml")) xml(out, "<root xmlns=\"urn:schemas-upnp-org:device-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion><device><deviceType>"
                + DEVICE + "</deviceType><friendlyName>" + x(Shares.name(ctx)) + "</friendlyName><manufacturer>Biju</manufacturer><modelName>Biju's UPnP</modelName><UDN>"
                + uuid + "</UDN><serviceList>" + service("ContentDirectory", CDS, "cds") + service("ConnectionManager", CM, "cm") + "</serviceList></device></root>");
            else if (path.equals("/cds.xml")) xml(out, scpd("Browse", "ObjectID BrowseFlag Filter StartingIndex RequestedCount SortCriteria", "Result NumberReturned TotalMatches UpdateID"));
            else if (path.equals("/cm.xml")) xml(out, scpd("GetProtocolInfo", "", "Source Sink"));
            else head(out, "404 Not Found", "Content-Length: 0\r\n");
        } catch (Exception ignored) {}
    }
    private static String service(String n, String type, String k) {
        return "<service><serviceType>" + type + "</serviceType><serviceId>urn:upnp-org:serviceId:" + n + "</serviceId><SCPDURL>/" + k
            + ".xml</SCPDURL><controlURL>/control/" + k + "</controlURL><eventSubURL>/event/" + k + "</eventSubURL></service>";
    }
    private static String scpd(String action, String in, String out) {
        StringBuilder a = new StringBuilder(), v = new StringBuilder();
        for (String[] group : new String[][]{{in, "in"}, {out, "out"}})
            for (String n : group[0].split(" ")) {
                if (n.isEmpty()) continue;
                a.append("<argument><name>" + n + "</name><direction>" + group[1] + "</direction><relatedStateVariable>A_" + n + "</relatedStateVariable></argument>");
                v.append("<stateVariable sendEvents=\"no\"><name>A_" + n + "</name><dataType>" + (n.matches(".*(Index|Count|Returned|Matches|UpdateID)") ? "ui4" : "string") + "</dataType></stateVariable>");
            }
        return "<scpd xmlns=\"urn:schemas-upnp-org:service-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion><actionList><action><name>"
            + action + "</name><argumentList>" + a + "</argumentList></action></actionList><serviceStateTable>" + v + "</serviceStateTable></scpd>";
    }
    private static void head(OutputStream o, String status, String headers) throws IOException {
        o.write(("HTTP/1.1 " + status + "\r\n" + headers + "Connection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
    }
    private static void xml(OutputStream o, String body) throws IOException {
        byte[] b = ("<?xml version=\"1.0\" encoding=\"utf-8\"?>" + body).getBytes(StandardCharsets.UTF_8);
        head(o, "200 OK", "Content-Type: text/xml; charset=\"utf-8\"\r\nContent-Length: " + b.length + "\r\n");
        o.write(b);
    }
    private static String x(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
    private static String arg(String body, String n) {
        Matcher m = Pattern.compile("<" + n + "[^>]*>([^<]*)<").matcher(body);
        return m.find() ? m.group(1).replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&") : "";
    }
    private void soap(OutputStream out, String header, String body, String path) throws IOException {
        String action = header.substring(header.indexOf('#') + 1).replace("\"", "");
        String type = path.endsWith("cm") ? CM : CDS, res = "";
        if (action.equals("Browse")) res = browse(body);
        else if (action.equals("GetProtocolInfo")) res = "<Source>http-get:*:*:*</Source><Sink></Sink>";
        else if (action.equals("GetSystemUpdateID")) res = "<Id>1</Id>";
        else if (action.equals("GetSearchCapabilities")) res = "<SearchCaps></SearchCaps>";
        else if (action.equals("GetSortCapabilities")) res = "<SortCaps></SortCaps>";
        else if (action.equals("GetCurrentConnectionIDs")) res = "<ConnectionIDs>0</ConnectionIDs>";
        xml(out, "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:"
            + action + "Response xmlns:u=\"" + type + "\">" + res + "</u:" + action + "Response></s:Body></s:Envelope>");
    }

    private String browse(String body) {
        String id = arg(body, "ObjectID");
        List<String> all = new ArrayList<>();
        if (arg(body, "BrowseFlag").equals("BrowseMetadata")) {
            File f = new File(id);
            if (id.equals("0")) all.add(folder("0", "-1", Shares.name(ctx)));
            else if (id.startsWith("m:")) all.add(folder(id, "0", id.equals("m:v") ? "All videos" : id.equals("m:a") ? "All music" : "All pictures"));
            else if (Shares.allowed(ctx, f)) all.add(f.isDirectory() ? folder(id, "0", f.getName()) : item(f, "0"));
        } else if (id.equals("0")) {
            if (Shares.on(ctx, "media")) { all.add(folder("m:v", "0", "All videos")); all.add(folder("m:a", "0", "All music")); all.add(folder("m:i", "0", "All pictures")); }
            for (File r : Shares.roots(ctx)) all.add(folder(r.getPath(), "0", r.getName().equals("0") ? "Internal storage" : r.getName()));
        } else if (id.startsWith("m:")) {
            if (Shares.on(ctx, "media")) media(id, all);
        } else if (Shares.allowed(ctx, new File(id))) {
            File[] files = new File(id).listFiles();
            if (files != null) {
                Arrays.sort(files, (a, b) -> a.isDirectory() != b.isDirectory() ? (a.isDirectory() ? -1 : 1) : a.getName().compareToIgnoreCase(b.getName()));
                for (File f : files) {
                    if (!Shares.on(ctx, "hidden") && f.getName().startsWith(".")) continue;
                    if (f.isDirectory()) all.add(folder(f.getPath(), id, f.getName()));
                    else if (Shares.mime(f) != null) all.add(item(f, id));
                }
            }
        }
        int from = 0, count = 0;
        try { from = Integer.parseInt(arg(body, "StartingIndex")); count = Integer.parseInt(arg(body, "RequestedCount")); } catch (NumberFormatException ignored) {}
        from = Math.max(0, Math.min(from, all.size()));
        int to = count > 0 ? (int) Math.min((long) from + count, all.size()) : all.size();
        String didl = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">"
            + android.text.TextUtils.join("", all.subList(from, to)) + "</DIDL-Lite>";
        return "<Result>" + x(didl) + "</Result><NumberReturned>" + (to - from) + "</NumberReturned><TotalMatches>" + all.size() + "</TotalMatches><UpdateID>1</UpdateID>";
    }
    private void media(String id, List<String> out) {
        Uri u = id.equals("m:v") ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : id.equals("m:a") ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        try (Cursor c = ctx.getContentResolver().query(u, new String[]{"_data"}, null, null, "_display_name")) {
            while (c != null && c.moveToNext()) {
                File f = new File(c.getString(0));
                if (Shares.mime(f) != null && f.exists()) out.add(item(f, id));
            }
        }
    }
    private static String folder(String id, String parent, String title) {
        return "<container id=\"" + x(id) + "\" parentID=\"" + x(parent) + "\" restricted=\"1\"><dc:title>" + x(title) + "</dc:title><upnp:class>object.container.storageFolder</upnp:class></container>";
    }
    private String item(File f, String parent) {
        String m = Shares.mime(f);
        String cls = m.startsWith("video") ? "videoItem" : m.startsWith("audio") ? "audioItem.musicTrack" : "imageItem.photo";
        return "<item id=\"" + x(f.getPath()) + "\" parentID=\"" + x(parent) + "\" restricted=\"1\"><dc:title>" + x(f.getName()) + "</dc:title><upnp:class>object.item." + cls
            + "</upnp:class><res protocolInfo=\"http-get:*:" + m + ":DLNA.ORG_OP=01\" size=\"" + f.length() + "\">" + base + "/f?p=" + Uri.encode(f.getPath()) + "</res></item>";
    }
    private void file(OutputStream out, File f, String range, boolean headOnly) throws IOException {
        if (!f.isFile() || Shares.mime(f) == null || !Shares.allowed(ctx, f)) { head(out, "404 Not Found", "Content-Length: 0\r\n"); return; }
        long size = f.length(), start = 0, end = size - 1;
        Matcher m = range == null ? null : Pattern.compile("bytes=(\\d*)-(\\d*)").matcher(range);
        boolean partial = m != null && m.find();
        if (partial) {
            if (m.group(1).isEmpty() && !m.group(2).isEmpty()) start = Math.max(0, size - Long.parseLong(m.group(2)));
            else {
                if (!m.group(1).isEmpty()) start = Long.parseLong(m.group(1));
                if (!m.group(2).isEmpty()) end = Math.min(end, Long.parseLong(m.group(2)));
            }
            if (start > end) { head(out, "416 Range Not Satisfiable", "Content-Range: bytes */" + size + "\r\nContent-Length: 0\r\n"); return; }
        }
        long left = end - start + 1;
        head(out, partial ? "206 Partial Content" : "200 OK", "Content-Type: " + Shares.mime(f) + "\r\nAccept-Ranges: bytes\r\nContent-Length: " + left
            + "\r\ntransferMode.dlna.org: Streaming\r\n" + (partial ? "Content-Range: bytes " + start + "-" + end + "/" + size + "\r\n" : ""));
        if (headOnly) return;
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            r.seek(start);
            byte[] b = new byte[65536];
            for (int n; left > 0 && (n = r.read(b, 0, (int) Math.min(b.length, left))) > 0; left -= n) out.write(b, 0, n);
        }
    }
}
