// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a picked picture becomes a profile picture the server takes: decoded small, its middle square, at most 512 px. */
class AvatarPictureTest {
    @Test
    fun decodedAtAReducedSize() {
        // A 12 MP photo: a quarter of each side, still more than 512 px on its shorter side.
        assertEquals(4, AvatarPicture.sampleSize(4000, 3000))
        assertEquals(4, AvatarPicture.sampleSize(3000, 4000))
        // A phone screenshot: its width counts.
        assertEquals(2, AvatarPicture.sampleSize(1080, 2400))
        // Small pictures as they are.
        assertEquals(1, AvatarPicture.sampleSize(1023, 1023))
        assertEquals(1, AvatarPicture.sampleSize(300, 300))
        assertEquals(1, AvatarPicture.sampleSize(1, 1))
        for ((w, h) in listOf(4000 to 3000, 1080 to 2400, 20000 to 600, 513 to 9000, 64 to 64)) {
            val s = AvatarPicture.sampleSize(w, h)
            assertTrue("$w x $h", minOf(w, h) / s >= minOf(minOf(w, h), AvatarPicture.SIDE))
            assertTrue("$w x $h", minOf(w, h) / (s * 2) < AvatarPicture.SIDE)
        }
    }

    @Test
    fun middleSquare() {
        assertEquals(Triple(50, 0, 300), AvatarPicture.middleSquare(400, 300))
        assertEquals(Triple(0, 350, 1080), AvatarPicture.middleSquare(1080, 1780))
        assertEquals(Triple(0, 0, 512), AvatarPicture.middleSquare(512, 512))
        // (An odd difference: the extra pixel goes to the far side.)
        assertEquals(Triple(0, 0, 100), AvatarPicture.middleSquare(100, 101))
    }

    @Test
    fun sidesSent() {
        assertEquals(512, AvatarPicture.sideFor(1000))
        assertEquals(300, AvatarPicture.sideFor(300))
        assertEquals(384, AvatarPicture.sideFor(1000, 384))
        // Within what the server takes (64..512 px, at most 1 MB), larger sides first.
        assertTrue(AvatarPicture.SIDES.all { it in AvatarPicture.MIN_SIDE..512 })
        assertEquals(AvatarPicture.SIDES.sortedDescending(), AvatarPicture.SIDES.toList())
        assertEquals(1 shl 20, AvatarPicture.MAX_BYTES)
    }
}
