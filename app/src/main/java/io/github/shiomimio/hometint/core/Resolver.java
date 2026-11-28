// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.core;

import android.os.Build;
import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import java.io.File;
import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import org.xmlpull.v1.XmlPullParser;

/**
 * Picks the monochrome glyph for a launcher activity: its rule first, then the stage order
 * (default: app's own layer &gt; system redraw &gt; generated). Shared by the launcher hook and the settings
 * app's previews, so both always agree.
 */
public final class Resolver {
    private Resolver() {}

    /** Where uploaded masks come from (remote files in the launcher, local files in the app). */
    public interface Files {
        Bitmap load(String id);
    }

    /** What produced a glyph; {@link #ORIGINAL} means the ART+ icon stays. */
    public enum Source { RULE_FILE, RULE_PKG, RULE_REDRAW, LIBRARY, NATIVE, SYSTEM, GENERATED, ORIGINAL }

    public static final class Result {
        public final Drawable glyph;
        public final Source source;
        /** The rule applied, or null. */
        public final Rules.Rule rule;
        public final float scale;

        Result(Drawable glyph, Source source, Rules.Rule rule, float scale) {
            this.glyph = glyph;
            this.source = source;
            this.rule = rule;
            this.scale = scale;
        }
    }

    public static final String[] REDRAW_DIRS = {"/data/oplus/uxicons/", "/my_product/media/theme/uxicons/hdpi/"};
    private static final Object MISSING = new Object();
    /** Foreign layers and uploaded masks by source key; cleared when the config changes. */
    private static final ConcurrentHashMap<String, Object> cache = new ConcurrentHashMap<>();
    private static volatile Field roundIconRes;
    private static volatile boolean roundFieldBlocked;
    private static final ConcurrentHashMap<String, Integer> manifestRound = new ConcurrentHashMap<>();

    public static void clearCache() {
        cache.clear();
    }

    public static Result resolve(Context ctx, ComponentName cn, ActivityInfo info, Rules rules, Files files) {
        return resolve(ctx, cn, info, rules, files, null);
    }

    /**
     * As above, with the app's icon already loaded ([raw], for instance the one the launcher just loaded; a copy, as
     * stages may set its bounds): it isn't loaded again.
     */
    public static Result resolve(Context ctx, ComponentName cn, ActivityInfo info, Rules rules, Files files, Drawable preloaded) {
        String pkg = cn.getPackageName();
        String act = cn.getClassName();
        Rules.Rule rule = rules.find(pkg, act);
        float scale = rules.scale * (rule != null ? rule.scale : 1f);
        PackageManager pm = ctx.getPackageManager();
        Resources res = ctx.getResources();
        Drawable raw = preloaded;
        boolean rawLoaded = preloaded != null;
        if (rule != null) {
            Drawable d = null;
            Source src = null;
            switch (rule.kind) {
                case NONE:
                    return new Result(null, Source.ORIGINAL, rule, scale);
                case NATIVE:
                    raw = rawIcon(pm, info);
                    rawLoaded = true;
                    d = nativeMono(pm, info, raw);
                    src = Source.NATIVE;
                    break;
                case SYSTEM:
                    d = systemRedraw(res, pkg, act);
                    src = Source.SYSTEM;
                    break;
                case GENERATED:
                    raw = rawIcon(pm, info);
                    rawLoaded = true;
                    d = generated(res, raw, rule.mode != null ? rule.mode : rules.genMode);
                    src = Source.GENERATED;
                    break;
                case PKG:
                    d = cached(rule.sourceKey(), res, () -> foreignMono(pm, rule.pkg, rule.act));
                    src = Source.RULE_PKG;
                    break;
                case REDRAW:
                    d = systemRedraw(res, rule.pkg, null);
                    src = Source.RULE_REDRAW;
                    break;
                case FILE:
                    d = bitmap(res, files.load(rule.file));
                    src = Source.RULE_FILE;
                    break;
                default:
                    break;
            }
            if (d != null) return new Result(scaled(d, scale), src, rule, scale);
            if (rule.kind == Rules.Kind.PKG || rule.kind == Rules.Kind.REDRAW) {
                // The borrowed icon is gone (app removed, redraw set changed): use the copy the settings app saved
                // into an icon library when the rule was made.
                String id = rules.libraryFile(pkg, act);
                d = id == null ? null : bitmap(res, files.load(id));
                if (d != null) return new Result(scaled(d, scale), Source.LIBRARY, rule, scale);
            }
        }
        for (Rules.Stage stage : rules.chain) {
            Drawable d;
            switch (stage) {
                case LIBRARY: {
                    String id = rules.libraryFile(pkg, act);
                    d = id == null ? null : bitmap(res, files.load(id));
                    break;
                }
                case NATIVE:
                    // The same icon feeds the generated stage if the app has no monochrome layer: load it once.
                    if (!rawLoaded) {
                        raw = rawIcon(pm, info);
                        rawLoaded = true;
                    }
                    d = nativeMono(pm, info, raw);
                    break;
                case SYSTEM:
                    d = systemRedraw(res, pkg, act);
                    break;
                default:
                    if (!rawLoaded) {
                        raw = rawIcon(pm, info);
                        rawLoaded = true;
                    }
                    d = generated(res, raw, rules.genMode);
                    break;
            }
            if (d != null) return new Result(scaled(d, scale), sourceOf(stage), rule, scale);
        }
        return new Result(null, Source.ORIGINAL, rule, scale);
    }

    private static Source sourceOf(Rules.Stage s) {
        switch (s) {
            case LIBRARY: return Source.LIBRARY;
            case NATIVE: return Source.NATIVE;
            case SYSTEM: return Source.SYSTEM;
            default: return Source.GENERATED;
        }
    }

    /** Scales the glyph around its centre; &gt; 1 enlarges (negative inset). */
    private static Drawable scaled(Drawable d, float scale) {
        return scale == 1f ? d : new InsetDrawable(d, (1f - scale) / 2f);
    }

    private interface Loader {
        Drawable load() throws Exception;
    }

    /**
     * Loaded drawables by key, for icon packs, redraws and other apps' layers. Masks from files aren't kept here:
     * the {@link Files} loader caches them, bounded, on each side (a library can hold hundreds).
     */
    private static Drawable cached(String key, Resources res, Loader loader) {
        Object v = cache.get(key);
        if (v == null) {
            Drawable d = null;
            try {
                d = loader.load();
            } catch (Throwable ignored) {
            }
            Drawable.ConstantState cs = d == null ? null : d.getConstantState();
            v = cs != null ? cs : MISSING;
            cache.put(key, v);
        }
        return v == MISSING ? null : ((Drawable.ConstantState) v).newDrawable(res).mutate();
    }

    /** The app's own monochrome layer: from its icon, else from its roundIcon (e.g. Claude only has it there). */
    public static Drawable nativeMono(PackageManager pm, ActivityInfo info) {
        return nativeMono(pm, info, rawIcon(pm, info));
    }

    /** As above, with the app's icon already loaded ([raw], may be null). */
    private static Drawable nativeMono(PackageManager pm, ActivityInfo info, Drawable raw) {
        try {
            Drawable m = mono(raw);
            if (m == null) m = mono(roundIcon(pm, info));
            return m == null ? null : m.mutate();
        } catch (Throwable t) {
            return null;
        }
    }

    /** The icon exactly as declared by the app, bypassing the framework's ART+ processing. */
    public static Drawable rawIcon(PackageManager pm, ActivityInfo info) {
        try {
            int id = info.getIconResource();
            if (id == 0) return null;
            return pm.getResourcesForApplication(info.applicationInfo).getDrawable(id, null);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Drawable roundIcon(PackageManager pm, ActivityInfo info) throws Exception {
        ApplicationInfo ai = info.applicationInfo;
        if (info.icon != 0 && info.icon != ai.icon) return null;
        int round = roundIconRes(pm, ai);
        return round == 0 ? null : pm.getResourcesForApplication(ai).getDrawable(round, null);
    }

    /**
     * ApplicationInfo.roundIconRes is hidden: readable in the launcher, blocked for the settings app (target SDK 37),
     * which reads the attribute from the app's manifest instead.
     */
    @SuppressLint({"BlockedPrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi"})
    private static int roundIconRes(PackageManager pm, ApplicationInfo ai) {
        if (!roundFieldBlocked) {
            try {
                Field f = roundIconRes;
                if (f == null) {
                    f = ApplicationInfo.class.getDeclaredField("roundIconRes");
                    f.setAccessible(true);
                    roundIconRes = f;
                }
                return f.getInt(ai);
            } catch (Throwable t) {
                roundFieldBlocked = true;
            }
        }
        Integer cached = manifestRound.get(ai.packageName);
        if (cached != null) return cached;
        int id = 0;
        try (XmlResourceParser p = pm.getResourcesForApplication(ai).getAssets().openXmlResourceParser("AndroidManifest.xml")) {
            for (int ev = p.next(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
                if (ev != XmlPullParser.START_TAG || !"application".equals(p.getName())) continue;
                for (int i = 0; i < p.getAttributeCount(); i++) {
                    if (p.getAttributeNameResource(i) == android.R.attr.roundIcon) id = p.getAttributeResourceValue(i, 0);
                }
                break;
            }
        } catch (Throwable ignored) {
        }
        manifestRound.put(ai.packageName, id);
        return id;
    }

    /** The monochrome layer of an adaptive icon (Android 13 and later; before that there is none). */
    private static Drawable mono(Drawable d) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null;
        return d instanceof AdaptiveIconDrawable ? ((AdaptiveIconDrawable) d).getMonochrome() : null;
    }

    /** Another app's own monochrome layer (activity [act], or the package's launcher activity / app icon). */
    public static Drawable foreignMono(PackageManager pm, String pkg, String act) throws Exception {
        ActivityInfo info = null;
        if (act != null) {
            info = pm.getActivityInfo(new ComponentName(pkg, act), 0);
        } else {
            List<ResolveInfo> list = pm.queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg), 0);
            if (list != null && !list.isEmpty()) info = list.get(0).activityInfo;
        }
        if (info != null) return nativeMono(pm, info);
        ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
        return ai.icon == 0 ? null : mono(pm.getResourcesForApplication(ai).getDrawable(ai.icon, null));
    }

    private static Drawable generated(Resources res, Drawable raw, GenMode mode) {
        try {
            return bitmap(res, MonoGenerator.fromDrawable(raw, mode));
        } catch (Throwable t) {
            return null;
        }
    }

    /** System redraw from the uxicon dirs; same file names the framework uses for the monochrome theme. */
    public static Drawable systemRedraw(Resources res, String pkg, String act) {
        File f = systemRedrawFile(pkg, act);
        return f == null ? null : bitmap(res, BitmapFactory.decodeFile(f.getPath()));
    }

    public static File systemRedrawFile(String pkg, String act) {
        String[] names = act == null ? new String[]{"monochrome.png"}
                : "com.android.contacts".equals(pkg) && act.contains("Dialtacts")
                ? new String[]{act + "_monochrome.png", "dialer_monochrome.png", "monochrome.png"}
                : new String[]{act + "_monochrome.png", "monochrome.png"};
        for (String name : names) {
            for (String dir : REDRAW_DIRS) {
                File f = new File(dir + pkg, name);
                if (f.isFile()) return f;
            }
        }
        return null;
    }

    private static Drawable bitmap(Resources res, Bitmap b) {
        return b == null ? null : new BitmapDrawable(res, b);
    }
}
