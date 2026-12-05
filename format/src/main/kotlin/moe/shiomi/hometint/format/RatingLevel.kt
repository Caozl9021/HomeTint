// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

/**
 * A library's ratings summed up in a few words, the same in the app and on the community's web pages: the share of
 * ratings recommending it picks the level, none under [MIN] ratings, and the two outer levels also need [MANY].
 * [key] names its text in the string files.
 */
enum class RatingLevel(val key: String) {
    /** At least 95 % recommend it, of at least [MANY]. */
    TOP("rating_level_top"),
    /** At least 80 %. */
    HIGH("rating_level_high"),
    /** At least 70 %. */
    MOSTLY("rating_level_mostly"),
    /** At least 40 %. */
    MIXED("rating_level_mixed"),
    /** At least 20 %. */
    MOSTLY_NOT("rating_level_mostly_not"),
    /** Under 20 %. */
    LOW("rating_level_low"),
    /** At most 5 %, of at least [MANY]. */
    BOTTOM("rating_level_bottom");

    companion object {
        const val MIN = 5
        const val MANY = 50

        /** The level for [up] ratings recommending a library and [down] not; null when there are too few. */
        fun of(up: Int, down: Int): RatingLevel? {
            if (up < 0 || down < 0) return null
            val n = up.toLong() + down
            if (n < MIN) return null
            // (Whole numbers: 100·up against the share of n, so no rounding moves a library across a line.)
            val pct = up * 100L
            return when {
                pct >= 95 * n && n >= MANY -> TOP
                pct >= 80 * n -> HIGH
                pct >= 70 * n -> MOSTLY
                pct >= 40 * n -> MIXED
                pct >= 20 * n -> MOSTLY_NOT
                pct <= 5 * n && n >= MANY -> BOTTOM
                else -> LOW
            }
        }
    }
}
