package io.github.shiomimio.hometint.hook;

import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import io.github.shiomimio.hometint.core.IconRender;
import io.github.shiomimio.hometint.core.Resolver;
import io.github.shiomimio.hometint.core.Rules;

/**
 * Adds the two masks the launcher's themed drawable paints to its BitmapInfo: the glyph (from {@link Resolver})
 * and the ART+-shaped plate.
 */
final class MonoLayer {
    private MonoLayer() {}

    private static volatile Context appContext;
    /** Plates by icon size, for the system icon config in platesConfig. Guarded by itself. */
    private static final Map<Integer, Bitmap> plates = new HashMap<>();
    private static long platesConfig;
    private static volatile int shapeDumps;

    static void attach(Context ctx, LauncherActivityInfo lai, Object bitmapInfo) {
        try {
            appContext = ctx;
            Method lowRes = Ref.method(bitmapInfo.getClass(), "isLowRes");
            if (lowRes != null && (Boolean) lowRes.invoke(bitmapInfo)) return;
            Bitmap icon = (Bitmap) Ref.get(bitmapInfo, "icon");
            if (icon == null) return;
            int size = icon.getWidth();
            if (icon.getHeight() != size) return;
            Rules rules = LiveConfig.rules();
            if (rules.debug) dumpShapes(ctx, lai, icon, size);
            Resolver.Result r = Resolver.resolve(ctx, lai.getComponentName(), lai.getActivityInfo(), rules, LiveConfig.FILES);
            if (rules.debug) ModuleMain.debug(lai.getComponentName().flattenToShortString() + " -> " + r.source);
            if (r.glyph == null) return;
            Bitmap glyph = IconRender.toAlpha8(IconRender.render(ctx, r.glyph, size));
            Bitmap plate = plate(size);
            if (glyph != null && plate != null && IconRender.persistable(glyph)) {
                Method set = Ref.method(bitmapInfo.getClass(), "setMonoIcon", Bitmap.class, Bitmap.class);
                if (set != null) set.invoke(bitmapInfo, glyph, plate);
            }
        } catch (Throwable t) {
            ModuleMain.log("mono layer failed for " + lai.getComponentName() + ": " + t);
        }
    }

    /** ART+-shaped plate for the given icon size; cached per size until the system icon config changes. */
    static Bitmap plate(int size) {
        Context ctx = context();
        if (ctx == null) return null;
        long config = iconConfig(ctx.getResources());
        synchronized (plates) {
            if (config != platesConfig) {
                plates.clear();
                platesConfig = config;
            }
            Bitmap b = plates.get(size);
            if (b == null) {
                b = IconRender.toAlpha8(IconRender.render(ctx, null, size));
                if (b != null) plates.put(size, b);
            }
            return b;
        }
    }

    private static Context context() {
        Context c = appContext;
        if (c != null) return c;
        try {
            Object app = Ref.callStatic(Class.forName("android.app.ActivityThread"), "currentApplication");
            if (app != null) appContext = c = (Context) app;
        } catch (Throwable ignored) {
        }
        return c;
    }

    private static long iconConfig(Resources res) {
        try {
            Object extra = Ref.call(res.getConfiguration(), "getOplusExtraConfiguration");
            return Ref.getLong(extra, "mUxIconConfig", 0);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Debug only: writes the plate and a few real ART+ icons next to the crash guard state for comparison. */
    private static void dumpShapes(Context ctx, LauncherActivityInfo lai, Bitmap icon, int size) {
        int n;
        synchronized (MonoLayer.class) {
            n = shapeDumps++;
        }
        if (n >= 8) return;
        if (n == 0) dump(IconRender.render(ctx, null, size), "shape_plate.png");
        dump(icon, "shape_art_" + lai.getComponentName().getPackageName() + ".png");
    }

    static void dump(Bitmap b, String name) {
        if (b == null) return;
        try {
            Bitmap src = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
            Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
            new Canvas(out).drawBitmap(src, 0, 0, null);
            try (FileOutputStream f = new FileOutputStream(new File(CrashGuard.dir(), name))) {
                out.compress(Bitmap.CompressFormat.PNG, 100, f);
            }
        } catch (Throwable t) {
            ModuleMain.log("shape dump failed: " + t);
        }
    }
}
