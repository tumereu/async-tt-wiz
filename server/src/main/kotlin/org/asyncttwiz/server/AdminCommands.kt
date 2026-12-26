package org.asyncttwiz.server

import java.io.PrintStream
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.asyncttwiz.server.game.GameHub

/** A rewind the admin asks for ([AdminClient]), as it crosses the socket. */
private class AdminRequest(val play: String, val to: String?, val reason: String, val dryRun: Boolean, val forceFinished: Boolean) {
    fun encode() = buildJsonObject { put("play", play); put("to", to); put("reason", reason); put("dryRun", dryRun); put("forceFinished", forceFinished) }.toString()

    companion object {
        fun decode(text: String): AdminRequest = Json.parseToJsonElement(text).jsonObject.let { o ->
            AdminRequest(o.text("play")!!, o.text("to"), o.text("reason")!!, o.flag("dryRun"), o.flag("forceFinished"))
        }
        private fun JsonObject.flag(name: String) = getValue(name).jsonPrimitive.boolean
    }
}

/** The server's answer to an [AdminRequest]: why it was [refused] (null: it was done), and what it did, would do or lists. */
private class AdminReply(val refused: String?, val report: List<String> = emptyList()) {
    fun encode() = buildJsonObject { put("refused", refused); putJsonArray("report") { report.forEach { add(it) } } }.toString()

    companion object {
        fun decode(text: String): AdminReply = Json.parseToJsonElement(text).jsonObject.let { o ->
            AdminReply(o.text("refused"), o.getValue("report").jsonArray.map { it.jsonPrimitive.content })
        }
    }
}

private fun JsonObject.text(name: String): String? = getValue(name).jsonPrimitive.contentOrNull

/** The longest message either way. */
private const val MAX_BYTES = 1024 * 1024

/** The whole message the other end sends before it closes its side. */
private fun SocketChannel.readMessage(): String {
    val bytes = java.io.ByteArrayOutputStream()
    val buffer = ByteBuffer.allocate(8192)
    while (read(buffer) >= 0) {
        bytes.write(buffer.array(), 0, buffer.position())
        require(bytes.size() <= MAX_BYTES) { "message too long" }
        buffer.clear()
    }
    return bytes.toString(Charsets.UTF_8)
}

private fun SocketChannel.writeMessage(text: String) {
    val buffer = ByteBuffer.wrap(text.toByteArray())
    while (buffer.hasRemaining()) write(buffer)
    shutdownOutput()
}

/**
 * SYS-215 (owner, 2026-12-25): the running server's side of the admin's commands: a socket file at [path] that only the server's own user may open,
 * reached by a command run on the host (`docker exec … ServiceCommand rewind`), never by a port. The running server makes the change itself: it is the
 * database's only writer and holds the games' states and the players' connections. A server that can't open the file runs without it, and says so.
 */
class AdminCommands(private val path: Path, private val games: GameHub) : AutoCloseable {
    private val log = org.slf4j.LoggerFactory.getLogger(AdminCommands::class.java)
    private var listener: ServerSocketChannel? = null

    @Synchronized fun start() {
        val channel = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
        try {
            // A server that was killed leaves its socket file behind; anything else there isn't ours to delete
            if (Files.exists(path) && !Files.isRegularFile(path) && !Files.isDirectory(path)) Files.delete(path)
            channel.bind(UnixDomainSocketAddress.of(path))
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
        } catch (failure: Exception) {
            channel.close()
            log.error("Admin commands unavailable: the socket {} can't be opened: {}", path, failure.toString())
            return
        }
        listener = channel
        Thread({ accept(channel) }, "admin-commands").apply { isDaemon = true }.start()
        log.info("Admin commands at {}", path)
    }

    private fun accept(channel: ServerSocketChannel) {
        while (channel.isOpen) {
            val client = try { channel.accept() } catch (failure: java.io.IOException) {
                if (channel.isOpen) log.error("Admin commands stopped: {}", failure.toString())
                return
            }
            // One thread each: a client that never finishes its message holds nobody else up
            Thread({ client.use(::answer) }, "admin-command").apply { isDaemon = true }.start()
        }
    }

    private fun answer(client: SocketChannel) {
        try {
            val reply = try {
                val request = AdminRequest.decode(client.readMessage())
                games.adminRewind(request.play, request.to, request.reason, request.dryRun, request.forceFinished).let { AdminReply(it.refused, it.report) }
            } catch (failure: Exception) {
                log.error("Admin command failed", failure)
                AdminReply("the server failed (${failure.javaClass.simpleName}): read its log before trying again")
            }
            client.writeMessage(reply.encode())
        } catch (failure: java.io.IOException) {
            log.error("Admin command's answer not delivered: {}", failure.toString())
        }
    }

    @Synchronized override fun close() {
        listener?.close() ?: return
        listener = null
        Files.deleteIfExists(path)
    }
}

/** SYS-215: the admin's side of [AdminCommands]: reads the command line, asks the running server and prints its answer. */
object AdminClient {
    private const val USAGE = "Usage: server rewind --play <play id> --to <event id> --reason \"<why>\" [--dry-run] [--force-finished]\n" +
        "Takes a running match back to just after an event of its current line. --dry-run only says what it would do; without --to it lists the last events."

    /** Runs `rewind` with [args] on the server behind [socket]: 0 done, 1 refused, 2 wrong usage or no server. */
    fun rewind(args: List<String>, socket: Path?, out: PrintStream, err: PrintStream): Int {
        val request = parse(args) ?: run { err.println(USAGE); return 2 }
        if (socket == null) { err.println("ADMIN_SOCKET isn't set: the server takes no admin commands"); return 2 }
        val reply = try {
            SocketChannel.open(UnixDomainSocketAddress.of(socket)).use { channel ->
                channel.writeMessage(request.encode())
                AdminReply.decode(channel.readMessage())
            }
        } catch (failure: Exception) {
            err.println("No answer from the server at $socket (${failure.message}). If it had begun, its log says whether the rewind was done.")
            return 2
        }
        reply.report.forEach(out::println)
        reply.refused?.let { err.println("Refused: $it"); return 1 }
        if (request.dryRun) out.println("Dry run: nothing changed") else out.println("Done")
        return 0
    }

    private fun parse(args: List<String>): AdminRequest? {
        val values = mutableMapOf<String, String>()
        val flags = mutableSetOf<String>()
        var i = 0
        while (i < args.size) when (val arg = args[i++]) {
            "--play", "--to", "--reason" -> if (values.put(arg, args.getOrNull(i++) ?: return null) != null) return null
            "--dry-run", "--force-finished" -> flags += arg
            else -> return null
        }
        val dryRun = "--dry-run" in flags
        if (values["--to"] == null && !dryRun) return null
        return AdminRequest(values["--play"] ?: return null, values["--to"], values["--reason"]?.takeIf(String::isNotBlank) ?: return null,
            dryRun, "--force-finished" in flags)
    }
}
