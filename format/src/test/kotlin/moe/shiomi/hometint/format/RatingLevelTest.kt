// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Steam's words for a library's ratings: none with too few, the share picks the level, the count how strong it is. */
class RatingLevelTest {
    @Test
    fun tooFewHaveNone() {
        assertNull(RatingLevel.of(0, 0))
        assertNull(RatingLevel.of(4, 0))
        assertNull(RatingLevel.of(-1, 10))
        assertEquals(RatingLevel.POSITIVE, RatingLevel.of(5, 0))
    }

    @Test
    fun theShareDecides() {
        assertEquals(RatingLevel.POSITIVE, RatingLevel.of(8, 2))
        assertEquals(RatingLevel.MOSTLY_POSITIVE, RatingLevel.of(79, 21))
        assertEquals(RatingLevel.MOSTLY_POSITIVE, RatingLevel.of(7, 3))
        assertEquals(RatingLevel.MIXED, RatingLevel.of(69, 31))
        assertEquals(RatingLevel.MIXED, RatingLevel.of(2, 3))
        assertEquals(RatingLevel.MOSTLY_NEGATIVE, RatingLevel.of(39, 61))
        assertEquals(RatingLevel.MOSTLY_NEGATIVE, RatingLevel.of(1, 4))
        assertEquals(RatingLevel.VERY_NEGATIVE, RatingLevel.of(19, 81))
        assertEquals(RatingLevel.NEGATIVE, RatingLevel.of(0, 5))
    }

    @Test
    fun theCountDecidesHowStrong() {
        assertEquals(RatingLevel.POSITIVE, RatingLevel.of(49, 0))
        assertEquals(RatingLevel.VERY_POSITIVE, RatingLevel.of(50, 0))
        assertEquals(RatingLevel.VERY_POSITIVE, RatingLevel.of(499, 0))
        assertEquals(RatingLevel.OVERWHELMINGLY_POSITIVE, RatingLevel.of(500, 0))
        assertEquals(RatingLevel.OVERWHELMINGLY_POSITIVE, RatingLevel.of(475, 25))
        assertEquals(RatingLevel.VERY_POSITIVE, RatingLevel.of(474, 26))
        assertEquals(RatingLevel.NEGATIVE, RatingLevel.of(0, 49))
        assertEquals(RatingLevel.VERY_NEGATIVE, RatingLevel.of(0, 50))
        assertEquals(RatingLevel.VERY_NEGATIVE, RatingLevel.of(99, 400))
        assertEquals(RatingLevel.OVERWHELMINGLY_NEGATIVE, RatingLevel.of(99, 401))
        assertEquals(RatingLevel.MOSTLY_NEGATIVE, RatingLevel.of(100, 400))
    }

    @Test
    fun fourRecommendFourDoNotOneIsMixed() {
        assertEquals(4, RatingLevel.entries.count { it.positive })
        assertEquals(4, RatingLevel.entries.count { it.negative })
        assertEquals(listOf(RatingLevel.MIXED), RatingLevel.entries.filter { !it.positive && !it.negative })
        assertEquals(true, RatingLevel.of(7, 3)?.positive)
        assertEquals(true, RatingLevel.of(3, 7)?.negative)
    }

    @Test
    fun largeCountsDoNotOverflow() {
        assertEquals(RatingLevel.OVERWHELMINGLY_POSITIVE, RatingLevel.of(Int.MAX_VALUE, 0))
        assertEquals(RatingLevel.MIXED, RatingLevel.of(Int.MAX_VALUE, Int.MAX_VALUE))
        assertEquals(RatingLevel.OVERWHELMINGLY_NEGATIVE, RatingLevel.of(0, Int.MAX_VALUE))
    }
}
