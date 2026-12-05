// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The words for a library's ratings: none with too few, the outer two only with many, lines drawn exactly. */
class RatingLevelTest {
    @Test
    fun tooFewHaveNone() {
        assertNull(RatingLevel.of(0, 0))
        assertNull(RatingLevel.of(4, 0))
        assertNull(RatingLevel.of(-1, 10))
        assertEquals(RatingLevel.HIGH, RatingLevel.of(5, 0))
    }

    @Test
    fun theShareDecides() {
        assertEquals(RatingLevel.HIGH, RatingLevel.of(8, 2))
        assertEquals(RatingLevel.MOSTLY, RatingLevel.of(79, 21))
        assertEquals(RatingLevel.MOSTLY, RatingLevel.of(7, 3))
        assertEquals(RatingLevel.MIXED, RatingLevel.of(69, 31))
        assertEquals(RatingLevel.MIXED, RatingLevel.of(2, 3))
        assertEquals(RatingLevel.MOSTLY_NOT, RatingLevel.of(39, 61))
        assertEquals(RatingLevel.MOSTLY_NOT, RatingLevel.of(1, 4))
        assertEquals(RatingLevel.LOW, RatingLevel.of(19, 81))
        assertEquals(RatingLevel.LOW, RatingLevel.of(0, 5))
    }

    @Test
    fun theOuterLevelsNeedMany() {
        assertEquals(RatingLevel.HIGH, RatingLevel.of(49, 0))
        assertEquals(RatingLevel.TOP, RatingLevel.of(50, 0))
        assertEquals(RatingLevel.TOP, RatingLevel.of(95, 5))
        assertEquals(RatingLevel.HIGH, RatingLevel.of(94, 6))
        assertEquals(RatingLevel.LOW, RatingLevel.of(0, 49))
        assertEquals(RatingLevel.BOTTOM, RatingLevel.of(0, 50))
        assertEquals(RatingLevel.BOTTOM, RatingLevel.of(5, 95))
        assertEquals(RatingLevel.LOW, RatingLevel.of(6, 94))
    }

    @Test
    fun largeCountsDoNotOverflow() {
        assertEquals(RatingLevel.TOP, RatingLevel.of(Int.MAX_VALUE, 0))
        assertEquals(RatingLevel.MIXED, RatingLevel.of(Int.MAX_VALUE, Int.MAX_VALUE))
    }
}
