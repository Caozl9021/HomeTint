// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.core

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import java.lang.reflect.InvocationTargetException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Failures while drawing icons: one that may pass doesn't switch the framework's builder off for good, and an app's
 * drawable that throws halfway doesn't leave its state on the canvas the next icon is drawn on.
 */
class RenderFailuresTest {
    @Test
    fun onlyAMissingBuilderSwitchesItOffForGood() {
        assertTrue(IconRender.permanent(ClassNotFoundException("android.app.OplusUXIconLoaderImpl")))
        assertTrue(IconRender.permanent(NoSuchMethodException("buildAdaptiveIconDrawable")))
        assertTrue(IconRender.permanent(NoClassDefFoundError("x")))
        assertTrue(IconRender.permanent(InvocationTargetException(NoSuchMethodError("x"))))
        // (A failure inside the framework's own code, the framework still starting: tried again later.)
        assertFalse(IconRender.permanent(InvocationTargetException(NullPointerException())))
        assertFalse(IconRender.permanent(IllegalStateException("not ready")))
        assertFalse(IconRender.permanent(OutOfMemoryError()))
    }

    @Test
    fun retriesWaitLongerEachTime() {
        assertEquals(1_000L, IconRender.retryDelay(1))
        assertEquals(2_000L, IconRender.retryDelay(2))
        assertEquals(32_000L, IconRender.retryDelay(6))
        assertEquals(32_000L, IconRender.retryDelay(60))
    }

    /** An app's drawable that throws while it draws. */
    private class Throwing : Drawable() {
        override fun draw(canvas: Canvas) = throw IllegalStateException("broken drawable")
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    @Test
    fun aDrawableThatThrowsDoesNotGoBackToThePool() {
        val before = MonoGenerator.pooled()
        assertThrows(IllegalStateException::class.java) { MonoGenerator.fromDrawable(Throwing(), GenMode.AUTO) }
        // (Its working set may carry a save, a matrix or a clip the drawable left: not given to the next icon.)
        assertEquals(before, MonoGenerator.pooled())
    }
}
