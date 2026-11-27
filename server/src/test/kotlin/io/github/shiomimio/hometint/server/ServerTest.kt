// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.server

import io.github.shiomimio.hometint.format.Json
import io.github.shiomimio.hometint.format.list
import io.github.shiomimio.hometint.format.obj
import io.github.shiomimio.hometint.format.str
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The server over real HTTP on this machine: mock GitHub sign-in, uploads (good and hostile), reports, deleting. */
class ServerTest {
    private lateinit var dir: File
    private lateinit var server: Server
    private lateinit var base: String
    private val http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()

    @Before
    fun start() {
        dir = Files.createTempDirectory("hometint-server").toFile()
        val port = ServerSocket(0).use { it.localPort }
        base = "http://127.0.0.1:$port/"
        val config = ServerConfig(port = port, dataDir = dir, publicUrl = base, mockGithub = true, admins = setOf("admin"), hideAfterReports = 2, uploadsPerDay = 50)
        config.check()
        server = Server(config, Store(dir))
        server.start()
    }

    @After
    fun stop() {
        server.stop()
        dir.deleteRecursively()
    }

    private fun send(method: String, path: String, body: ByteArray? = null, session: String? = null, type: String = "application/json"): HttpResponse<ByteArray> {
        val b = HttpRequest.newBuilder(URI(if (path.startsWith("http")) path else base + path.removePrefix("/")))
            .method(method, if (body == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofByteArray(body))
        if (body != null) b.header("Content-Type", type)
        if (session != null) b.header("Authorization", "Bearer $session")
        return http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray())
    }

    private fun json(r: HttpResponse<ByteArray>) = Json.obj(r.body()) ?: emptyMap()

    /** Signs in as [user] the way a person would: start in the app, open the page, confirm on (mock) GitHub, poll. */
    private fun signIn(user: String): String {
        val start = json(send("POST", "api/v1/login", ByteArray(0)))
        val request = start.str("request")
        val pending = send("POST", "api/v1/login/$request", ByteArray(0))
        assertEquals(202, pending.statusCode())
        val page = String(send("GET", start.str("url")).body())
        val authorize = Regex("href=\"([^\"]+)\"").find(page)!!.groupValues[1].replace("&amp;", "&")
        val q = Server.parseForm(authorize.substringAfter('?'))
        assertEquals(request, q["state"])
        val approve = send("GET", "mock/github/approve?" + Server.form("user" to user, "redirect_uri" to q["redirect_uri"]!!, "state" to request))
        assertEquals(302, approve.statusCode())
        val callback = send("GET", approve.headers().firstValue("Location").get())
        assertEquals(200, callback.statusCode())
        val done = json(send("POST", "api/v1/login/$request", ByteArray(0)))
        assertEquals(user, done.str("login"))
        // Handed over once only.
        assertEquals(410, send("POST", "api/v1/login/$request", ByteArray(0)).statusCode())
        return done.str("session")
    }

    private fun png(side: Int): ByteArray {
        val img = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
        for (y in side / 4 until side * 3 / 4) for (x in side / 4 until side * 3 / 4) img.setRGB(x, y, -1)
        return ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
    }

    private fun zip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }

    private fun library(name: String, license: String? = "CC BY 4.0", extra: Map<String, ByteArray> = emptyMap()): ByteArray {
        val info = linkedMapOf<String, Any?>("format" to 2, "name" to name).apply { if (license != null) put("license", license) }
        return zip(mapOf("hometint-library.json" to Json.write(info).toByteArray(), "com.a/icon.png" to png(64), "com.b/monochrome.png" to png(64)) + extra)
    }

    @Test
    fun publishBrowseReportDelete() {
        assertEquals(401, send("POST", "api/v1/libraries", library("X"), type = "application/zip").statusCode())
        val alice = signIn("alice")
        val zip = library("Sea Salt")
        val up = send("POST", "api/v1/libraries", zip, alice, "application/zip")
        assertEquals(201, up.statusCode())
        val lib = json(up).obj("library")!!
        assertEquals(1L, lib["color"])
        assertEquals(1L, lib["mono"])

        val catalog = json(send("GET", "api/v1/catalog"))
        val entry = catalog.list("libraries").single() as Map<*, *>
        assertEquals("Sea Salt", entry["name"])
        val file = send("GET", entry["url"] as String).body()
        assertEquals(sha(zip), sha(file))
        assertEquals(sha(zip), entry["sha256"])

        // Hostile uploads are refused with a reason.
        assertEquals("unsafe_paths", json(send("POST", "api/v1/libraries", library("Evil", extra = mapOf("../escape.png" to png(64))), alice, "application/zip")).str("error"))
        assertEquals("no_license", json(send("POST", "api/v1/libraries", library("NoLicense", license = null), alice, "application/zip")).str("error"))
        assertEquals("not_a_zip", json(send("POST", "api/v1/libraries", "hello".toByteArray(), alice, "application/zip")).str("error"))
        assertEquals("no_icons", json(send("POST", "api/v1/libraries", zip(mapOf("hometint-library.json" to "{\"format\":2,\"name\":\"E\",\"license\":\"x\"}".toByteArray())), alice, "application/zip")).str("error"))

        // Someone else's copy of the same zip.
        val bob = signIn("bob")
        assertEquals(409, send("POST", "api/v1/libraries", zip, bob, "application/zip").statusCode())
        assertEquals(403, send("DELETE", "api/v1/libraries/${lib.str("id")}", session = bob).statusCode())

        // Two different reporters hide it (hideAfterReports = 2); the same user twice counts once; owners can't.
        val reason = Json.write(mapOf("reason" to "copyright", "note" to "mine‮")).toByteArray()
        assertEquals(403, send("POST", "api/v1/libraries/${lib.str("id")}/report", reason, alice).statusCode())
        assertEquals(204, send("POST", "api/v1/libraries/${lib.str("id")}/report", reason, bob).statusCode())
        assertEquals(204, send("POST", "api/v1/libraries/${lib.str("id")}/report", reason, bob).statusCode())
        assertEquals(1, json(send("GET", "api/v1/catalog")).list("libraries").size)
        val carol = signIn("carol")
        assertEquals(204, send("POST", "api/v1/libraries/${lib.str("id")}/report", reason, carol).statusCode())
        assertTrue(json(send("GET", "api/v1/catalog")).list("libraries").isEmpty())

        // The owner still sees it, marked hidden, and can delete it.
        val mine = json(send("GET", "api/v1/me", session = alice)).list("libraries").single() as Map<*, *>
        assertEquals(true, mine["hidden"])
        assertEquals(204, send("DELETE", "api/v1/libraries/${lib.str("id")}", session = alice).statusCode())
        assertFalse(File(dir, "files/${sha(zip)}.zip").exists())
    }

    @Test
    fun updateKeepsTheId() {
        val alice = signIn("alice")
        val first = json(send("POST", "api/v1/libraries", library("Lib v1"), alice, "application/zip")).obj("library")!!
        val second = json(send("POST", "api/v1/libraries?replace=${first.str("id")}", library("Lib v2"), alice, "application/zip")).obj("library")!!
        assertEquals(first.str("id"), second.str("id"))
        assertEquals("Lib v2", second.str("name"))
        assertEquals(1, json(send("GET", "api/v1/catalog")).list("libraries").size)
        assertFalse(File(dir, "files/${first.str("sha256")}.zip").exists())
    }

    @Test
    fun filesAreOnlyContentNames() {
        assertEquals(404, send("GET", "files/state.json").statusCode())
        assertEquals(404, send("GET", "files/..%2Fstate.json").statusCode())
        assertEquals(404, send("GET", "files/" + "0".repeat(64) + ".zip").statusCode())
    }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}
