// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.core;

/** How a monochrome glyph is derived from a coloured icon. */
public enum GenMode {
    /** Whatever differs from the icon's plate colour; the silhouette when the icon has no plate. */
    AUTO("auto"),
    /** The icon's outline (alpha channel). */
    SILHOUETTE("alpha"),
    /** Dark parts become the glyph. */
    LUMA("luma"),
    /** Light parts become the glyph. */
    LUMA_INVERSE("luma_inverse");

    public final String id;

    GenMode(String id) {
        this.id = id;
    }

    public static GenMode of(String id) {
        if (id != null) {
            for (GenMode m : values()) if (m.id.equals(id)) return m;
        }
        return AUTO;
    }
}
