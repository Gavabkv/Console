package ru.gavabkv.console

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import ru.gavabkv.console.addressbook.AddressBookParser
import ru.gavabkv.console.crypto.Crypto
import ru.gavabkv.console.net.AspiaChannel
import ru.gavabkv.console.net.ClientAuthenticator
import ru.gavabkv.console.net.DesktopSession
import ru.gavabkv.console.net.RouterConfig
import ru.gavabkv.console.net.RouterConnector
import ru.gavabkv.console.net.Tcp
import ru.gavabkv.console.proto.AddressBookData
import ru.gavabkv.console.proto.AddressBookEncryption
import ru.gavabkv.console.proto.AddressBookFile
import ru.gavabkv.console.proto.Computer
import ru.gavabkv.console.proto.ComputerGroup
import ru.gavabkv.console.proto.DesktopConfig
import ru.gavabkv.console.proto.SessionType
import ru.gavabkv.console.video.CursorData
import ru.gavabkv.console.video.DecodedFrame
import ru.gavabkv.console.proto.ScreenList
import java.io.File

class CoreTest {

    @Test
    fun chachaRoundTrip() {
        val key = Crypto.randomBytes(32)
        val nonce = Crypto.randomBytes(12)
        val plain = "Привет, мир! Hello!".toByteArray()
        val enc = Crypto.chacha20Poly1305Encrypt(key, nonce, plain)
        assertEquals(plain.size + 16, enc.size)
        val dec = Crypto.chacha20Poly1305Decrypt(key, nonce, enc)
        assertNotNull(dec)
        assertTrue(plain.contentEquals(dec!!))
        val bad = enc.copyOf()
        bad[0] = (bad[0].toInt() xor 1).toByte()
        assertEquals(null, Crypto.chacha20Poly1305Decrypt(key, nonce, bad))
    }

    @Test
    fun x25519Agreement() {
        val (privA, pubA) = Crypto.x25519KeyPair()
        val (privB, pubB) = Crypto.x25519KeyPair()
        val sharedA = Crypto.x25519Shared(privA, pubB)
        val sharedB = Crypto.x25519Shared(privB, pubA)
        assertTrue(sharedA.contentEquals(sharedB))
    }

    @Test
    fun scryptDeterministic() {
        val a = Crypto.scrypt("password".toByteArray(), ByteArray(16) { it.toByte() })
        val b = Crypto.scrypt("password".toByteArray(), ByteArray(16) { it.toByte() })
        assertTrue(a.contentEquals(b))
        assertEquals(32, a.size)
    }

    @Test
    fun addressBookEncryptedRoundTrip() {
        val data = AddressBookData(
            rootGroup = ComputerGroup(
                name = "Книга",
                computers = listOf(
                    Computer(
                        name = "ПК",
                        address = "12345",
                        port = 8050,
                        username = "user",
                        password = "pass",
                        sessionType = SessionType.DESKTOP_MANAGE
                    )
                )
            ),
            enableRouter = true,
            router = ru.gavabkv.console.proto.AddressBookRouter("router.example", 8060, "ruser", "rpass"),
            displayName = "Android"
        )
        val serialized = ru.gavabkv.console.proto.encodeMessage { data.write(this) }
        val salt = Crypto.randomBytes(32)
        val key = Crypto.scrypt("secret".toByteArray(), salt)
        val iv = Crypto.randomBytes(12)
        val encrypted = Crypto.chacha20Poly1305Encrypt(key, iv, serialized)
        val file = AddressBookFile(
            encryptionType = AddressBookEncryption.CHACHA20_POLY1305,
            hashingSalt = salt,
            data = iv + encrypted
        )
        val book = AddressBookParser.parse(file.encode(), "secret")
        assertEquals("Книга", book.name)
        assertEquals("router.example", book.router?.address)
        assertEquals(8060, book.router?.port)
        val resolved = AddressBookParser.resolve(book.root.computers[0], listOf(book.root))
        assertEquals("12345", resolved.address)
        assertTrue(resolved.isHostId)
        assertEquals("user", resolved.username)
    }

    @Test
    fun directHostSession() = runBlocking {
        val host = System.getenv("ASPIA_TEST_DIRECT_HOST")
        val user = System.getenv("ASPIA_TEST_USER")
        val pass = System.getenv("ASPIA_TEST_PASS")
        assumeTrue("ASPIA_TEST_DIRECT_HOST not set", host != null && user != null && pass != null)
        val port = System.getenv("ASPIA_TEST_DIRECT_PORT")?.toIntOrNull() ?: 8050
        runHostSession(host!!, port, user!!, pass!!, null)
    }

    @Test
    fun routerHostSession() = runBlocking {
        val routerHost = System.getenv("ASPIA_TEST_ROUTER_HOST")
        val routerUser = System.getenv("ASPIA_TEST_ROUTER_USER")
        val routerPass = System.getenv("ASPIA_TEST_ROUTER_PASS")
        val hostId = System.getenv("ASPIA_TEST_HOST_ID")?.toLongOrNull()
        val user = System.getenv("ASPIA_TEST_USER")
        val pass = System.getenv("ASPIA_TEST_PASS")
        assumeTrue(
            "Router env not set",
            routerHost != null && routerUser != null && routerPass != null && hostId != null && user != null && pass != null
        )
        val routerPort = System.getenv("ASPIA_TEST_ROUTER_PORT")?.toIntOrNull() ?: 8060
        runHostSession(
            host = null,
            port = 0,
            user = user!!,
            pass = pass!!,
            router = Triple(RouterConfig(routerHost!!, routerPort, routerUser!!, routerPass!!), hostId!!, user)
        )
    }

    private suspend fun runHostSession(
        host: String?,
        port: Int,
        user: String,
        pass: String,
        router: Triple<RouterConfig, Long, String>?
    ) {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val channel: AspiaChannel
            if (router != null) {
                val connector = RouterConnector(
                    router = router.first,
                    hostId = router.second,
                    displayName = "AndroidTest",
                    osName = "Android",
                    computerName = "TestDevice",
                    arch = "arm64"
                )
                channel = connector.connect(scope) { println("[router] $it") }
            } else {
                val socket = Tcp.connect(host!!, port)
                channel = AspiaChannel(socket, scope)
                channel.start()
            }
            val auth = ClientAuthenticator(
                channel = channel,
                username = user,
                password = pass,
                sessionType = SessionType.DESKTOP_MANAGE,
                displayName = "AndroidTest",
                osName = "Android",
                computerName = "TestDevice",
                arch = "arm64"
            )
            auth.authenticate()
            println("Auth OK: host=${auth.peerVersion} os=${auth.peerOsName} computer=${auth.peerComputerName} arch=${auth.peerArch}")

            val config = AddressBookParser.prepareDesktopConfig(DesktopConfig.defaultManage())
            val ready = CompletableDeferred<Unit>()
            val firstFrame = CompletableDeferred<DecodedFrame>()
            val closed = CompletableDeferred<Throwable?>()
            val session = DesktopSession(channel, config, object : DesktopSession.Listener {
                override fun onSessionReady() {
                    ready.complete(Unit)
                }

                override fun onFrame(frame: DecodedFrame) {
                    if (!firstFrame.isCompleted) firstFrame.complete(frame)
                }

                override fun onCursor(cursor: CursorData?) {}
                override fun onClipboard(text: String) {}
                override fun onScreenList(list: ScreenList) {}
                override fun onVideoError(code: Int) {
                    println("Video error: $code")
                }

                override fun onClosed(error: Throwable?) {
                    closed.complete(error)
                }
            }, scope)
            session.start()

            withTimeout(15000) { ready.await() }
            println("Session ready, waiting for first frame...")
            val frame = withTimeout(20000) { firstFrame.await() }
            println("First frame: ${frame.width}x${frame.height}, rects=${frame.dirtyRects.size}, pixels=${frame.pixels.size}")
            assertTrue(frame.width > 0 && frame.height > 0)
            assertTrue(frame.pixels.any { it != 0 })
            session.stop()
            channel.close()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun directHostCursorEcho() = runBlocking {
        val host = System.getenv("ASPIA_TEST_DIRECT_HOST")
        val user = System.getenv("ASPIA_TEST_USER")
        val pass = System.getenv("ASPIA_TEST_PASS")
        assumeTrue("ASPIA_TEST_DIRECT_HOST not set", host != null && user != null && pass != null)
        assumeTrue("ASPIA_TEST_MOUSE not set", System.getenv("ASPIA_TEST_MOUSE") == "1")
        val port = System.getenv("ASPIA_TEST_DIRECT_PORT")?.toIntOrNull() ?: 8050
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val socket = Tcp.connect(host!!, port)
            val channel = AspiaChannel(socket, scope)
            channel.start()
            ClientAuthenticator(
                channel = channel,
                username = user!!,
                password = pass!!,
                sessionType = SessionType.DESKTOP_MANAGE,
                displayName = "AndroidTest",
                osName = "Android",
                computerName = "TestDevice",
                arch = "arm64"
            ).authenticate()
            val config = AddressBookParser.prepareDesktopConfig(DesktopConfig.defaultManage())
            val ready = CompletableDeferred<Unit>()
            val smallFrame = CompletableDeferred<DecodedFrame>()
            val cursorEcho = CompletableDeferred<Pair<Int, Int>>()
            val targetX = java.util.concurrent.atomic.AtomicInteger(-1)
            val targetY = java.util.concurrent.atomic.AtomicInteger(-1)
            val session = DesktopSession(channel, config, object : DesktopSession.Listener {
                override fun onSessionReady() {
                    ready.complete(Unit)
                }

                override fun onFrame(frame: DecodedFrame) {
                    if (frame.width <= 1280 && !smallFrame.isCompleted) smallFrame.complete(frame)
                }

                override fun onCursor(cursor: CursorData?) {}
                override fun onCursorPosition(x: Int, y: Int) {
                    val tx = targetX.get()
                    val ty = targetY.get()
                    println("Cursor position received: ($x,$y) target=($tx,$ty)")
                    if (tx >= 0 && ty >= 0 &&
                        kotlin.math.abs(x - tx) <= 4 && kotlin.math.abs(y - ty) <= 4 &&
                        !cursorEcho.isCompleted
                    ) {
                        cursorEcho.complete(x to y)
                    }
                }

                override fun onClipboard(text: String) {}
                override fun onScreenList(list: ScreenList) {}
                override fun onVideoError(code: Int) {}
                override fun onClosed(error: Throwable?) {}
            }, scope)
            session.start()
            withTimeout(15000) { ready.await() }
            val frame = withTimeout(20000) { smallFrame.await() }
            val tx = frame.width / 2
            val ty = frame.height - 8
            targetX.set(tx)
            targetY.set(ty)
            session.sendMouse(ru.gavabkv.console.proto.MouseButton.EMPTY, tx, ty)
            val (ex, ey) = withTimeout(5000) { cursorEcho.await() }
            println("Cursor echo: ($ex,$ey) target=($tx,$ty) frame=${frame.width}x${frame.height}")
            assertTrue("x echo $ex vs $tx", kotlin.math.abs(ex - tx) <= 4)
            assertTrue("y echo $ey vs $ty", kotlin.math.abs(ey - ty) <= 4)
            session.stop()
            channel.close()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun directHostClipboard() = runBlocking {
        val host = System.getenv("ASPIA_TEST_DIRECT_HOST")
        val user = System.getenv("ASPIA_TEST_USER")
        val pass = System.getenv("ASPIA_TEST_PASS")
        assumeTrue("ASPIA_TEST_DIRECT_HOST not set", host != null && user != null && pass != null)
        assumeTrue("ASPIA_TEST_CLIPBOARD not set", System.getenv("ASPIA_TEST_CLIPBOARD") == "1")
        val port = System.getenv("ASPIA_TEST_DIRECT_PORT")?.toIntOrNull() ?: 8050
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val socket = Tcp.connect(host!!, port)
            val channel = AspiaChannel(socket, scope)
            channel.start()
            ClientAuthenticator(
                channel = channel,
                username = user!!,
                password = pass!!,
                sessionType = SessionType.DESKTOP_MANAGE,
                displayName = "AndroidTest",
                osName = "Android",
                computerName = "TestDevice",
                arch = "arm64"
            ).authenticate()
            val config = AddressBookParser.prepareDesktopConfig(DesktopConfig.defaultManage())
            val ready = CompletableDeferred<Unit>()
            val fromHost = CompletableDeferred<String>()
            val session = DesktopSession(channel, config, object : DesktopSession.Listener {
                override fun onSessionReady() {
                    ready.complete(Unit)
                }

                override fun onFrame(frame: DecodedFrame) {}
                override fun onCursor(cursor: CursorData?) {}
                override fun onClipboard(text: String) {
                    println("Clipboard from host: $text")
                    if (text.contains("from-host-456") && !fromHost.isCompleted) fromHost.complete(text)
                }

                override fun onScreenList(list: ScreenList) {}
                override fun onVideoError(code: Int) {}
                override fun onClosed(error: Throwable?) {}
            }, scope)
            session.start()
            withTimeout(15000) { ready.await() }
            session.sendClipboard("from-android-123")
            println("Sent clipboard to host: from-android-123")
            val received = withTimeout(20000) { fromHost.await() }
            println("Received clipboard from host: $received")
            assertTrue(received.contains("from-host-456"))
            session.stop()
            channel.close()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun parseRealAddressBook() {
        val path = System.getenv("ASPIA_TEST_AAB")
        assumeTrue("ASPIA_TEST_AAB not set", path != null && File(path).exists())
        val bytes = File(path!!).readBytes()
        val book = AddressBookParser.parse(bytes, null)
        println("Book: ${book.name}, router=${book.router}, groups=${book.root.groups.size}")
        fun find(group: ru.gavabkv.console.addressbook.GroupNode, name: String, chain: List<ru.gavabkv.console.addressbook.GroupNode>): Pair<Computer, List<ru.gavabkv.console.addressbook.GroupNode>>? {
            val newChain = chain + group
            group.computers.firstOrNull { it.name == name }?.let { return it to newChain }
            for (child in group.groups) {
                find(child, name, newChain)?.let { return it }
            }
            return null
        }
        val found = find(book.root, "AMD", emptyList())
        assertNotNull(found)
        val computer = found!!.first
        val resolved = AddressBookParser.resolve(computer, found.second)
        println("Resolved AMD: address=${resolved.address} port=${resolved.port} user=${resolved.username} hostId=${resolved.isHostId}")
        assertEquals("6", resolved.address)
        assertTrue(resolved.isHostId)
    }
}
