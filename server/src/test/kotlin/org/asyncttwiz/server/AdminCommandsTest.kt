package org.asyncttwiz.server

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.asyncttwiz.server.database.FoundationMigrations
import org.asyncttwiz.server.database.FreshDatabase
import org.asyncttwiz.server.game.GameHub
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** SYS-215 (owner, 2026-12-25): the admin's command and the running server's socket file it goes through. */
class AdminCommandsTest {
    private class Ran(val code: Int, val out: String, val err: String)

    private fun rewind(socket: Path?, vararg args: String): Ran {
        val out = ByteArrayOutputStream(); val err = ByteArrayOutputStream()
        val code = AdminClient.rewind(args.toList(), socket, PrintStream(out), PrintStream(err))
        return Ran(code, out.toString(), err.toString())
    }

    // A directory with a short name: a socket's path is at most about 100 characters
    private fun <T> withSocket(test: (Path) -> T): T {
        val dir = Files.createTempDirectory(Path.of("/tmp"), "atw-admin")
        return try { test(dir.resolve("s")) } finally { dir.toFile().deleteRecursively() }
    }

    // SYS-215: only the server's own user may open the socket; a leftover of a killed server is replaced; the answer comes back with its exit code;
    // nonsense from one client leaves the next one served; closed, the file is gone
    @Test fun `the command reaches the running server through its own socket file`() = withSocket { socket ->
        FreshDatabase().start().use { db ->
            FoundationMigrations.migrate(db.settings)
            ServiceRuntime(db.settings).use { runtime ->
                runtime.start(); val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
                while (!runtime.ready()) { assertTrue(System.nanoTime() < end); Thread.sleep(20) }
                ServerSocketChannel.open(StandardProtocolFamily.UNIX).use { it.bind(UnixDomainSocketAddress.of(socket)) }
                assertTrue(Files.exists(socket), "the leftover")
                GameHub(runtime).use { games ->
                    AdminCommands(socket, games).use { admin ->
                        admin.start()
                        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(socket)))
                        val play = UUID.randomUUID().toString()
                        val refused = rewind(socket, "--play", play, "--to", UUID.randomUUID().toString(), "--reason", "why")
                        assertEquals(1, refused.code)
                        assertEquals("Refused: there is no play $play", refused.err.trim())
                        SocketChannel.open(UnixDomainSocketAddress.of(socket)).use { it.write(ByteBuffer.wrap("nonsense".toByteArray())) }
                        assertEquals(1, rewind(socket, "--play", play, "--reason", "why", "--dry-run").code)
                    }
                }
                assertFalse(Files.exists(socket))
            }
        }
    }

    // SYS-215: a command line that makes no sense, or no server to ask, does nothing and says so
    @Test fun `wrong usage and an unreachable server are told apart from a refusal`() = withSocket { socket ->
        for (args in listOf(listOf(), listOf("--play", "p"), listOf("--play", "p", "--reason", "r"), listOf("--play", "p", "--to", "e"),
            listOf("--play", "p", "--to", "e", "--reason", " "), listOf("--play", "p", "--to", "e", "--reason", "r", "--now"),
            listOf("--play", "p", "--play", "q", "--to", "e", "--reason", "r"), listOf("--reason", "r", "--to", "e", "--play"))) {
            val ran = rewind(socket, *args.toTypedArray())
            assertEquals(2, ran.code, "$args")
            assertTrue("Usage" in ran.err, "$args")
        }
        val good = arrayOf("--play", "p", "--to", "e", "--reason", "r")
        assertEquals(2, rewind(socket, *good).code)
        assertTrue("No answer from the server" in rewind(socket, *good).err)
        assertTrue("ADMIN_SOCKET" in rewind(null, *good).err)
    }

    // SYS-215: the server listens only where ADMIN_SOCKET says; unset, there is no such way in
    @Test fun `without the setting there is no socket`() {
        assertNull(ServiceSettings.adminSocket(emptyMap()))
        assertNull(ServiceSettings.adminSocket(mapOf("ADMIN_SOCKET" to " ")))
        assertEquals(Path.of("/tmp/x.sock"), ServiceSettings.adminSocket(mapOf("ADMIN_SOCKET" to "/tmp/x.sock")))
    }
}
