package com.biju.upnp;
import android.content.*;
import android.os.Build;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.util.*;

/** Settings and sharing rules. Add new options here. */
final class Shares {
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("s", 0); }
    static boolean on(Context c, String key) { return prefs(c).getBoolean(key, key.equals("selected") || key.equals("updates")); }
    static String name(Context c) { return prefs(c).getString("name", "Biju's UPnP (" + Build.MODEL + ")"); }
    static int port(Context c) { return prefs(c).getInt("port", 8200); }
    static Set<String> folders(Context c) { return new TreeSet<>(prefs(c).getStringSet("folders", new HashSet<>())); }
    static List<File> volumes(Context c) {
        List<File> out = new ArrayList<>();
        for (File f : c.getExternalFilesDirs(null))
            if (f != null) out.add(new File(f.getPath().split("/Android/")[0]));
        return out;
    }
    static List<File> roots(Context c) {
        Set<File> out = new LinkedHashSet<>();
        if (on(c, "all")) out.addAll(volumes(c));
        if (on(c, "selected")) for (String s : folders(c)) out.add(new File(s));
        return new ArrayList<>(out);
    }
    static String mime(File f) {
        String n = f.getName(), e = n.substring(n.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        if (m == null && e.equals("mkv")) m = "video/x-matroska";
        return m != null && m.matches("(video|audio|image)/.*") ? m : null;
    }
    static boolean under(File f, File root) {
        try {
            String a = f.getCanonicalPath(), b = root.getCanonicalPath();
            return a.equals(b) || a.startsWith(b + "/");
        } catch (IOException e) { return false; }
    }
    static boolean allowed(Context c, File f) {
        try {
            if (!on(c, "hidden") && f.getCanonicalPath().contains("/.")) return false;
        } catch (IOException e) { return false; }
        for (File r : roots(c)) if (under(f, r)) return true;
        if (on(c, "media") && f.isFile() && mime(f) != null)
            for (File r : volumes(c)) if (under(f, r)) return true;
        return false;
    }
}
