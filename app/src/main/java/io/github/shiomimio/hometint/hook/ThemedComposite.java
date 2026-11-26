// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.hook;

import android.graphics.Bitmap;
import java.util.WeakHashMap;
import io.github.shiomimio.hometint.core.IconRender;

/**
 * The themed drawable paints plate + glyph in draw(), but keeps the plain ART+ bitmap in mBitmap. ColorOS'
 * open/close animation (IconDrawableLoader) and other code read mBitmap directly, so they would show the old icon.
 * A pre-rendered themed bitmap goes into mBitmap; normal drawing is unchanged.
 */
final class ThemedComposite {
    private ThemedComposite() {}

    private static final class Entry {
        final int bg;
        final int fg;
        final Bitmap plate;
        final Bitmap bitmap;

        Entry(int bg, int fg, Bitmap plate, Bitmap bitmap) {
            this.bg = bg;
            this.fg = fg;
            this.plate = plate;
            this.bitmap = bitmap;
        }
    }

    /** Keyed by the mono mask, which is shared by all drawables of one cached icon. */
    private static final WeakHashMap<Bitmap, Entry> cache = new WeakHashMap<>();
    private static volatile boolean announced;
    /** Composites built on the UI thread and the time they took, logged once ~20 s after the first. */
    private static final java.util.concurrent.atomic.AtomicLong composeNanos = new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicInteger composed = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile boolean plateDumped;

    static void apply(Object themedDrawable) {
        Bitmap plate = (Bitmap) Ref.get(themedDrawable, "mBgBitmap");
        Bitmap mono = (Bitmap) Ref.get(themedDrawable, "mMonoIcon");
        if (plate == null || mono == null) return;
        plate = usePlate(themedDrawable, plate, mono);
        int bg = Ref.getInt(themedDrawable, "mColorBg", 0);
        int fg = Ref.getInt(themedDrawable, "mColorFg", 0);
        Bitmap composite;
        synchronized (cache) {
            Entry e = cache.get(mono);
            if (e != null && e.bg == bg && e.fg == fg && e.plate == plate) {
                composite = e.bitmap;
            } else {
                long t0 = System.nanoTime();
                composite = IconRender.compose(software(plate), software(mono), bg, fg);
                composeNanos.addAndGet(System.nanoTime() - t0);
                composed.incrementAndGet();
                cache.put(mono, new Entry(bg, fg, plate, composite));
            }
        }
        Ref.set(themedDrawable, "mBitmap", composite);
        if (!announced) {
            announced = true;
            ModuleMain.log("themed bitmaps active for animations");
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> ModuleMain.log(
                    "themed bitmaps: " + composed.get() + " built in " + composeNanos.get() / 1_000_000 + " ms"), 20_000);
        }
    }

    /**
     * Puts the ART+-shaped plate into the drawable and its BitmapInfo (constant states rebuild drawables from it).
     * Icons restored from app_icons.db get the launcher's own rounded-square plate in updateTitleAndIconLocked,
     * where the system-compiled launcher 17.5 inlines setMonoIcon, so the hook on it no longer sees that call.
     */
    private static Bitmap usePlate(Object themedDrawable, Bitmap plate, Bitmap mono) {
        Bitmap ours = MonoLayer.plate(mono.getWidth());
        if (LiveConfig.rules().debug && !plateDumped) {
            plateDumped = true;
            MonoLayer.dump(plate, "shape_used_before.png");
            MonoLayer.dump(ours, "shape_used_after.png");
        }
        if (ours == null || ours == plate) return plate;
        Ref.set(themedDrawable, "mBgBitmap", ours);
        Object info = Ref.get(themedDrawable, "mBitmapInfo");
        if (info != null) Ref.set(info, "mWhiteShadowLayer", ours);
        return ours;
    }

    /** Masks restored from app_icons.db are HARDWARE bitmaps, which a software Canvas cannot draw. */
    private static Bitmap software(Bitmap b) {
        return b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
    }
}
