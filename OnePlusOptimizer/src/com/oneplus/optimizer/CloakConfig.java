package com.oneplus.optimizer;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Persists custom sideloaded/modding cloak package additions and per-app
 * checkbox selections used across MainActivity, Banking Stealth, and home shortcuts.
 */
public final class CloakConfig {

    public static final String PREF_NAME = "revamp_cloak_prefs";
    private static final String KEY_CUSTOM_PKGS_CSV = "pref_custom_cloak_pkgs_csv";
    private static final String KEY_SELECTED_PKGS_CSV = "pref_selected_cloak_pkgs_csv";
    private static final String KEY_SELECTION_CUSTOMIZED = "pref_selection_customized";

    private CloakConfig() {}

    public static Set<String> parseCsv(String csv) {
        Set<String> set = new LinkedHashSet<>();
        if (csv == null || csv.trim().isEmpty()) return set;
        for (String token : csv.split(",")) {
            String p = token.trim();
            if (!p.isEmpty() && p.matches("[a-zA-Z0-9_.]+")) {
                set.add(p);
            }
        }
        return set;
    }

    public static String toCsv(Set<String> pkgs) {
        if (pkgs == null || pkgs.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String p : pkgs) {
            if (p == null) continue;
            String clean = p.trim();
            if (clean.isEmpty() || !clean.matches("[a-zA-Z0-9_.]+")) continue;
            if (sb.length() > 0) sb.append(",");
            sb.append(clean);
        }
        return sb.toString();
    }

    public static String getCustomPackagesCsv(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return toCsv(parseCsv(prefs.getString(KEY_CUSTOM_PKGS_CSV, "")));
    }

    public static Set<String> getCustomPackages(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return parseCsv(prefs.getString(KEY_CUSTOM_PKGS_CSV, ""));
    }

    public static void addCustomPackages(Context ctx, List<String> pkgs) {
        if (pkgs == null || pkgs.isEmpty()) return;
        SharedPreferences prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Set<String> custom = getCustomPackages(ctx);
        boolean Customized = prefs.getBoolean(KEY_SELECTION_CUSTOMIZED, false);
        Set<String> selected = parseCsv(prefs.getString(KEY_SELECTED_PKGS_CSV, ""));
        for (String p : pkgs) {
            if (p != null && p.matches("[a-zA-Z0-9_.]+")) {
                custom.add(p);
                if (Customized) {
                    selected.add(p);
                }
            }
        }
        SharedPreferences.Editor ed = prefs.edit().putString(KEY_CUSTOM_PKGS_CSV, toCsv(custom));
        if (Customized) {
            ed.putString(KEY_SELECTED_PKGS_CSV, toCsv(selected));
        }
        ed.apply();
    }

    public static void removeCustomPackage(Context ctx, String pkg) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Set<String> custom = getCustomPackages(ctx);
        custom.remove(pkg);
        Set<String> selected = parseCsv(prefs.getString(KEY_SELECTED_PKGS_CSV, ""));
        selected.remove(pkg);
        prefs.edit()
            .putString(KEY_CUSTOM_PKGS_CSV, toCsv(custom))
            .putString(KEY_SELECTED_PKGS_CSV, toCsv(selected))
            .apply();
    }

    public static boolean isCustomized(Context ctx) {
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SELECTION_CUSTOMIZED, false);
    }

    public static boolean isSelected(Context ctx, String pkg) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(KEY_SELECTION_CUSTOMIZED, false)) {
            return true;
        }
        return parseCsv(prefs.getString(KEY_SELECTED_PKGS_CSV, "")).contains(pkg);
    }

    public static void setSelected(Context ctx, String pkg, boolean isSelected, Set<String> allAvailable) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Set<String> current;
        if (!prefs.getBoolean(KEY_SELECTION_CUSTOMIZED, false)) {
            current = new LinkedHashSet<>(allAvailable);
        } else {
            current = parseCsv(prefs.getString(KEY_SELECTED_PKGS_CSV, ""));
        }
        if (isSelected) {
            current.add(pkg);
        } else {
            current.remove(pkg);
        }
        prefs.edit()
            .putBoolean(KEY_SELECTION_CUSTOMIZED, true)
            .putString(KEY_SELECTED_PKGS_CSV, toCsv(current))
            .apply();
    }

    public static void selectAll(Context ctx, Set<String> allAvailable) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SELECTION_CUSTOMIZED, true)
            .putString(KEY_SELECTED_PKGS_CSV, toCsv(allAvailable))
            .apply();
    }

    public static void selectNone(Context ctx) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SELECTION_CUSTOMIZED, true)
            .putString(KEY_SELECTED_PKGS_CSV, "")
            .apply();
    }

    public static String resolveSelectedCsv(Context ctx, Set<String> allAvailable) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(KEY_SELECTION_CUSTOMIZED, false)) {
            return allAvailable != null ? toCsv(allAvailable) : "__USE_DEFAULT__";
        }
        Set<String> saved = parseCsv(prefs.getString(KEY_SELECTED_PKGS_CSV, ""));
        if (allAvailable != null) {
            List<String> valid = new ArrayList<>();
            for (String s : saved) {
                if (allAvailable.contains(s)) valid.add(s);
            }
            return toCsv(new LinkedHashSet<>(valid));
        }
        return toCsv(saved);
    }
}
