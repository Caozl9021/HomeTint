// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * About's contributor grid: as many 48 dp cells as fit at least 8 dp apart (m3 Accessibility › Target spacing), the
 * first starting and the last ending on the edges, the rest evenly between.
 */
class ContributorGridTest {
    // (Pixels at density 3.5: a 48 dp cell is 168 px, 8 dp 28 px.)
    private val cell = 168
    private val gap = 28

    @Test
    fun mostColumnsWithTheGapStillKept() {
        // A 360 dp phone: the card's inside (1076 px) holds five, not six (six would leave 13 px between the targets).
        assertEquals(5, gridColumns(1076, cell, gap))
        // Exactly three with 8 dp between them; one pixel less, two.
        assertEquals(3, gridColumns(3 * cell + 2 * gap, cell, gap))
        assertEquals(2, gridColumns(3 * cell + 2 * gap - 1, cell, gap))
        // Narrower than one cell: still one column.
        assertEquals(1, gridColumns(100, cell, gap))
    }

    @Test
    fun firstAndLastOnTheEdgesTheRestEvenly() {
        val width = 1076
        val columns = gridColumns(width, cell, gap)
        val starts = (0 until columns).map { gridCellStart(it, columns, width, cell) }
        assertEquals(0, starts.first())
        assertEquals(width - cell, starts.last())
        val gaps = starts.zipWithNext { a, b -> b - a - cell }
        assertTrue(gaps.toString(), gaps.all { it >= gap })
        assertTrue(gaps.toString(), gaps.max() - gaps.min() <= 1)
        assertEquals(0, gridCellStart(0, 1, width, cell))
    }
}
