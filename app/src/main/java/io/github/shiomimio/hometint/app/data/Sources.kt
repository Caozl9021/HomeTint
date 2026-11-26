// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app.data

import android.content.Context
import androidx.annotation.WorkerThread
import java.util.concurrent.ConcurrentHashMap
import io.github.shiomimio.hometint.core.Resolver
import io.github.shiomimio.hometint.core.Rules

/** Which source the resolver will pick for an app, without rendering anything (for lists and filters). */
object Sources {
    /** Whether an app version has its own monochrome layer / an icon at all: loading its resources is the slow part. */
    private val native = ConcurrentHashMap<String, Boolean>()
    private val raw = ConcurrentHashMap<String, Boolean>()

    private fun key(entry: AppEntry) = entry.activityTarget + "@" + entry.info.applicationInfo.sourceDir

    @WorkerThread
    fun hasNative(ctx: Context, entry: AppEntry): Boolean =
        native.getOrPut(key(entry)) { Resolver.nativeMono(ctx.packageManager, entry.info) != null }

    @WorkerThread
    private fun hasRaw(ctx: Context, entry: AppEntry): Boolean =
        raw.getOrPut(key(entry)) { Resolver.rawIcon(ctx.packageManager, entry.info) != null }

    @WorkerThread
    fun of(ctx: Context, entry: AppEntry, rules: Rules): Resolver.Source {
        val pkg = entry.pkg
        val act = entry.component.className
        rules.find(pkg, act)?.let { r ->
            when (r.kind) {
                Rules.Kind.NONE -> return Resolver.Source.ORIGINAL
                Rules.Kind.NATIVE -> if (hasNative(ctx, entry)) return Resolver.Source.NATIVE
                Rules.Kind.SYSTEM -> if (Resolver.systemRedrawFile(pkg, act) != null) return Resolver.Source.SYSTEM
                Rules.Kind.GENERATED -> if (hasRaw(ctx, entry)) return Resolver.Source.GENERATED
                Rules.Kind.PKG -> return Resolver.Source.RULE_PKG
                Rules.Kind.REDRAW -> if (Resolver.systemRedrawFile(r.pkg, null) != null) return Resolver.Source.RULE_REDRAW
                Rules.Kind.FILE -> return Resolver.Source.RULE_FILE
                else -> Unit
            }
        }
        for (stage in rules.chain) {
            when (stage) {
                Rules.Stage.LIBRARY -> if (rules.libraryFile(pkg, act) != null) return Resolver.Source.LIBRARY
                Rules.Stage.NATIVE -> if (hasNative(ctx, entry)) return Resolver.Source.NATIVE
                Rules.Stage.SYSTEM -> if (Resolver.systemRedrawFile(pkg, act) != null) return Resolver.Source.SYSTEM
                else -> if (hasRaw(ctx, entry)) return Resolver.Source.GENERATED
            }
        }
        return Resolver.Source.ORIGINAL
    }

    /** What the stage order alone gives (the app's rule ignored). */
    @WorkerThread
    fun auto(ctx: Context, entry: AppEntry, rules: Rules): Resolver.Source {
        val without = Rules.parse("", "", rules.chain.joinToString(",") { it.id }, rules.scale, rules.genMode.id, false, 0)
        return of(ctx, entry, withLibrary(without, rules))
    }

    private fun withLibrary(base: Rules, full: Rules): Rules = Rules.parse(
        "", full.library.entries.joinToString("\n") { "${it.key}=${it.value}" },
        base.chain.joinToString(",") { it.id }, base.scale, base.genMode.id, false, 0,
    )
}
