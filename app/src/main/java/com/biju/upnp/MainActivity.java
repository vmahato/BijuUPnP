package com.biju.upnp;
import android.Manifest;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;
import com.google.android.material.tabs.TabLayoutMediator;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.tabs.TabLayout;
import java.io.File;
import java.util.*;

public class MainActivity extends AppCompatActivity {
    private TextView status;
    private MaterialButton toggle, restart, battery;
    private TextView networkNote, restartNote, batteryNote;
    private final Handler handler = new Handler(Looper.getMainLooper());
    // Re-check Wi-Fi/hotspot every 2 seconds while the app is visible
    private final Runnable poll = new Runnable() {
        public void run() { updateServerTab(); handler.postDelayed(this, 2000); }
    };
    private LinearLayout list;
    private MaterialButton update;
    private MaterialSwitch selectedSwitch;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = column();
        TextView title = text("Biju's UPnP");
        title.setTextSize(22);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(iconButton(R.drawable.ic_info, "About", v -> showAbout()), new LinearLayout.LayoutParams(-2, -2));
        root.addView(bar);
        update = compact(new MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle));
        update.setVisibility(View.GONE);
        update.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(UpdateCheck.PAGE))); }
            catch (ActivityNotFoundException e) { Toast.makeText(this, "No web browser found", Toast.LENGTH_SHORT).show(); }
        });
        root.addView(update);
        TabLayout tabs = new TabLayout(this);
        root.addView(tabs);
        ViewPager2 pager = new ViewPager2(this); // swipe left/right between tabs
        root.addView(pager, new LinearLayout.LayoutParams(-1, 0, 1));
        View[] pages = {serverPage(), foldersPage(), optionsPage()};
        for (View p : pages) p.setLayoutParams(new ViewGroup.LayoutParams(-1, -1));
        pager.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) { return new RecyclerView.ViewHolder(pages[type]) {}; }
            public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {}
            public int getItemViewType(int position) { return position; }
            public int getItemCount() { return pages.length; }
        });
        pager.setOffscreenPageLimit(pages.length - 1);
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int position) { refresh(); }
        });
        String[] names = {"Server", "Folders", "Options"};
        int[] icons = {R.drawable.ic_server, R.drawable.ic_folder, R.drawable.ic_settings};
        new TabLayoutMediator(tabs, pager, (tab, position) -> tab.setIcon(icons[position]).setContentDescription(names[position])).attach();
        setContentView(root);
        checkUpdate();
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
        else if (!hasStorage()) askStorage();
    }
    @Override protected void onResume() { super.onResume(); ServerService.listener = this::refresh; refresh(); handler.post(poll); }
    @Override protected void onPause() { ServerService.listener = null; handler.removeCallbacks(poll); super.onPause(); }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == 2 && !hasStorage()) askStorage();
        refresh();
    }

    private void checkUpdate() {
        if (!Shares.on(this, "updates")) { update.setVisibility(View.GONE); return; }
        try {
            UpdateCheck.run(getPackageManager().getPackageInfo(getPackageName(), 0).versionName, latest -> runOnUiThread(() -> {
                if (!Shares.on(this, "updates")) return;
                update.setText("New update available: v" + latest + " \u2197");
                update.setVisibility(View.VISIBLE);
            }));
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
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

    /** Keeps a button only as wide as its label, centred. */
    private static <T extends View> T compact(T view) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        view.setLayoutParams(p);
        return view;
    }

    /** Text field with a save icon button on its right. */
    private View inputRow(EditText input, String label, View.OnClickListener onSave) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        MaterialButton save = button("", onSave);
        save.setIconResource(R.drawable.ic_save);
        save.setIconPadding(0);
        save.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        save.setContentDescription(label);
        save.setMinWidth(0);
        save.setMinimumWidth(0);
        int p = (int) (12 * getResources().getDisplayMetrics().density);
        save.setPadding(p, 0, p, 0);
        row.addView(save, new LinearLayout.LayoutParams(-2, -2));
        return row;
    }
    private void saved() {
        Toast.makeText(this, !ServerService.active ? "Saved" : "Saved. Restart from the Server tab to apply.", Toast.LENGTH_SHORT).show();
    }

    private MaterialSwitch option(String key, String label) {
        MaterialSwitch s = new MaterialSwitch(this);
        if (key.equals("selected")) selectedSwitch = s;
        s.setText(label);
        s.setPadding(0, 24, 0, 24);
        s.setChecked(Shares.on(this, key));
        s.setOnCheckedChangeListener((v, checked) -> {
            Shares.prefs(this).edit().putBoolean(key, checked).apply();
            if (key.equals("updates")) checkUpdate();
            refresh();
        });
        return s;
    }

    private MaterialButton iconButton(int icon, String label, View.OnClickListener action) {
        MaterialButton b = new MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle);
        b.setIconResource(icon);
        b.setIconPadding(0);
        b.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        b.setContentDescription(label);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        int p = (int) (12 * getResources().getDisplayMetrics().density);
        b.setPadding(p, 0, p, 0);
        b.setOnClickListener(action);
        return b;
    }

    private void showAbout() {
        String version = "";
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        LinearLayout l = column();
        l.addView(text("Version " + version));
        MaterialButton repo = compact(button("GitHub repository", v -> openLink("https://github.com/vmahato/BijuUPnP")));
        repo.setIconResource(R.drawable.ic_code);
        l.addView(repo);
        new MaterialAlertDialogBuilder(this).setTitle("Biju's UPnP").setView(l).setPositiveButton("Close", null).show();
    }

    private void openLink(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, "No web browser found", Toast.LENGTH_SHORT).show(); }
    }

    private View serverPage() {
        LinearLayout l = column();
        l.setGravity(Gravity.CENTER);
        status = text("");
        status.setGravity(Gravity.CENTER);
        toggle = button("Start server", v -> {
            Intent i = new Intent(this, ServerService.class);
            if (ServerService.active) stopService(i);
            else if (!hasStorage()) askStorage();
            else ContextCompat.startForegroundService(this, i);
        });
        networkNote = text("\u26A0 Connect to Wi-Fi or turn on Hotspot.");
        restartNote = text("\u26A0 Restart the server to apply changes.");
        restart = compact(button("Restart server", v -> ContextCompat.startForegroundService(this, new Intent(this, ServerService.class).setAction("RESTART"))));
        batteryNote = text("\u26A0 Battery optimisation is on. The server may stop in the background. Disable it for this app.");
        battery = compact(button("Disable battery optimisation", v -> openBatterySetting()));
        for (View view : new View[]{networkNote, status, toggle, restartNote, restart, batteryNote, battery}) {
            if (view instanceof TextView && !(view instanceof MaterialButton)) ((TextView) view).setGravity(Gravity.CENTER);
            l.addView(view);
        }
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.addView(l);
        return s;
    }
    private void openBatterySetting() {
        Uri app = Uri.parse("package:" + getPackageName());
        try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app)); }
        catch (ActivityNotFoundException e) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)); }
    }
    private static void show(boolean visible, View... views) {
        for (View v : views) v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }
    private void updateServerTab() {
        String url = ServerService.url;
        boolean run = url != null, active = ServerService.active, network = !UpnpServer.lans().isEmpty();
        toggle.setText(active ? "Stop server" : "Start server");
        toggle.setEnabled(active || network);
        status.setText(run ? "Running: " + ServerService.startedName + "\n" + url : active ? "Waiting for network. The server will restart automatically." : "Server is stopped");
        show(!network, networkNote);
        show(run && network && (!Shares.name(this).equals(ServerService.startedName) || Shares.port(this) != ServerService.startedPort), restartNote, restart);
        show(active && !getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()), batteryNote, battery);
    }
    private View foldersPage() {
        LinearLayout l = column();
        l.addView(compact(button("Add folder", v -> { if (hasStorage()) pick(null); else askStorage(); })));
        list = column();
        ScrollView s = new ScrollView(this);
        s.addView(list);
        l.addView(s);
        return l;
    }
    private View optionsPage() {
        LinearLayout l = column();
        String[][] options = {{"all", "All storage folders"}, {"selected", "Selected folders"}, {"media", "All media files"}, {"hidden", "Show hidden files and folders"}};
        for (String[] o : options) l.addView(option(o[0], o[1]));
        l.addView(text("Server name"));
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setText(Shares.name(this));
        l.addView(inputRow(name, "Save name", v -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) return;
            Shares.prefs(this).edit().putString("name", n).apply();
            saved();
        }));
        l.addView(text("Port number (1024 to 65535)"));
        EditText port = new EditText(this);
        port.setSingleLine();
        port.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        port.setText(String.valueOf(Shares.port(this)));
        l.addView(inputRow(port, "Save port", v -> {
            int n = 0;
            try { n = Integer.parseInt(port.getText().toString().trim()); } catch (NumberFormatException ignored) {}
            if (n < 1024 || n > 65535) { port.setError("Enter 1024 to 65535"); return; }
            Shares.prefs(this).edit().putInt("port", n).apply();
            saved();
        }));
        l.addView(option("updates", "Auto check for updates"));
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
            selectedSwitch.setChecked(true);
            refresh();
        });
        d.show();
    }

    private void refresh() {
        updateServerTab();
        list.removeAllViews();
        if (Shares.on(this, "media")) list.addView(text("All videos, music and pictures"));
        if (Shares.on(this, "all")) for (File f : Shares.volumes(this)) list.addView(text("Storage: " + f.getPath()));
        for (String path : Shares.folders(this)) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(text(path + (Shares.on(this, "selected") ? "" : "  (not shared: Selected folders is off)")),
                new LinearLayout.LayoutParams(0, -2, 1));
            MaterialButton remove = new MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle);
            remove.setText("\u2715");
            remove.setContentDescription("Remove " + path);
            remove.setOnClickListener(v -> {
                Set<String> f = Shares.folders(this);
                f.remove(path);
                Shares.prefs(this).edit().putStringSet("folders", f).apply();
                refresh();
            });
            row.addView(remove, new LinearLayout.LayoutParams(-2, -2));
            list.addView(row);
        }
        if (list.getChildCount() == 0) list.addView(text("Nothing is shared yet."));
    }
}
