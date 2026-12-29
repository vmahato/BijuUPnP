package com.biju.upnp;
import android.Manifest;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.tabs.TabLayout;
import java.io.File;
import java.util.*;

public class MainActivity extends AppCompatActivity {
    private TextView status;
    private MaterialButton toggle;
    private LinearLayout list;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = column();
        TextView title = text("Biju's UPnP");
        title.setTextSize(22);
        root.addView(title);
        TabLayout tabs = new TabLayout(this);
        root.addView(tabs);
        FrameLayout frame = new FrameLayout(this);
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        View[] pages = {serverPage(), foldersPage(), optionsPage()};
        for (View p : pages) { frame.addView(p); p.setVisibility(View.GONE); }
        pages[0].setVisibility(View.VISIBLE);
        for (String s : new String[]{"Server", "Folders", "Options"}) tabs.addTab(tabs.newTab().setText(s));
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            public void onTabSelected(TabLayout.Tab t) { pages[t.getPosition()].setVisibility(View.VISIBLE); refresh(); }
            public void onTabUnselected(TabLayout.Tab t) { pages[t.getPosition()].setVisibility(View.GONE); }
            public void onTabReselected(TabLayout.Tab t) {}
        });
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
        else if (!hasStorage()) askStorage();
    }
    @Override protected void onResume() { super.onResume(); ServerService.listener = this::refresh; refresh(); }
    @Override protected void onPause() { ServerService.listener = null; super.onPause(); }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == 2 && !hasStorage()) askStorage();
        refresh();
    }

    private boolean hasStorage() {
        return Build.VERSION.SDK_INT >= 30 ? Environment.isExternalStorageManager()
            : checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == 0;
    }
    private void askStorage() {
        new MaterialAlertDialogBuilder(this).setTitle("Storage access needed")
            .setMessage("Allow access so your media files can be shared.")
            .setNegativeButton("Not now", null)
            .setPositiveButton("Allow", (d, w) -> {
                if (Build.VERSION.SDK_INT >= 30) startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
                else requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
            }).show();
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (12 * getResources().getDisplayMetrics().density);
        l.setPadding(p, p, p, p);
        return l;
    }
    private TextView text(String s) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(16); t.setPadding(0, 24, 0, 24);
        return t;
    }
    private MaterialButton button(String s, View.OnClickListener l) {
        MaterialButton b = new MaterialButton(this);
        b.setText(s); b.setOnClickListener(l);
        return b;
    }

    private View serverPage() {
        LinearLayout l = column();
        l.setGravity(Gravity.CENTER);
        status = text("");
        status.setGravity(Gravity.CENTER);
        toggle = button("Start server", v -> {
            Intent i = new Intent(this, ServerService.class);
            if (ServerService.url != null) stopService(i);
            else if (!hasStorage()) askStorage();
            else startForegroundService(i);
        });
        l.addView(status);
        l.addView(toggle);
        return l;
    }
    private View foldersPage() {
        LinearLayout l = column();
        l.addView(button("Add folder", v -> { if (hasStorage()) pick(null); else askStorage(); }));
        list = column();
        ScrollView s = new ScrollView(this);
        s.addView(list);
        l.addView(s);
        return l;
    }
    private View optionsPage() {
        LinearLayout l = column();
        String[][] options = {{"all", "All storage folders"}, {"selected", "Selected folders"}, {"media", "All media files"}, {"hidden", "Show hidden files and folders"}};
        for (String[] o : options) {
            MaterialSwitch s = new MaterialSwitch(this);
            s.setTag(o[0]); s.setText(o[1]); s.setPadding(0, 24, 0, 24);
            s.setChecked(Shares.on(this, o[0]));
            s.setOnCheckedChangeListener((v, checked) -> { Shares.prefs(this).edit().putBoolean(o[0], checked).apply(); refresh(); });
            l.addView(s);
        }
        l.addView(text("Server name"));
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setText(Shares.name(this));
        l.addView(name);
        l.addView(button("Save name", v -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) return;
            Shares.prefs(this).edit().putString("name", n).apply();
            Toast.makeText(this, ServerService.url == null ? "Saved" : "Saved. Restart the server to apply.", Toast.LENGTH_SHORT).show();
        }));
        ScrollView s = new ScrollView(this);
        s.addView(l);
        return s;
    }

    /** Simple folder chooser; dir == null lists storage volumes. */
    private void pick(File dir) {
        List<File> subs = new ArrayList<>();
        if (dir == null) subs.addAll(Shares.volumes(this));
        else {
            File[] all = dir.listFiles(f -> f.isDirectory() && (Shares.on(this, "hidden") || !f.getName().startsWith(".")));
            if (all != null) { Arrays.sort(all); subs.addAll(Arrays.asList(all)); }
        }
        String[] names = new String[subs.size()];
        for (int i = 0; i < names.length; i++) names[i] = dir == null ? subs.get(i).getPath() : subs.get(i).getName();
        MaterialAlertDialogBuilder d = new MaterialAlertDialogBuilder(this)
            .setTitle(dir == null ? "Choose storage" : dir.getPath())
            .setItems(names, (x, i) -> pick(subs.get(i)))
            .setNegativeButton("Cancel", null);
        if (dir != null) d.setPositiveButton("Share this folder", (x, w) -> {
            Set<String> f = Shares.folders(this);
            f.add(dir.getPath());
            Shares.prefs(this).edit().putStringSet("folders", f).putBoolean("selected", true).apply();
            ((MaterialSwitch) getWindow().getDecorView().findViewWithTag("selected")).setChecked(true);
            refresh();
        });
        d.show();
    }

    private void refresh() {
        boolean run = ServerService.url != null;
        toggle.setText(run ? "Stop server" : "Start server");
        status.setText(run ? "Running: " + Shares.name(this) + "\n" + ServerService.url : "Server is stopped");
        list.removeAllViews();
        if (Shares.on(this, "media")) list.addView(text("All videos, music and pictures"));
        if (Shares.on(this, "all")) for (File f : Shares.volumes(this)) list.addView(text("Storage: " + f.getPath()));
        for (String path : Shares.folders(this)) {
            TextView t = text(path + (Shares.on(this, "selected") ? "" : "  (not shared: Selected folders is off)") + "\nTap to remove");
            t.setOnClickListener(v -> {
                Set<String> f = Shares.folders(this);
                f.remove(path);
                Shares.prefs(this).edit().putStringSet("folders", f).apply();
                refresh();
            });
            list.addView(t);
        }
        if (list.getChildCount() == 0) list.addView(text("Nothing is shared yet."));
    }
}
