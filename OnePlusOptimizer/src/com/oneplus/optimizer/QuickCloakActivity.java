package com.oneplus.optimizer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.util.LinkedHashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Headless quick-action trampoline for Home Screen / Launcher shortcuts so users
 * can cloak/uncloak selected modding apps, toggle Banking Stealth, or keep
 * persistent launcher shortcuts to cloaked apps even when disabled.
 */
public class QuickCloakActivity extends Activity {

    public static final String ACTION_SHORTCUT_CLOAK = "com.oneplus.optimizer.ACTION_SHORTCUT_CLOAK";
    public static final String ACTION_SHORTCUT_UNCLOAK = "com.oneplus.optimizer.ACTION_SHORTCUT_UNCLOAK";
    public static final String ACTION_SHORTCUT_STEALTH_ON = "com.oneplus.optimizer.ACTION_SHORTCUT_STEALTH_ON";
    public static final String ACTION_SHORTCUT_STEALTH_OFF = "com.oneplus.optimizer.ACTION_SHORTCUT_STEALTH_OFF";
    public static final String ACTION_SHORTCUT_APP = "com.oneplus.optimizer.ACTION_SHORTCUT_APP";
    public static final String EXTRA_PKG = "extra_pkg";
    public static final String EXTRA_NAME = "extra_name";
    public static final String EXTRA_OPEN_AFTER = "extra_open_after";

    private final Handler mHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        String action = intent != null ? intent.getAction() : null;
        if (action == null) {
            finish();
            return;
        }

        switch (action) {
            case ACTION_SHORTCUT_CLOAK:
                runBatchCloak(true);
                break;
            case ACTION_SHORTCUT_UNCLOAK:
                runBatchCloak(false);
                break;
            case ACTION_SHORTCUT_STEALTH_ON:
                runStealthOn();
                break;
            case ACTION_SHORTCUT_STEALTH_OFF:
                runStealthOff();
                break;
            case ACTION_SHORTCUT_APP:
                handleSingleApp(intent);
                break;
            default:
                finish();
                break;
        }
    }

    private void toastAndFinish(final String msg) {
        mHandler.post(() -> {
            Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private Set<String> extractPackages(String jsonStr) {
        Set<String> all = new LinkedHashSet<>();
        try {
            JSONArray arr = new JSONArray(jsonStr);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String p = o.optString("pkg", "").trim();
                if (!p.isEmpty()) all.add(p);
            }
        } catch (Exception ignored) {}
        return all;
    }

    private void runBatchCloak(final boolean cloak) {
        if (!ShizukuManager.isShizukuAvailable() || !ShizukuManager.hasShizukuPermission()) {
            toastAndFinish("Start Shizuku first to " + (cloak ? "cloak" : "uncloak") + " selected apps.");
            return;
        }
        new Thread(() -> ShizukuManager.getService(getApplicationContext(), new ShizukuManager.Callback() {
            @Override
            public void onReady(IUserService service) {
                new Thread(() -> {
                    try {
                        String customCsv = CloakConfig.getCustomPackagesCsv(getApplicationContext());
                        Set<String> available = extractPackages(service.getAppsCloakStatusJson(customCsv));
                        String selectedCsv = CloakConfig.resolveSelectedCsv(getApplicationContext(), available);
                        if (selectedCsv.isEmpty()) {
                            toastAndFinish("No apps selected in Sideloaded / Modding Apps Cloak.");
                            return;
                        }
                        service.cloakPackageList(selectedCsv, cloak);
                        int count = CloakConfig.parseCsv(selectedCsv).size();
                        toastAndFinish((cloak ? "🔒 Cloaked " : "🔓 Uncloaked ") + count + " selected app(s).");
                    } catch (Exception e) {
                        toastAndFinish("Failed: " + e.getMessage());
                    }
                }).start();
            }

            @Override
            public void onError(String message) {
                toastAndFinish(message);
            }
        })).start();
    }

    private void runStealthOn() {
        if (!ShizukuManager.isShizukuAvailable() || !ShizukuManager.hasShizukuPermission()) {
            toastAndFinish("Start Shizuku first to engage Banking Stealth.");
            return;
        }
        new Thread(() -> ShizukuManager.getService(getApplicationContext(), new ShizukuManager.Callback() {
            @Override
            public void onReady(IUserService service) {
                new Thread(() -> {
                    try {
                        String customCsv = CloakConfig.getCustomPackagesCsv(getApplicationContext());
                        Set<String> available = extractPackages(service.getAppsCloakStatusJson(customCsv));
                        String selectedCsv = CloakConfig.resolveSelectedCsv(getApplicationContext(), available);
                        getSharedPreferences("revamp_stealth_prefs", Context.MODE_PRIVATE).edit()
                            .putBoolean("pref_shizuku_cloaked", true)
                            .putBoolean("pref_pending_banking_restore", false)
                            .apply();
                        service.engageFullBankingStealthWithSelection(false, selectedCsv);
                        ShizukuManager.clearCachedService();
                        toastAndFinish("🛡 Banking Stealth Engaged");
                    } catch (Exception e) {
                        toastAndFinish("Stealth error: " + e.getMessage());
                    }
                }).start();
            }

            @Override
            public void onError(String message) {
                toastAndFinish(message);
            }
        })).start();
    }

    private void runStealthOff() {
        try {
            android.provider.Settings.Global.putInt(getContentResolver(),
                android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1);
            android.provider.Settings.Global.putInt(getContentResolver(),
                android.provider.Settings.Global.ADB_ENABLED, 1);
            android.provider.Settings.Global.putInt(getContentResolver(), "adb_wifi_enabled", 1);
        } catch (Exception ignored) {}

        SharedPreferences stealthPrefs = getSharedPreferences("revamp_stealth_prefs", Context.MODE_PRIVATE);
        stealthPrefs.edit().putBoolean("pref_shizuku_cloaked", false).apply();

        if (!ShizukuManager.isShizukuAvailable() || !ShizukuManager.hasShizukuPermission()) {
            stealthPrefs.edit().putBoolean("pref_pending_banking_restore", true).apply();
            Intent shizIntent = ShizukuManager.getShizukuLaunchIntent(getApplicationContext());
            if (shizIntent != null) {
                shizIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(shizIntent);
            }
            toastAndFinish("Dev/ADB enabled. Start Shizuku & open app to finish restore.");
            return;
        }

        stealthPrefs.edit().putBoolean("pref_pending_banking_restore", false).apply();
        new Thread(() -> ShizukuManager.getService(getApplicationContext(), new ShizukuManager.Callback() {
            @Override
            public void onReady(IUserService service) {
                new Thread(() -> {
                    try {
                        service.exitFullBankingStealth();
                        toastAndFinish("☀ Exited Banking Stealth & uncloaked tools.");
                    } catch (Exception e) {
                        toastAndFinish("Restore failed: " + e.getMessage());
                    }
                }).start();
            }

            @Override
            public void onError(String message) {
                toastAndFinish(message);
            }
        })).start();
    }

    private void handleSingleApp(Intent intent) {
        final String pkg = intent.getStringExtra(EXTRA_PKG);
        final String label = intent.getStringExtra(EXTRA_NAME);
        final boolean openAfter = intent.getBooleanExtra(EXTRA_OPEN_AFTER, true);
        if (pkg == null || !pkg.matches("[a-zA-Z0-9_.]+") || "com.oneplus.optimizer".equals(pkg)) {
            finish();
            return;
        }
        final String disp = (label != null && !label.isEmpty()) ? label : pkg;
        boolean currentlyDisabled = false;
        try {
            ApplicationInfo ai = getPackageManager().getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS);
            currentlyDisabled = !ai.enabled;
        } catch (Exception e) {
            toastAndFinish("Package not installed: " + pkg);
            return;
        }

        final boolean targetCloak = openAfter ? false : !currentlyDisabled;
        if (!targetCloak && !currentlyDisabled && openAfter) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
                finish();
                return;
            }
        }

        if (!ShizukuManager.isShizukuAvailable() || !ShizukuManager.hasShizukuPermission()) {
            toastAndFinish("Start Shizuku first to toggle " + disp);
            return;
        }

        new Thread(() -> ShizukuManager.getService(getApplicationContext(), new ShizukuManager.Callback() {
            @Override
            public void onReady(IUserService service) {
                new Thread(() -> {
                    try {
                        boolean cloakedNow = service.setAppCloaked(pkg, targetCloak);
                        if (!cloakedNow && openAfter) {
                            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
                            if (launch != null) {
                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(launch);
                                mHandler.post(() -> finish());
                                return;
                            }
                        }
                        toastAndFinish((cloakedNow ? "🔒 Cloaked: " : "🔓 Uncloaked: ") + disp);
                    } catch (Exception e) {
                        toastAndFinish("Failed: " + e.getMessage());
                    }
                }).start();
            }

            @Override
            public void onError(String message) {
                toastAndFinish(message);
            }
        })).start();
    }

    public static boolean pinShortcut(Context ctx, String id, String shortLabel, String longLabel, Intent launchIntent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false;
        ShortcutManager sm = ctx.getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) return false;
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        ShortcutInfo info = new ShortcutInfo.Builder(ctx, id)
            .setShortLabel(shortLabel)
            .setLongLabel(longLabel)
            .setIcon(Icon.createWithResource(ctx, R.drawable.ic_launcher))
            .setIntent(launchIntent)
            .build();
        return sm.requestPinShortcut(info, null);
    }
}
