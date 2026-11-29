package com.oneplus.optimizer;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.ResolveInfo;
import android.os.IBinder;
import java.util.ArrayList;
import java.util.List;
import rikka.shizuku.Shizuku;

public class ShizukuManager {

    public static final String ORIGINAL_SHIZUKU_PKG = "moe.shizuku.privileged.api";
    public static final String SHIZUKU_PERMISSION = "moe.shizuku.manager.permission.API_V23";

    public interface Callback {
        void onReady(IUserService service);
        void onError(String message);
    }

    private static final Object LOCK = new Object();
    private static IUserService sUserService = null;
    private static ServiceConnection sConnection = null;
    private static boolean sBinding = false;
    private static Context sLastContext = null;
    private static final List<Callback> sPendingCallbacks = new ArrayList<>();

    private static final Shizuku.UserServiceArgs sArgs = new Shizuku.UserServiceArgs(
            new ComponentName("com.oneplus.optimizer", MyUserService.class.getName()))
            .daemon(false)
            .processNameSuffix("service")
            .tag("optimizer")
            .version(1);

    /** Resolves active Shizuku Manager package ID (supports Shizuku-Next Stealth clones). */
    public static String resolveShizukuPackage(Context context) {
        if (context == null) return ORIGINAL_SHIZUKU_PKG;
        PackageManager pm = context.getPackageManager();
        try {
            PermissionInfo pi = pm.getPermissionInfo(SHIZUKU_PERMISSION, 0);
            if (pi != null && pi.packageName != null && !pi.packageName.isEmpty()) {
                return pi.packageName;
            }
        } catch (Throwable ignored) {}

        try {
            Intent intent = new Intent("rikka.shizuku.intent.action.REQUEST_BINDER");
            List<ResolveInfo> list = pm.queryIntentActivities(intent, PackageManager.MATCH_DISABLED_COMPONENTS);
            if (list != null) {
                for (ResolveInfo ri : list) {
                    if (ri.activityInfo != null && ri.activityInfo.packageName != null
                            && !ORIGINAL_SHIZUKU_PKG.equals(ri.activityInfo.packageName)) {
                        return ri.activityInfo.packageName;
                    }
                }
                for (ResolveInfo ri : list) {
                    if (ri.activityInfo != null && ri.activityInfo.packageName != null) {
                        return ri.activityInfo.packageName;
                    }
                }
            }
        } catch (Throwable ignored) {}

        return ORIGINAL_SHIZUKU_PKG;
    }

    public static boolean isPackageInstalled(Context context, String pkg) {
        if (context == null || pkg == null || pkg.isEmpty()) return false;
        try {
            context.getPackageManager().getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isOriginalShizukuInstalled(Context context) {
        return isPackageInstalled(context, ORIGINAL_SHIZUKU_PKG);
    }

    public static boolean isShizukuSpoofed(Context context) {
        String resolved = resolveShizukuPackage(context);
        return !isOriginalShizukuInstalled(context)
                && !ORIGINAL_SHIZUKU_PKG.equals(resolved)
                && isPackageInstalled(context, resolved);
    }

    public static Intent getShizukuLaunchIntent(Context context) {
        if (context == null) return null;
        PackageManager pm = context.getPackageManager();
        String pkg = resolveShizukuPackage(context);
        Intent intent = pm.getLaunchIntentForPackage(pkg);
        if (intent == null && !ORIGINAL_SHIZUKU_PKG.equals(pkg)) {
            intent = pm.getLaunchIntentForPackage(ORIGINAL_SHIZUKU_PKG);
        }
        return intent;
    }

    public static boolean isShizukuAvailable() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean hasShizukuPermission() {
        if (!isShizukuAvailable()) return false;
        try {
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void clearCachedService() {
        synchronized (LOCK) {
            sUserService = null;
            sBinding = false;
        }
    }

    private static ServiceConnection ensureConnection() {
        synchronized (LOCK) {
            if (sConnection == null) {
                sConnection = new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        IUserService bound = IUserService.Stub.asInterface(service);
                        List<Callback> callbacks;
                        Context ctx;
                        synchronized (LOCK) {
                            sUserService = bound;
                            sBinding = false;
                            callbacks = new ArrayList<>(sPendingCallbacks);
                            sPendingCallbacks.clear();
                            ctx = sLastContext;
                        }
                        if (bound == null) {
                            for (Callback cb : callbacks) {
                                cb.onError("Shizuku bound null service.");
                            }
                            return;
                        }
                        if (ctx != null) {
                            final String hint = resolveShizukuPackage(ctx);
                            new Thread(() -> {
                                try { bound.setShizukuPackageHint(hint); } catch (Throwable ignored) {}
                            }).start();
                        }
                        for (Callback cb : callbacks) {
                            cb.onReady(bound);
                        }
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {
                        clearCachedService();
                    }

                    @Override
                    public void onBindingDied(ComponentName name) {
                        dispatchPendingError("Shizuku service binding died.");
                    }

                    @Override
                    public void onNullBinding(ComponentName name) {
                        dispatchPendingError("Shizuku service returned null binding.");
                    }
                };
            }
            return sConnection;
        }
    }

    private static void dispatchPendingError(String message) {
        List<Callback> callbacks;
        synchronized (LOCK) {
            sUserService = null;
            sBinding = false;
            callbacks = new ArrayList<>(sPendingCallbacks);
            sPendingCallbacks.clear();
        }
        for (Callback cb : callbacks) {
            cb.onError(message);
        }
    }

    public static void getService(Context context, Callback callback) {
        IUserService ready;
        synchronized (LOCK) {
            ready = (sUserService != null && sUserService.asBinder().isBinderAlive()) ? sUserService : null;
            if (ready == null) {
                sUserService = null;
            }
        }
        if (ready != null) {
            callback.onReady(ready);
            return;
        }

        if (!isShizukuAvailable()) {
            clearCachedService();
            callback.onError("Shizuku is not running. Please launch the Shizuku app first.");
            return;
        }

        if (!hasShizukuPermission()) {
            clearCachedService();
            callback.onError("Shizuku permission not granted. Please tap Authorize.");
            return;
        }

        boolean shouldBind = false;
        synchronized (LOCK) {
            if (sUserService != null && sUserService.asBinder().isBinderAlive()) {
                ready = sUserService;
            } else {
                sUserService = null;
                if (context != null) {
                    sLastContext = context.getApplicationContext();
                }
                sPendingCallbacks.add(callback);
                if (!sBinding) {
                    sBinding = true;
                    shouldBind = true;
                }
            }
        }

        if (ready != null) {
            callback.onReady(ready);
            return;
        }

        if (shouldBind) {
            try {
                Shizuku.bindUserService(sArgs, ensureConnection());
            } catch (Exception e) {
                dispatchPendingError("Failed to connect Shizuku service: " + e.getMessage());
            }
        }
    }
}
