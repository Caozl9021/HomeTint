// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.server

import moe.shiomi.hometint.format.QrCode

/** A payment code kept as its text ([moe.shiomi.hometint.format.Support.Kind.QR]), drawn for the pages as an inline SVG. */
object QrSvg {
    /** The quiet zone around the symbol, in modules (ISO/IEC 18004: 4). */
    const val QUIET = 4

    /**
     * [text] as a QR Code at level L (the lowest: a payment code is kept and shown on screens, rarely damaged, and fewer,
     * larger modules scan more easily): an `<svg>` whose viewBox counts modules, quiet zone included, with the dark modules
     * one path (each row's runs merged) filled with `currentColor`, so the page's colours decide (the light ones are the
     * page's background: keep it light). [label] names it for screen readers. Null when no QR Code holds the text.
     */
    fun svg(text: String, label: String = ""): String? {
        val q = runCatching { QrCode.encode(text, QrCode.Ecl.L) }.getOrNull() ?: return null
        val n = q.size + 2 * QUIET
        val d = StringBuilder()
        for (y in 0 until q.size) {
            var x = 0
            while (x < q.size) {
                if (!q.dark(x, y)) {
                    x++
                    continue
                }
                val start = x
                while (x < q.size && q.dark(x, y)) x++
                d.append('M').append(start + QUIET).append(' ').append(y + QUIET).append('h').append(x - start).append("v1h-").append(x - start).append('z')
            }
        }
        val name = if (label.isEmpty()) "" else " aria-label=\"${Server.esc(label)}\""
        return """<svg xmlns="http://www.w3.org/2000/svg" class="qr" viewBox="0 0 $n $n" role="img"$name shape-rendering="crispEdges"><path fill="currentColor" d="$d"/></svg>"""
    }
}
