// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.server

import java.io.File
import kotlin.system.exitProcess

/**
 * java -jar hometint-community.jar [--config community.properties] [command]
 *
 * Commands: serve (default); list; reports; hide <id>; show <id>; delete <id>. The others work on the data folder
 * directly; stop the server first so the two don't write the state at the same time.
 */
fun main(args: Array<String>) {
    var configFile: File? = null
    val rest = ArrayList<String>()
    var i = 0
    while (i < args.size) {
        if (args[i] == "--config" && i + 1 < args.size) configFile = File(args[++i]) else rest += args[i]
        i++
    }
    val config = ServerConfig.load(configFile)
    val store = Store(config.dataDir)
    when (rest.firstOrNull() ?: "serve") {
        "serve" -> {
            config.check()
            Server(config, store).start()
            println("HomeTint community server on ${config.bind}:${config.port}, public ${config.publicUrl}${if (config.mockGithub) " (mock GitHub)" else ""}")
        }
        "list" -> store.all().forEach { println("${it.id}  ${if (it.hidden) "hidden " else ""}@${it.owner}  ${it.name}  ${it.size} B") }
        "reports" -> store.reports().forEach { println("${it.library}  @${it.by}  ${it.reason}  ${it.note.replace('\n', ' ')}") }
        "hide", "show", "delete" -> {
            val id = rest.getOrNull(1) ?: fail("missing library id")
            val l = store.get(id) ?: fail("no library $id")
            when (rest[0]) {
                "hide" -> store.put(l.copy(hidden = true))
                "show" -> {
                    store.put(l.copy(hidden = false))
                    store.clearReports(id)
                }
                else -> store.remove(id)
            }
            println("${rest[0]}: $id")
        }
        else -> fail("unknown command ${rest[0]}")
    }
}

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(2)
}
