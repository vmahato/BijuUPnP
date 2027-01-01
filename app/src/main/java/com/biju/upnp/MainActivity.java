package com.biju.upnp;
import android.Manifest;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import android.graphics.Color;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.ShapeAppearanceModel;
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
        update = compact(new MaterialButton(this, null, androidx.appcompat.R.attr.borderlessButtonStyle));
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
            UpdateCheck.run(getPackageManager().getPackageInfo(getPackageName(), 0).versionName, (latest, newer) -> runOnUiThread(() -> {
                if (!newer || !Shares.on(this, "updates")) return;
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

    private void saved() {
        Toast.makeText(this, !ServerService.active ? "Saved" : "Saved. Restart from the Server tab to apply.", Toast.LENGTH_SHORT).show();
    }

    private MaterialButton iconButton(int icon, String label, View.OnClickListener action) {
        MaterialButton b = new MaterialButton(this, null, androidx.appcompat.R.attr.borderlessButtonStyle);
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

    private String installedVersion() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return "0"; }
    }

    private void showAbout() {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout l = column();
        l.setPadding(dp(16), dp(24), dp(16), dp(24));
        l.addView(label("Biju's UPnP", 24, false, true));
        l.addView(label("Media server", 14, true, false));

        LinearLayout info = column();
        info.setPadding(dp(16), dp(16), dp(16), dp(16));
        info.addView(label("Version", 14, true, false));
        TextView number = label(installedVersion(), 26, false, true);
        number.setPadding(0, dp(8), 0, dp(12));
        info.addView(number);
        View line = new View(this);
        line.setBackgroundColor(color(com.google.android.material.R.attr.colorOutlineVariant));
        info.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
        TextView state = label("", 14, false, true);
        state.setPadding(0, dp(12), 0, 0);
        info.addView(state);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, -2);
        gap.topMargin = dp(16);
        l.addView(card(info, 20, 20), gap);
        if (!Shares.on(this, "updates")) state.setText("Update checks are off");
        else {
            state.setText("Checking for updates\u2026");
            UpdateCheck.run(installedVersion(), (latest, newer) -> runOnUiThread(() -> {
                if (latest == null) state.setText("Could not check for updates");
                else if (!newer) state.setText("Up to date");
                else {
                    state.setText("New update available: " + latest + " \u2197");
                    state.setTextColor(color(androidx.appcompat.R.attr.colorPrimary));
                    state.setOnClickListener(v -> openLink(UpdateCheck.PAGE));
                }
            }));
        }

        l.addView(category("Official links"));
        LinearLayout link = new LinearLayout(this);
        link.setGravity(Gravity.CENTER_VERTICAL);
        link.setPadding(dp(16), dp(16), dp(16), dp(16));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_code);
        icon.setColorFilter(color(androidx.appcompat.R.attr.colorPrimary));
        link.addView(icon);
        TextView name = label("GitHub", 16, false, true);
        name.setPadding(dp(12), 0, 0, 0);
        link.addView(name);
        MaterialCardView tile = card(link, 16, 16);
        tile.setOnClickListener(v -> openLink("https://github.com/vmahato/BijuUPnP"));
        l.addView(tile);

        MaterialButton close = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        close.setText("Close");
        close.setOnClickListener(v -> sheet.dismiss());
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(-1, dp(56));
        wide.topMargin = dp(20);
        l.addView(close, wide);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(l);
        sheet.setContentView(scroll);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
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
        l.addView(category("Server"));
        String[][] options = {{"all", "All storage folders", "Share everything on internal storage and SD card"},
            {"selected", "Selected folders", "Share the folders added in the Folders tab"},
            {"media", "All media files", "Share all videos, music and pictures"},
            {"hidden", "Hidden files and folders", "Show and allow hidden items"}};
        List<View> rows = new ArrayList<>();
        for (String[] o : options) rows.add(switchRow(o[0], o[1], o[2]));
        rows.add(valueRow("Server name", () -> Shares.name(this), false, n -> {
            if (n.isEmpty()) return false;
            Shares.prefs(this).edit().putString("name", n).apply();
            return true;
        }));
        rows.add(valueRow("Port number", () -> String.valueOf(Shares.port(this)), true, value -> {
            int n = 0;
            try { n = Integer.parseInt(value); } catch (NumberFormatException ignored) {}
            if (n < 1024 || n > 65535) return false;
            Shares.prefs(this).edit().putInt("port", n).apply();
            return true;
        }));
        addGroup(l, rows);
        l.addView(category("App"));
        addGroup(l, Collections.singletonList(switchRow("updates", "Auto check for updates", "Look for a new release on GitHub")));
        ScrollView s = new ScrollView(this);
        s.addView(l);
        return s;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    private int color(int attr) { return MaterialColors.getColor(this, attr, Color.GRAY); }

    private TextView label(String s, int sp, boolean secondary, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color(secondary ? com.google.android.material.R.attr.colorOnSurfaceVariant : com.google.android.material.R.attr.colorOnSurface));
        if (bold) t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        return t;
    }
    private TextView category(String s) {
        TextView t = label(s, 14, true, true);
        t.setPadding(dp(16), dp(16), dp(16), dp(12));
        return t;
    }
    private MaterialCardView card(View content, int topRadius, int bottomRadius) {
        MaterialCardView c = new MaterialCardView(this);
        c.setCardBackgroundColor(color(com.google.android.material.R.attr.colorSurfaceContainerHigh));
        c.setStrokeWidth(0);
        c.setCardElevation(0);
        c.setShapeAppearanceModel(ShapeAppearanceModel.builder()
            .setTopLeftCorner(CornerFamily.ROUNDED, dp(topRadius)).setTopRightCorner(CornerFamily.ROUNDED, dp(topRadius))
            .setBottomLeftCorner(CornerFamily.ROUNDED, dp(bottomRadius)).setBottomRightCorner(CornerFamily.ROUNDED, dp(bottomRadius)).build());
        c.addView(content);
        return c;
    }
    /** Cards with large outer corners and small inner corners. */
    private void addGroup(LinearLayout parent, List<View> rows) {
        for (int i = 0; i < rows.size(); i++) {
            MaterialCardView c = card(rows.get(i), i == 0 ? 24 : 6, i == rows.size() - 1 ? 24 : 6);
            View row = rows.get(i);
            c.setOnClickListener(v -> row.performClick());
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.bottomMargin = dp(3);
            parent.addView(c, p);
        }
    }
    private LinearLayout row(String title, TextView subtitle, View end) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(20), dp(14), dp(16), dp(14));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(label(title, 17, false, true));
        texts.addView(subtitle);
        r.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.leftMargin = dp(12);
        r.addView(end, p);
        return r;
    }
    private View switchRow(String key, String title, String summary) {
        MaterialSwitch s = new MaterialSwitch(this);
        if (key.equals("selected")) selectedSwitch = s;
        s.setContentDescription(title);
        s.setChecked(Shares.on(this, key));
        s.setOnCheckedChangeListener((v, checked) -> {
            Shares.prefs(this).edit().putBoolean(key, checked).apply();
            if (key.equals("updates")) checkUpdate();
            refresh();
        });
        LinearLayout r = row(title, label(summary, 14, true, false), s);
        r.setOnClickListener(v -> s.toggle());
        return r;
    }
    private View valueRow(String title, Supplier value, boolean number, Saver saver) {
        TextView current = label(value.get(), 14, true, false);
        LinearLayout r = row(title, current, label("\u203A", 24, false, false));
        r.setOnClickListener(v -> {
            EditText input = new EditText(this);
            input.setSingleLine();
            if (number) input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            input.setText(value.get());
            FrameLayout box = new FrameLayout(this);
            box.setPadding(dp(20), dp(8), dp(20), 0);
            box.addView(input);
            new MaterialAlertDialogBuilder(this).setTitle(title).setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    if (!saver.save(input.getText().toString().trim())) {
                        Toast.makeText(this, number ? "Enter 1024 to 65535" : "Name cannot be empty", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    current.setText(value.get());
                    saved();
                    refresh();
                }).show();
        });
        return r;
    }
    private interface Supplier { String get(); }
    private interface Saver { boolean save(String value); }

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
            MaterialButton remove = new MaterialButton(this, null, androidx.appcompat.R.attr.borderlessButtonStyle);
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
