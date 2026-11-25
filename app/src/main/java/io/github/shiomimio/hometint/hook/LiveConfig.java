// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint, licensed under the GNU GPL v3 (see LICENSE).
package io.github.shiomimio.hometint.hook;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import io.github.shiomimio.hometint.core.Keys;
import io.github.shiomimio.hometint.core.Resolver;
import io.github.shiomimio.hometint.core.Rules;

/**
 * Configuration as published by the settings app through LSPosed (remote preferences + remote files).
 * Edits arrive live: the icon cache is rebuilt in place, the launcher keeps running.
 */
final class LiveConfig {
    private LiveConfig() {}

    private static final long REFRESH_DELAY_MS = 400;
    private static volatile SharedPreferences prefs;
    private static volatile Rules rules = Rules.DEFAULT;
    private static volatile ClassLoader launcherCl;
    private static ModuleMain module;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Runnable refresh = LiveConfig::refreshLauncher;
    /** Decoded uploads by file id; dropped on every config change (ids are content hashes, so this is cheap). */
    private static final ConcurrentHashMap<String, Object> files = new ConcurrentHashMap<>();
    private static final Object MISSING = new Object();

    private static volatile long guardReset;
    private static volatile long restart;

    /** Kept strongly: SharedPreferences holds listeners weakly. */
    private static final SharedPreferences.OnSharedPreferenceChangeListener listener = (p, key) -> {
        if (Keys.RESTART.equals(key)) {
            long before = restart;
            restart = readLong(Keys.RESTART);
            if (restart > before) restartSoon();
            return;
        }
        if (Keys.GUARD_RESET.equals(key)) {
            long before = guardReset;
            guardReset = readGuardReset();
            ModuleMain m = module;
            if (guardReset > before && m != null) {
                Thread t = new Thread(() -> m.install(true), "HomeTintRearm");
                t.setDaemon(true);
                t.start();
            }
            return;
        }
        long before = rules.stamp;
        reload();
        if (rules.stamp != before) {
            ModuleMain.log("config changed (stamp " + rules.stamp + "), refreshing icons");
            refreshSoon();
        }
    };

    static void refreshSoon() {
        main.removeCallbacks(refresh);
        main.postDelayed(refresh, REFRESH_DELAY_MS);
    }

    static long guardReset() {
        return guardReset;
    }

    private static long readGuardReset() {
        return readLong(Keys.GUARD_RESET);
    }

    private static long readLong(String key) {
        try {
            SharedPreferences p = prefs;
            return p == null ? 0 : p.getLong(key, 0);
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * Requested from the settings app: end the process; the system restarts the launcher (an exit by signal, which
     * the crash guard doesn't count as a crash). The icon cache stays: its entries carry the config stamp, so stale
     * ones rebuild by themselves, while deleting it would make the launcher rebuild every ART+ icon at once.
     */
    /** After the current binder call or preference change has been answered. */
    static void restartSoon() {
        main.postDelayed(LiveConfig::restartLauncher, 300);
    }

    private static void restartLauncher() {
        ModuleMain.log("restart requested by the settings app");
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    static final Resolver.Files FILES = id -> {
        Object v = files.get(id);
        if (v == null) {
            v = MISSING;
            ModuleMain m = module;
            if (m != null) {
                try (ParcelFileDescriptor pfd = m.openRemoteFile(id)) {
                    Bitmap b = BitmapFactory.decodeFileDescriptor(pfd.getFileDescriptor());
                    if (b != null) v = b;
                } catch (Throwable t) {
                    ModuleMain.log("icon file " + id + " unavailable: " + t);
                }
            }
            files.put(id, v);
        }
        return v == MISSING ? null : (Bitmap) v;
    };

    static void init(ModuleMain m) {
        module = m;
        try {
            SharedPreferences p = m.getRemotePreferences(Keys.GROUP);
            p.registerOnSharedPreferenceChangeListener(listener);
            prefs = p;
        } catch (Throwable t) {
            ModuleMain.log("remote preferences unavailable, using defaults: " + t);
        }
        guardReset = readGuardReset();
        restart = readLong(Keys.RESTART);
        reload();
    }

    static void attach(ClassLoader cl) {
        launcherCl = cl;
    }

    static Rules rules() {
        return rules;
    }

    static SharedPreferences prefs() {
        return prefs;
    }

    private static void reload() {
        try {
            rules = Rules.from(prefs);
        } catch (Throwable t) {
            ModuleMain.log("config unreadable, using defaults: " + t);
            rules = Rules.DEFAULT;
        }
        files.clear();
        Resolver.clearCache();
    }

    /** Same path the launcher takes when the icon theme changes: drop cached icons, reload the model. */
    private static void refreshLauncher() {
        try {
            ClassLoader cl = launcherCl;
            Class<?> cApp = Ref.find("com.android.launcher3.LauncherAppState", cl);
            if (cApp == null) return;
            Method noCreate = Ref.method(cApp, "getInstanceNoCreate");
            Object app = noCreate == null ? null : noCreate.invoke(null);
            if (app == null) return;
            Object cache = Ref.call(app, "getIconCache");
            Method state = Ref.method(cache.getClass(), "updateSystemState");
            if (state != null) state.invoke(cache);
            Method compat = Ref.method(cApp, "refreshAndReloadLauncherCompat", int.class);
            if (compat != null) {
                compat.invoke(app, 1);
                return;
            }
            Class<?> icons = Ref.find("com.android.launcher3.icons.LauncherIcons", cl);
            Method clearPool = Ref.method(icons, "clearPool");
            if (clearPool != null) clearPool.invoke(null);
            Object idp = Ref.call(app, "getInvariantDeviceProfile");
            Method params = Ref.method(cache.getClass(), "updateIconParams", int.class, int.class);
            if (params != null) {
                params.invoke(cache, Ref.getInt(idp, "fillResIconDpi", 0), Ref.getInt(idp, "iconBitmapSize", 0));
            }
            Ref.call(Ref.call(app, "getModel"), "forceReload");
        } catch (Throwable t) {
            ModuleMain.log("icon refresh failed, changes apply after the launcher restarts: " + t);
        }
    }
}
