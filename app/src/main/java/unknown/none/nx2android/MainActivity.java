package unknown.none.nx2android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.ProgressBar;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import rikka.shizuku.Shizuku;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;

public class MainActivity extends Activity {
    private WebView web;
    private TextView logView;
    private TextView setupStage;
    private ScrollView scroll;
    private final Handler h = new Handler(Looper.getMainLooper());
    private String loadedToken = "";
    private String lastLogSnapshot = "";
    private static final int SHIZUKU_PERMISSION_REQUEST = 7314;
    private String pendingDataPath = "";
    private String pendingDataPackage = "";
    private boolean shizukuPermissionPending = false;
    private boolean dataCopyRunning = false;
    private boolean shizukuTestPending = false;
    private final Shizuku.OnBinderReceivedListener shizukuBinderListener =
            () -> h.post(this::resumePendingDataCopy);
    private final Shizuku.OnRequestPermissionResultListener shizukuPermissionListener =
            (requestCode, grantResult) -> {
                if (requestCode != SHIZUKU_PERMISSION_REQUEST) return;
                shizukuPermissionPending = false;
                boolean wasDiagnosticTest = shizukuTestPending;
                shizukuTestPending = false;
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    if (wasDiagnosticTest) runShizukuAccessTest();
                    else resumePendingDataCopy();
                } else if (wasDiagnosticTest) {
                    Toast.makeText(MainActivity.this, "Shizuku permission was not granted. Your pending data pack was kept.", Toast.LENGTH_LONG).show();
                } else {
                    clearPendingDataCopy();
                    dataCopyStatus("Shizuku permission was not granted. The data pack remains in the output folder.", false);
                }
            };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2A1D29, 0xFF11131A, 0xFF0D0F15}));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(28, 48, 28, 28);
        TextView brand = new TextView(this);
        brand.setText("nx2android");
        brand.setTextColor(0xFFFF8298);
        brand.setTextSize(15);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        col.addView(brand);
        TextView title = new TextView(this);
        title.setText("Getting your phone ready");
        title.setTextColor(0xFFF7F4F7);
        title.setTextSize(27);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(0, 24, 0, 8);
        col.addView(title);
        TextView subtitle = new TextView(this);
        subtitle.setText("The first launch prepares the Linux environment and downloads the tools needed to build Android ports. This only happens once.");
        subtitle.setTextColor(0xFFB6B3C0);
        subtitle.setTextSize(14);
        subtitle.setPadding(0, 0, 0, 24);
        col.addView(subtitle);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(20, 20, 20, 20);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xFF1D202A); panelBg.setCornerRadius(22); panelBg.setStroke(1, 0xFF3A3D4A);
        panel.setBackground(panelBg);
        TextView panelTitle = new TextView(this);
        panelTitle.setText("Preparing nx2android"); panelTitle.setTextColor(0xFFF4F2F7); panelTitle.setTextSize(16); panelTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        panel.addView(panelTitle);
        setupStage = new TextView(this);
        setupStage.setText("Starting setup…"); setupStage.setTextColor(0xFFB9B7C3); setupStage.setTextSize(13); setupStage.setPadding(0, 10, 0, 16);
        panel.addView(setupStage);
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFFF07890));
        panel.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 7));
        TextView hint = new TextView(this);
        hint.setText("Keep the app open and stay connected to the internet. Setup can take around 10 minutes."); hint.setTextColor(0xFF9295A4); hint.setTextSize(12); hint.setPadding(0, 14, 0, 0);
        panel.addView(hint);
        LinearLayout.LayoutParams panelLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); panelLp.bottomMargin = 18;
        col.addView(panel, panelLp);
        scroll = new ScrollView(this);
        scroll.setVisibility(View.GONE);
        logView = new TextView(this); logView.setTextColor(0xFFB8BBC8); logView.setTextSize(11); logView.setTypeface(Typeface.MONOSPACE); logView.setPadding(14, 14, 14, 14);
        scroll.addView(logView);
        col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView toggle = new TextView(this);
        toggle.setText("Show technical log  +"); toggle.setTextColor(0xFFFF9AAA); toggle.setTextSize(13); toggle.setPadding(2, 8, 2, 10);
        toggle.setOnClickListener(v -> { boolean show = scroll.getVisibility() != View.VISIBLE; scroll.setVisibility(show ? View.VISIBLE : View.GONE); toggle.setText(show ? "Hide technical log  −" : "Show technical log  +"); });
        col.addView(toggle);
        LinearLayout bar = new LinearLayout(this);
        Button copy = new Button(this); copy.setText("Copy log");
        copy.setOnClickListener(v -> { ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("nx2android log", ProotService.snapshot())); Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show(); });
        Button retry = new Button(this); retry.setText("Retry setup");
        retry.setOnClickListener(v -> { Intent i = new Intent(this, ProotService.class); stopService(i); startForegroundService(i); });
        bar.addView(copy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(retry, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(bar);
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        web = new WebView(this);
        web.setVisibility(View.GONE);
        web.setBackgroundColor(0xFF0D0D10);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            private boolean isLocalUi(Uri uri) {
                return uri != null
                        && "http".equalsIgnoreCase(uri.getScheme())
                        && "127.0.0.1".equalsIgnoreCase(uri.getHost())
                        && uri.getPort() == ProotService.PORT;
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (isLocalUi(uri)) return false;
                // Never load remote pages or frames in the WebView: NX2A is a
                // JavaScript bridge and must only be exposed to our local UI.
                if (request.isForMainFrame() && uri != null && "https".equalsIgnoreCase(uri.getScheme())) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); } catch (Exception ignored) { }
                }
                return true;
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                Uri uri = Uri.parse(url);
                if (isLocalUi(uri)) return false;
                if (uri != null && "https".equalsIgnoreCase(uri.getScheme())) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); } catch (Exception ignored) { }
                }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "NX2A");
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener);
        Shizuku.addBinderReceivedListener(shizukuBinderListener);
        SharedPreferences transferPrefs = getSharedPreferences("nx2a", MODE_PRIVATE);
        pendingDataPath = transferPrefs.getString("pending_data_path", "");
        pendingDataPackage = transferPrefs.getString("pending_data_package", "");

        startForegroundService(new Intent(this, ProotService.class));
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        } else {
            askBattery();
        }
        h.post(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (ProotService.ready) {
                if (!loadedToken.equals(ProotService.token)) {
                    loadedToken = ProotService.token;
                    web.loadUrl("http://127.0.0.1:" + ProotService.PORT + "/?t=" + loadedToken);
                    web.setVisibility(View.VISIBLE);
                }
            } else {
                if (!loadedToken.isEmpty()) { loadedToken = ""; web.setVisibility(View.GONE); }
                String snapshot = ProotService.snapshot();
                if (!snapshot.equals(lastLogSnapshot)) {
                    boolean wasAtBottom = scroll.getChildCount() == 0
                            || scroll.getScrollY() + scroll.getHeight() >= scroll.getChildAt(0).getHeight() - 24;
                    logView.setText(snapshot);
                    lastLogSnapshot = snapshot;
                    if (wasAtBottom && scroll.getVisibility() == View.VISIBLE) scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                    String[] lines = snapshot.split("\\n");
                    for (int i = lines.length - 1; i >= 0; i--) {
                        String line = lines[i].trim();
                        if (!line.isEmpty()) { setupStage.setText(line.length() > 100 ? line.substring(0, 100) + "…" : line); break; }
                    }
                }
            }
            h.postDelayed(this, 800);
        }
    };

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        askBattery();
    }

    /** Explains why first, then shows Android's own prompt. Asked again at most once if the user cancels. */
    private void askBattery() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        final SharedPreferences sp = getSharedPreferences("nx2a", MODE_PRIVATE);
        if (pm.isIgnoringBatteryOptimizations(getPackageName()) || sp.getInt("battery_declined", 0) >= 2) return;
        new AlertDialog.Builder(this)
                .setTitle("Allow background activity?")
                .setMessage("nx2android needs the battery setting \"Unrestricted\" (no limit) so that setup, downloads and porting keep running in the background while the screen is off or you use other apps. Without it Android can stop them halfway.\n\nTap OK to open Android's prompt for it.")
                .setPositiveButton("OK", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
                    } catch (Exception e) {
                        startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    }
                })
                .setNegativeButton("Cancel", (d, w) -> sp.edit().putInt("battery_declined", sp.getInt("battery_declined", 0) + 1).apply())
                .show();
    }

    @Override protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener);
        Shizuku.removeBinderReceivedListener(shizukuBinderListener);
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        h.postDelayed(this::resumePendingDataCopy, 400);
    }

    @Override public void onBackPressed() {
        if (web.getVisibility() == View.VISIBLE && web.canGoBack()) web.goBack();
        else moveTaskToBack(true);
    }

    private void doInstall(String path) {
        try {
            String p = path.startsWith("/sdcard/") ? Environment.getExternalStorageDirectory().getAbsolutePath() + path.substring(7) : path;
            File f = new File(p);
            if (!f.isFile()) { Toast.makeText(this, "APK not found: " + p, Toast.LENGTH_LONG).show(); return; }
            if (!getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(this, "Allow installs from nx2android, then tap Install APK again", Toast.LENGTH_LONG).show();
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                return;
            }
            Uri u = FileProvider.getUriForFile(this, getPackageName() + ".files", f);
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Install failed: " + e, Toast.LENGTH_LONG).show();
        }
    }

    /** Automatically copies the completed pack into this game's Android/data files directory. */
    private void requestDataPackCopy(String path, String packageName) {
        try {
            if (path == null || packageName == null ||
                    !packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) {
                dataCopyStatus("The porter did not return a valid data-pack path or package name.", false);
                return;
            }
            File source = new File(path).getCanonicalFile();
            File marker = new File(source, "nx2a-data.json");
            if (!source.isDirectory() || !marker.isFile()) {
                dataCopyStatus("The finished data pack could not be found: " + source, false);
                return;
            }
            org.json.JSONObject info = new org.json.JSONObject(
                    new String(java.nio.file.Files.readAllBytes(marker.toPath()), java.nio.charset.StandardCharsets.UTF_8));
            if (!packageName.equals(info.optString("package"))) {
                dataCopyStatus("The data pack package does not match the APK. Nothing was copied.", false);
                return;
            }
            pendingDataPath = source.getAbsolutePath();
            pendingDataPackage = packageName;
            savePendingDataCopy();
            if (!Shizuku.pingBinder()) {
                new AlertDialog.Builder(this)
                        .setTitle("Start Shizuku to install game data")
                        .setMessage("The APK and data pack are ready. Start Shizuku, then return here. nx2android will resume the transfer automatically. You will not need to rebuild the game.")
                        .setPositiveButton("Open Shizuku", (d, w) -> {
                            Intent launch = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                            if (launch != null) startActivity(launch);
                            else startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")));
                        })
                        .setNegativeButton("Later", null).show();
                dataCopyStatus("Waiting for Shizuku. The data pack is saved and will transfer when Shizuku is running.", false);
                return;
            }
            resumePendingDataCopy();
        } catch (Exception e) {
            dataCopyStatus("Could not prepare automatic data installation: " + e.getMessage(), false);
        }
    }

    private void savePendingDataCopy() {
        getSharedPreferences("nx2a", MODE_PRIVATE).edit()
                .putString("pending_data_path", pendingDataPath)
                .putString("pending_data_package", pendingDataPackage).apply();
    }

    private void clearPendingDataCopy() {
        pendingDataPath = ""; pendingDataPackage = "";
        getSharedPreferences("nx2a", MODE_PRIVATE).edit()
                .remove("pending_data_path").remove("pending_data_package").apply();
    }

    private void resumePendingDataCopy() {
        if (pendingDataPath.isEmpty() || pendingDataPackage.isEmpty() || dataCopyRunning) return;
        try {
            if (!Shizuku.pingBinder()) return;
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                if (!shizukuPermissionPending) {
                    shizukuPermissionPending = true;
                    Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST);
                    dataCopyStatus("Approve nx2android in Shizuku. The data transfer will resume automatically.", false);
                }
                return;
            }
            dataCopyRunning = true;
            copyDataPackWithShizuku(pendingDataPath, pendingDataPackage);
        } catch (Exception e) {
            dataCopyStatus("Shizuku is not ready: " + e.getMessage(), false);
        }
    }

    private void copyDataPackWithShizuku(String source, String packageName) {
        dataCopyStatus("Preparing automatic data-pack transfer…", false);
        new Thread(() -> {
            int exit = -1;
            String error = "";
            try {
                String script = "set -eu\n" +
                        "src=" + shellQuote(source) + "\n" +
                        "dst=" + shellQuote("/sdcard/Android/data/" + packageName + "/files") + "\n" +
                        "[ -d \"$src\" ] || { echo 'Data-pack source disappeared'; exit 2; }\n" +
                        "[ -f \"$src/nx2a-data.json\" ] || { echo 'Data-pack manifest is missing'; exit 2; }\n" +
                        "mkdir -p \"$dst\"\n" +
                        "total=$(find \"$src\" -type f -exec stat -c %s {} + | awk '{s += $1} END {printf \"%.0f\", s}')\n" +
                        "done_bytes=0\n" +
                        "find \"$src\" -type f | while IFS= read -r f; do\n" +
                        "  rel=${f#\"$src\"/}\n" +
                        "  [ \"$rel\" = 'nx2a-data.json' ] && continue\n" +
                        "  size=$(stat -c %s \"$f\")\n" +
                        "  mkdir -p \"$dst/$(dirname \"$rel\")\"\n" +
                        "  cat \"$f\" > \"$dst/$rel\"\n" +
                        "  done_bytes=$((done_bytes + size))\n" +
                        "  printf 'NX2A_PROGRESS:%s:%s\\n' \"$done_bytes\" \"$total\"\n" +
                        "done\n" +
                        "size=$(stat -c %s \"$src/nx2a-data.json\")\n" +
                        "cat \"$src/nx2a-data.json\" > \"$dst/nx2a-data.json\"\n" +
                        "done_bytes=$((done_bytes + size))\n" +
                        "printf 'NX2A_PROGRESS:%s:%s\\n' \"$done_bytes\" \"$total\"\n" +
                        "test -s \"$dst/nx2a-data.json\"\n" +
                        "echo NX2A_COPY_OK\n";
                Process process = Shizuku.newProcess(new String[]{"sh", "-c", script + " 2>&1"}, null, null);
                if (process == null) throw new IOException("Shizuku did not start the shell process.");
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.startsWith("NX2A_PROGRESS:")) {
                            String[] parts = line.substring(14).split(":", 2);
                            if (parts.length == 2) dataCopyProgress(Long.parseLong(parts[0]), Long.parseLong(parts[1]));
                        } else if (!line.equals("NX2A_COPY_OK")) error = line;
                    }
                }
                exit = process.waitFor();
                if (exit != 0 && error.isEmpty()) error = "Shell copy exited with code " + exit;
            } catch (Exception e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            final boolean ok = exit == 0;
            final String message = ok
                    ? "Data pack installed in Android/data/" + packageName + "/files"
                    : "Automatic data transfer failed: " + error;
            runOnUiThread(() -> {
                dataCopyRunning = false;
                if (ok) {
                    clearPendingDataCopy();
                    dataCopyProgress(1, 1);
                    dataCopyStatus(message, true);
                } else dataCopyStatus(message, false);
            });
        }, "nx2a-shizuku-copy").start();
    }

    private static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private void dataCopyProgress(long done, long total) {
        runOnUiThread(() -> {
            if (web == null) return;
            web.evaluateJavascript("nx2aDataCopyProgress(" + Math.max(0, done) + "," + Math.max(0, total) + ")", null);
        });
    }

    private void dataCopyStatus(String message, boolean success) {
        runOnUiThread(() -> {
            if (web == null) return;
            web.evaluateJavascript("nx2aDataCopyStatus(" + org.json.JSONObject.quote(message) + "," + success + ")", null);
            Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
        });
    }

    private String pickId = "";
    private boolean pickDir = false;

    /** Android's own file picker (it lists SD cards, USB drives and every storage app); the answer is turned into a path the porter can read. */
    private void startPick(String id, boolean dir) {
        pickId = id; pickDir = dir;
        Intent i = new Intent(dir ? Intent.ACTION_OPEN_DOCUMENT_TREE : Intent.ACTION_OPEN_DOCUMENT);
        if (!dir) { i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*"); }
        try { startActivityForResult(i, 4711); }
        catch (Exception e) { Toast.makeText(this, "No file picker on this phone", Toast.LENGTH_LONG).show(); }
    }

    /** content://.../primary:Games/x or .../1234-ABCD:Games/x -> /sdcard/Games/x or /storage/1234-ABCD/Games/x; "" when the picker's choice has no real path (Downloads, cloud apps). */
    private String pathOf(Uri u) {
        try {
            String id = pickDir ? android.provider.DocumentsContract.getTreeDocumentId(u) : android.provider.DocumentsContract.getDocumentId(u);
            if (id == null) return "";
            if (id.startsWith("raw:")) return id.substring(4);
            int k = id.indexOf(':');
            if (k < 0) return "";
            String vol = id.substring(0, k), rest = id.substring(k + 1);
            String base = vol.equals("primary") ? Environment.getExternalStorageDirectory().getAbsolutePath() : "/storage/" + vol;
            return rest.isEmpty() ? base : base + "/" + rest;
        } catch (Exception e) { return ""; }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 4711 || res != RESULT_OK || data == null || data.getData() == null) return;
        String p = pathOf(data.getData());
        if (p.isEmpty()) { Toast.makeText(this, "That location has no file path. Pick it from Internal storage or the SD card.", Toast.LENGTH_LONG).show(); return; }
        web.evaluateJavascript("nx2aPicked(" + org.json.JSONObject.quote(pickId) + "," + org.json.JSONObject.quote(p) + ")", null);
    }


    private void showNativeSettings() {
        String status;
        try {
            if (!Shizuku.pingBinder()) status = "Shizuku service: not connected\nStart Shizuku first.";
            else if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) status = "Shizuku service: connected\nApp access: not authorized";
            else status = "Shizuku service: connected\nApp access: authorized\nProcess test: not run";
        } catch (Exception e) { status = "Status unavailable: " + e.getMessage(); }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert).setTitle("nx2android Settings")
                .setMessage("Shizuku diagnostics\n\nShizuku\n" + status
                        + "\n\nTest Shizuku runs a harmless privileged identity check. It does not change files.")
                .setPositiveButton("Test Shizuku", (d, w) -> runShizukuAccessTest())
                .setNeutralButton("Open Shizuku", (d, w) -> {
                    Intent launch = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                    if (launch != null) startActivity(launch);
                    else startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")));
                }).setNegativeButton("Close", null).show();
    }

    private void runShizukuAccessTest() {
        try {
            if (!Shizuku.pingBinder()) {
                new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert).setTitle("Shizuku is not running")
                        .setMessage("Start the Shizuku service, return here, and run the test again.")
                        .setPositiveButton("Open Shizuku", (d, w) -> {
                            Intent launch = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                            if (launch != null) startActivity(launch);
                            else startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")));
                        }).setNegativeButton("Close", null).show();
                return;
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                shizukuTestPending = true;
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST);
                Toast.makeText(this, "Approve nx2android in Shizuku to continue the test.", Toast.LENGTH_LONG).show();
                return;
            }
            Toast.makeText(this, "Testing Shizuku process access…", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                String output;
                int exit = -1;
                try {
                    Process process = Shizuku.newProcess(new String[]{"sh", "-c", "id && echo NX2A_SHIZUKU_OK"}, null, null);
                    if (process == null) throw new IOException("Shizuku did not create a process.");
                    StringBuilder result = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                        String line;
                        while ((line = reader.readLine()) != null) result.append(line).append('\n');
                    }
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
                        String line;
                        while ((line = reader.readLine()) != null) result.append(line).append('\n');
                    }
                    exit = process.waitFor();
                    output = result.toString().trim();
                } catch (Exception e) { output = e.getClass().getSimpleName() + ": " + e.getMessage(); }
                final int resultCode = exit;
                final String resultText = output;
                runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_Material_Light_Dialog_Alert)
                        .setTitle(resultCode == 0 && resultText.contains("NX2A_SHIZUKU_OK") ? "Shizuku is working" : "Shizuku test failed")
                        .setMessage("Exit code: " + resultCode + "\n" + resultText)
                        .setPositiveButton("Done", null).show());
            }, "nx2a-shizuku-diagnostic").start();
        } catch (Exception e) {
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert).setTitle("Shizuku test failed")
                    .setMessage(e.toString()).setPositiveButton("OK", null).show();
        }
    }

    private class Bridge {\n        @JavascriptInterface public void openSettings() { runOnUiThread(MainActivity.this::showNativeSettings); }
        @JavascriptInterface public void pick(String id, boolean dir) { runOnUiThread(() -> startPick(id, dir)); }
        @JavascriptInterface public void runProotExperiments() {
            startForegroundService(new Intent(MainActivity.this, ProotService.class).setAction("experiments"));
        }

        @JavascriptInterface public void traceDotnet() {
            startForegroundService(new Intent(MainActivity.this, ProotService.class).setAction("trace"));
        }

        @JavascriptInterface public void installApk(String path) { runOnUiThread(() -> doInstall(path)); }
        @JavascriptInterface public void installDataPack(String path, String packageName) {
            runOnUiThread(() -> requestDataPackCopy(path, packageName));
        }

        @JavascriptInterface public void quit() {
            runOnUiThread(() -> {
                stopService(new Intent(MainActivity.this, ProotService.class));
                finishAffinity();
                h.postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 600);
            });
        }
    }
}
