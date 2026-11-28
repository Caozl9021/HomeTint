// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.iconpack;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.xmlpull.v1.XmlPullParser;

/**
 * What an exported pack knows about itself: the values HomeTint wrote into its resources (by name, since each pack's
 * own resources are added after the template's), its launcher entry, and the way back to HomeTint.
 */
final class Pack {
    private Pack() {}

    static final String HOMETINT = "io.github.shiomimio.hometint";
    /** Opens HomeTint's icon pack page (an extra of HomeTint's settings activity). */
    private static final String EXTRA_OPEN = HOMETINT + ".extra.OPEN";

    /** One icon of the pack: its drawable and the app it is for (the name HomeTint wrote with it). */
    static final class Icon {
        final int drawable;
        final String name;

        Icon(int drawable, String name) {
            this.drawable = drawable;
            this.name = name;
        }
    }

    @SuppressLint("DiscouragedApi")
    static int id(Context ctx, String name, String type) {
        return ctx.getResources().getIdentifier(name, type, ctx.getPackageName());
    }

    static String string(Context ctx, String name) {
        int id = id(ctx, name, "string");
        return id == 0 ? "" : ctx.getString(id);
    }

    static boolean flag(Context ctx, String name, boolean fallback) {
        int id = id(ctx, name, "bool");
        return id == 0 ? fallback : ctx.getResources().getBoolean(id);
    }

    static int integer(Context ctx, String name) {
        int id = id(ctx, name, "integer");
        return id == 0 ? 0 : ctx.getResources().getInteger(id);
    }

    /** The pack's icons, one per drawable, in the order of its icon map (xml/appfilter). */
    static List<Icon> icons(Context ctx) {
        Map<String, String> byDrawable = new LinkedHashMap<>();
        int xml = id(ctx, "appfilter", "xml");
        if (xml != 0) {
            Resources res = ctx.getResources();
            try (XmlResourceParser p = res.getXml(xml)) {
                for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
                    if (ev != XmlPullParser.START_TAG || !"item".equals(p.getName())) continue;
                    String drawable = p.getAttributeValue(null, "drawable");
                    String name = p.getAttributeValue(null, "name");
                    if (drawable != null && !byDrawable.containsKey(drawable)) byDrawable.put(drawable, name == null ? "" : name);
                }
            } catch (Exception ignored) {
                // a broken map: no preview
            }
        }
        List<Icon> out = new ArrayList<>(byDrawable.size());
        for (Map.Entry<String, String> e : byDrawable.entrySet()) {
            int id = id(ctx, e.getKey(), "drawable");
            if (id != 0) out.add(new Icon(id, e.getValue()));
        }
        return out;
    }

    /** The launcher entry the pack switches itself ("&lt;package&gt;.Launcher"). */
    static ComponentName entry(Context ctx) {
        return new ComponentName(ctx, ctx.getPackageName() + ".Launcher");
    }

    /** Whether the launcher entry is on: as set at run time, else as the manifest declares it. */
    static boolean shown(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        ComponentName c = entry(ctx);
        int s = pm.getComponentEnabledSetting(c);
        if (s != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) return s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        try {
            return pm.getActivityInfo(c, PackageManager.MATCH_DISABLED_COMPONENTS).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static void setHidden(Context ctx, boolean hidden) {
        ctx.getPackageManager().setComponentEnabledSetting(entry(ctx),
                hidden ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED : PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP);
    }

    /**
     * HomeTint's icon pack page, if HomeTint is installed (null otherwise). Also when HomeTint is open already: without
     * CLEAR_TOP and SINGLE_TOP its task would only come to the front, and the extra would not reach it.
     */
    static Intent manage(Context ctx) {
        Intent open = new Intent(Intent.ACTION_MAIN).setClassName(HOMETINT, HOMETINT + ".app.ui.MainActivity")
                .putExtra(EXTRA_OPEN, "icon_packs")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return ctx.getPackageManager().resolveActivity(open, 0) != null ? open : null;
    }
}
