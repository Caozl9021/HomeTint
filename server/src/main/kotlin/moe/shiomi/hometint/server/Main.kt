// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.server

import java.io.File
import kotlin.system.exitProcess

/**
 * java -jar hometint-community.jar [--config community.properties] [command]
 *
 * Commands: serve (default); list; reports; hide <id>; show <id> (a take-down reversed with it);
 * takedown <id> <rule> [note]: takes library <id> down as an admin does, a decision its uploader is told of and may appeal
 * (rule: copyright, inappropriate, broken or other; "other" needs a note, which may be several words). None of them
 * deletes a library: only its uploader does;
 * add <zip> <user name> <user number> [--private] [--replace <id>]: publishes a library as that account (checked as an
 * upload is; a negative number makes a local account no GitHub user has, e.g. for test libraries), or a new version of
 * that account's library <id>;
 * profile <user number> <user name> [--name <name>] [--page <label>=<https url>] [--address <label>=<address>]
 * [--code <label>=<png file>] [--qr <label>=<payment code text>]: sets that account's shown name and ways to be supported
 * (checked as the API checks them).
 * The others work on the data folder directly; stop the server first so the two don't write the state at the same time.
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
    // (The operator's commands write the state the running server would overwrite: only while it is stopped.)
    if ((rest.firstOrNull() ?: "serve") !in setOf("serve", "list", "reports", "delete") && runCatching {
            java.net.ServerSocket(config.port, 1, java.net.InetAddress.getByName(config.bind)).close() }.isFailure)
        fail("the server is running on port ${config.port}: stop it first (systemctl stop hometint-community)")
    when (rest.firstOrNull() ?: "serve") {
        "serve" -> {
            config.check()
            val server = Server(config, store)
            server.start()
            // (Stopped by the system (systemctl stop, a restart): what is held in memory for a moment is saved first.)
            Runtime.getRuntime().addShutdownHook(Thread({ server.stop() }, "stop"))
            println("HomeTint community server on ${config.bind}:${config.port}, public ${config.publicUrl}${if (config.mockGithub) " (mock GitHub)" else ""}")
        }
        "list" -> store.all().forEach { println("${it.id}  ${if (it.hidden) "hidden " else ""}@${it.owner}  ${it.name}  ${it.size} B") }
        "reports" -> store.reports().forEach { println("${it.library}  @${it.by}  ${it.reason}  ${it.note.replace('\n', ' ')}") }
        "hide", "show", "takedown", "delete" -> println(
            try {
                moderate(store, rest)
            } catch (e: IllegalArgumentException) {
                fail(e.message ?: "bad arguments")
            } catch (e: Rejected) {
                fail("refused: ${e.code}")
            },
        )
        "add" -> {
            val zip = File(rest.getOrNull(1) ?: fail("missing zip"))
            val login = rest.getOrNull(2)?.takeIf { LOGIN.matches(it) } ?: fail("missing or bad user name")
            val userId = rest.getOrNull(3)?.toLongOrNull()?.takeIf { it != 0L } ?: fail("missing user number")
            val bytes = zip.readBytes()
            val sha = Server.sha256(bytes)
            store.bySha(sha)?.let { fail("already there: ${it.id}") }
            val replace = rest.indexOf("--replace").takeIf { it >= 0 }?.let { k ->
                val id = rest.getOrNull(k + 1) ?: fail("missing library id")
                store.get(id)?.takeIf { it.ownerId == userId } ?: fail("no library $id of user $userId")
            }
            val tmp = File.createTempFile("add", ".zip", store.files)
            try {
                tmp.writeBytes(bytes)
                val l = try {
                    publish(store, config, tmp, sha, bytes.size.toLong(), login, userId, replace, "--private" in rest)
                } catch (e: Rejected) {
                    fail("refused: ${e.code}")
                }
                println("${if (replace != null) "updated" else "added"}: ${l.id}  @${l.owner}  ${l.name}  ${l.version}")
            } finally {
                tmp.delete()
            }
        }
        "profile" -> {
            val userId = rest.getOrNull(1)?.toLongOrNull()?.takeIf { it != 0L } ?: fail("missing user number")
            val login = rest.getOrNull(2)?.takeIf { LOGIN.matches(it) } ?: fail("missing or bad user name")
            var name = store.profile(userId)?.name.orEmpty()
            val support = ArrayList<SupportEntry>()
            var j = 3
            while (j < rest.size) {
                val opt = rest[j]
                val value = rest.getOrNull(j + 1) ?: fail("missing value for $opt")
                j += 2
                if (opt == "--name") {
                    name = moe.shiomi.hometint.format.Safe.text(value, Server.NAME_MAX)
                    continue
                }
                val label = moe.shiomi.hometint.format.Support.label(value.substringBefore('=')).ifEmpty { fail("missing label in $value") }
                val v = value.substringAfter('=', "")
                support += when (opt) {
                    "--page" -> SupportEntry("page", label, moe.shiomi.hometint.format.Safe.https(v) ?: fail("not an https page: $v"))
                    "--address" -> SupportEntry("address", label, moe.shiomi.hometint.format.Support.address(v) ?: fail("bad address: $v"))
                    "--qr" -> SupportEntry("qr", label, moe.shiomi.hometint.format.Support.qr(v) ?: fail("not a payment code's text: $v"))
                    "--code" -> {
                        val png = Pictures.redraw(File(v).readBytes(), Pictures.CODE_SIDE) ?: fail("not a PNG of 64..${Pictures.CODE_SIDE} px: $v")
                        val id = Server.sha256(png)
                        val f = File(store.files, "code-$id.png")
                        if (!f.isFile) {
                            val t = File.createTempFile("code", ".tmp", store.files)
                            t.writeBytes(png)
                            store.keep(t, f.name)
                        }
                        SupportEntry("code", label, id)
                    }
                    else -> fail("unknown option $opt")
                }
            }
            val p = store.profile(userId) ?: Profile(userId, login)
            store.putProfile(p.copy(login = login, name = name, support = support))
            println("profile: $userId @$login ${name.ifEmpty { "(no name)" }}, ${support.size} ways to support")
        }
        else -> fail("unknown command ${rest[0]}")
    }
}

/**
 * The operator's moderation commands ([args]: the command and its arguments) on [store], the server stopped: hide <id>,
 * show <id>, takedown <id> <rule> [note]. What was done, in a line; refused: [IllegalArgumentException] (saying why) or
 * [Rejected]. Each is noted in the admins' log (/admin) as by user number 0, the operator.
 */
internal fun moderate(store: Store, args: List<String>): String {
    val command = args.firstOrNull().orEmpty()
    // (Moderation hides, it never deletes: what an admin may not do, the operator's command line doesn't either.)
    require(command != "delete") { "there is no delete: takedown <id> <rule> [note] takes a library down (its uploader may appeal; show puts it back)" }
    require(command in setOf("hide", "show", "takedown")) { "unknown command $command" }
    val id = args.getOrNull(1) ?: throw IllegalArgumentException("missing library id")
    val l = store.get(id) ?: throw IllegalArgumentException("no library $id")
    when (command) {
        "hide" -> store.put(l.copy(hidden = true))
        "show" -> {
            // (Shown again for good: a decision that took it down is reversed with it.)
            store.libraryBan(id)?.let { ban -> store.changeDecision(ban.id) { it.copy(status = "overturned", answeredAt = System.currentTimeMillis()) } }
            store.put(l.copy(hidden = false))
            // (Its reporters overruled on this content: reporting it again doesn't hide it again.)
            store.dismissReports(id, l.sha256)
        }
        else -> {
            val rule = args.getOrNull(2) ?: throw IllegalArgumentException("missing rule: ${Server.REASONS.joinToString()}")
            require(rule in Server.REASONS) { "unknown rule $rule: ${Server.REASONS.joinToString()}" }
            val note = args.drop(3).joinToString(" ")
            require(rule != "other" || note.isNotBlank()) { "the rule other needs a note" }
            if (store.libraryBan(id) != null) throw IllegalArgumentException("already taken down: $id")
            Server.takeDown(store, id, rule, note)
        }
    }
    store.audit(AdminAction(System.currentTimeMillis(), OPERATOR, "library:" + if (command == "takedown") "ban" else command, id))
    return "$command: $id"
}

/** Who the operator's commands are by, in the admins' log (no GitHub user has number 0). */
private const val OPERATOR = 0L

private val LOGIN = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?")

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(2)
}
