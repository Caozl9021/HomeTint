// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.hook;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import java.util.concurrent.atomic.AtomicLong;
import io.github.shiomimio.hometint.core.IconRender;

/**
 * Colour icons from the libraries the user applied: the launcher's full-colour icon (drawer, search, recents, and the
 * home screen where an app has no Monet icon) is replaced in the cache entry the launcher just built. Drawn as the
 * library's author made it, at the size of the app's own icon, or cut to the system's icon shape (chosen per library).
 */
final class ColorLayer {
    private ColorLayer() {}

    private static final AtomicLong applied = new AtomicLong();

    static long applied() {
        return applied.get();
    }

    /** Never throws: called inside the launcher's icon-cache code. */
    static void apply(Context ctx, LauncherActivityInfo lai, Object bitmapInfo) {
        try {
            ComponentName cn = lai.getComponentName();
            LiveConfig.ColorIcon c = LiveConfig.colorFor(cn.getPackageName(), cn.getClassName());
            if (c == null) return;
            Bitmap color = LiveConfig.colorFile(c.file);
            Bitmap icon = (Bitmap) Ref.get(bitmapInfo, "icon");
            if (color == null || icon == null || icon.getWidth() != icon.getHeight()) return;
            Bitmap own = icon.getConfig() == Bitmap.Config.HARDWARE ? icon.copy(Bitmap.Config.ARGB_8888, false) : icon;
            Bitmap out = IconRender.renderColor(ctx, color, icon.getWidth(), c.shaped, contentOf(own));
            if (out == null) return;
            Ref.set(bitmapInfo, "icon", out);
            applied.incrementAndGet();
        } catch (Throwable t) {
            ModuleMain.log("colour icon failed for " + lai.getComponentName() + ": " + t);
        }
    }

    /** Where the app's own icon is painted in its bitmap (the launcher leaves room for faint shadows around it). */
    private static Rect contentOf(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int minX = w, minY = h, maxX = -1, maxY = -1;
        int step = Math.max(1, w / 96);
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                if ((b.getPixel(x, y) >>> 24) > 200) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX) return new Rect(0, 0, w, h);
        // A square around the centre of what is painted (icons are square; shadows only add below).
        int side = Math.max(maxX - minX, maxY - minY) + step;
        int cx = (minX + maxX) / 2, cy = (minY + maxY) / 2;
        return new Rect(cx - side / 2, cy - side / 2, cx - side / 2 + side, cy - side / 2 + side);
    }
}
