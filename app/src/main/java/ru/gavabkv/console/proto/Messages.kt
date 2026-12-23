package ru.gavabkv.console.proto

object SessionType {
    const val UNKNOWN = 0
    const val DESKTOP_MANAGE = 1
    const val DESKTOP_VIEW = 2
    const val FILE_TRANSFER = 4
    const val SYSTEM_INFO = 8
    const val TEXT_CHAT = 16
}

object Identify {
    const val SRP = 0
    const val ANONYMOUS = 1
}

object Encryption {
    const val UNKNOWN = 0
    const val CHACHA20_POLY1305 = 1
    const val AES256_GCM = 2
}

object RouterSession {
    const val UNKNOWN = 0
    const val ADMIN = 1
    const val CLIENT = 2
    const val HOST = 4
    const val RELAY = 8
}

object ConnectionOfferError {
    const val SUCCESS = 0
    const val UNKNOWN_ERROR = 1
    const val PEER_NOT_FOUND = 2
    const val ACCESS_DENIED = 3
    const val KEY_POOL_EMPTY = 4
}

object PeerRole {
    const val HOST = 0
    const val CLIENT = 1
}

object HostStatusValue {
    const val UNKNOWN = 0
    const val OFFLINE = 1
    const val ONLINE = 2
}

object VideoEncoding {
    const val UNKNOWN = 0
    const val ZSTD = 1
    const val VP8 = 2
    const val VP9 = 4
}

object VideoErrorCode {
    const val OK = 0
    const val PAUSED = 1
    const val TEMPORARY = 2
    const val PERMANENT = 3
}

object DesktopFlags {
    const val ENABLE_CURSOR_SHAPE = 1
    const val ENABLE_CLIPBOARD = 2
    const val DISABLE_DESKTOP_EFFECTS = 4
    const val DISABLE_DESKTOP_WALLPAPER = 8
    const val DISABLE_FONT_SMOOTHING = 16
    const val BLOCK_REMOTE_INPUT = 32
    const val LOCK_AT_DISCONNECT = 64
    const val CURSOR_POSITION = 128
    const val CLEAR_CLIPBOARD = 256
}

object MouseButton {
    const val EMPTY = 0
    const val LEFT = 1
    const val MIDDLE = 2
    const val RIGHT = 4
    const val WHEEL_UP = 8
    const val WHEEL_DOWN = 16
    const val BACK = 32
    const val FORWARD = 64
}

object KeyFlags {
    const val CAPSLOCK = 1
    const val NUMLOCK = 2
    const val PRESSED = 4
}

object AddressBookEncryption {
    const val UNKNOWN = 0
    const val NONE = 1
    const val XCHACHA20_POLY1305 = 2
    const val CHACHA20_POLY1305 = 3
}

data class Version(
    val major: Int = 0,
    val minor: Int = 0,
    val patch: Int = 0,
    val revision: Int = 0
) {
    fun write(w: ProtoWriter) {
        w.writeUInt32(1, major)
        w.writeUInt32(2, minor)
        w.writeUInt32(3, patch)
        w.writeUInt32(4, revision)
    }

    fun isAtLeast(major: Int, minor: Int, patch: Int): Boolean {
        if (this.major != major) return this.major > major
        if (this.minor != minor) return this.minor > minor
        return this.patch >= patch
    }

    override fun toString(): String = "$major.$minor.$patch.$revision"

    companion object {
        fun parse(r: ProtoReader): Version {
            var major = 0
            var minor = 0
            var patch = 0
            var revision = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> major = r.readUInt32()
                    2 -> minor = r.readUInt32()
                    3 -> patch = r.readUInt32()
                    4 -> revision = r.readUInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return Version(major, minor, patch, revision)
        }

        fun parse(bytes: ByteArray): Version = parse(ProtoReader(bytes))
    }
}

data class ClientHello(
    val encryption: Int = 0,
    val identify: Int = 0,
    val publicKey: ByteArray = ByteArray(0),
    val iv: ByteArray = ByteArray(0),
    val version: Version? = null
) {
    fun encode(): ByteArray = encodeMessage {
        writeUInt32(1, encryption)
        writeUInt32(2, identify)
        writeBytes(3, publicKey)
        writeBytes(4, iv)
        version?.let { v -> writeMessage(5) { v.write(this) } }
    }
}

data class ServerHello(
    val encryption: Int = 0,
    val iv: ByteArray = ByteArray(0),
    val version: Version? = null
) {
    companion object {
        fun parse(bytes: ByteArray): ServerHello {
            val r = ProtoReader(bytes)
            var encryption = 0
            var iv = ByteArray(0)
            var version: Version? = null
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> encryption = r.readUInt32()
                    2 -> iv = r.readBytes()
                    3 -> version = Version.parse(r.readMessage())
                    else -> r.skip(tag and 7)
                }
            }
            return ServerHello(encryption, iv, version)
        }
    }
}

data class SrpIdentify(val username: String) {
    fun encode(): ByteArray = encodeMessage { writeString(1, username) }
}

data class SrpServerKeyExchange(
    val number: ByteArray,
    val generator: ByteArray,
    val salt: ByteArray,
    val b: ByteArray,
    val iv: ByteArray
) {
    companion object {
        fun parse(bytes: ByteArray): SrpServerKeyExchange {
            val r = ProtoReader(bytes)
            var number = ByteArray(0)
            var generator = ByteArray(0)
            var salt = ByteArray(0)
            var b = ByteArray(0)
            var iv = ByteArray(0)
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> number = r.readBytes()
                    2 -> generator = r.readBytes()
                    3 -> salt = r.readBytes()
                    4 -> b = r.readBytes()
                    5 -> iv = r.readBytes()
                    else -> r.skip(tag and 7)
                }
            }
            return SrpServerKeyExchange(number, generator, salt, b, iv)
        }
    }
}

data class SrpClientKeyExchange(val a: ByteArray, val iv: ByteArray) {
    fun encode(): ByteArray = encodeMessage {
        writeBytes(1, a)
        writeBytes(2, iv)
    }
}

data class SessionChallenge(
    val version: Version? = null,
    val sessionTypes: Int = 0,
    val cpuCores: Int = 0,
    val osName: String = "",
    val computerName: String = "",
    val arch: String = "",
    val displayName: String = ""
) {
    companion object {
        fun parse(bytes: ByteArray): SessionChallenge {
            val r = ProtoReader(bytes)
            var version: Version? = null
            var sessionTypes = 0
            var cpuCores = 0
            var osName = ""
            var computerName = ""
            var arch = ""
            var displayName = ""
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> version = Version.parse(r.readMessage())
                    2 -> sessionTypes = r.readUInt32()
                    3 -> cpuCores = r.readUInt32()
                    4 -> osName = r.readString()
                    5 -> computerName = r.readString()
                    6 -> arch = r.readString()
                    7 -> displayName = r.readString()
                    else -> r.skip(tag and 7)
                }
            }
            return SessionChallenge(version, sessionTypes, cpuCores, osName, computerName, arch, displayName)
        }
    }
}

data class SessionResponse(
    val version: Version,
    val sessionType: Int,
    val cpuCores: Int,
    val osName: String,
    val computerName: String,
    val arch: String,
    val displayName: String
) {
    fun encode(): ByteArray = encodeMessage {
        writeMessage(1) { version.write(this) }
        writeUInt32(2, sessionType)
        writeUInt32(3, cpuCores)
        writeString(4, osName)
        writeString(5, computerName)
        writeString(6, arch)
        writeString(7, displayName)
    }
}

data class RelayKey(
    val keyId: Int = 0,
    val type: Int = 0,
    val encryption: Int = 0,
    val publicKey: ByteArray = ByteArray(0),
    val iv: ByteArray = ByteArray(0)
) {
    companion object {
        fun parse(r: ProtoReader): RelayKey {
            var keyId = 0
            var type = 0
            var encryption = 0
            var publicKey = ByteArray(0)
            var iv = ByteArray(0)
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> keyId = r.readUInt32()
                    2 -> type = r.readUInt32()
                    3 -> encryption = r.readUInt32()
                    4 -> publicKey = r.readBytes()
                    5 -> iv = r.readBytes()
                    else -> r.skip(tag and 7)
                }
            }
            return RelayKey(keyId, type, encryption, publicKey, iv)
        }
    }
}

data class RelayCredentials(
    val host: String = "",
    val port: Int = 0,
    val key: RelayKey? = null,
    val secret: ByteArray = ByteArray(0)
) {
    companion object {
        fun parse(r: ProtoReader): RelayCredentials {
            var host = ""
            var port = 0
            var key: RelayKey? = null
            var secret = ByteArray(0)
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> host = r.readString()
                    2 -> port = r.readUInt32()
                    3 -> key = RelayKey.parse(r.readMessage())
                    4 -> secret = r.readBytes()
                    else -> r.skip(tag and 7)
                }
            }
            return RelayCredentials(host, port, key, secret)
        }
    }
}

data class HostOfferData(val hostId: Long = 0) {
    companion object {
        fun parse(r: ProtoReader): HostOfferData {
            var hostId = 0L
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> hostId = r.readFixed64()
                    else -> r.skip(tag and 7)
                }
            }
            return HostOfferData(hostId)
        }
    }
}

data class ConnectionOffer(
    val peerRole: Int = 0,
    val errorCode: Int = 0,
    val relay: RelayCredentials? = null,
    val hostData: HostOfferData? = null
) {
    companion object {
        fun parse(r: ProtoReader): ConnectionOffer {
            var peerRole = 0
            var errorCode = 0
            var relay: RelayCredentials? = null
            var hostData: HostOfferData? = null
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> peerRole = r.readUInt32()
                    2 -> errorCode = r.readUInt32()
                    3 -> relay = RelayCredentials.parse(r.readMessage())
                    4 -> hostData = HostOfferData.parse(r.readMessage())
                    else -> r.skip(tag and 7)
                }
            }
            return ConnectionOffer(peerRole, errorCode, relay, hostData)
        }
    }
}

data class ConnectionRequest(val hostId: Long) {
    fun encode(): ByteArray = encodeMessage { writeFixed64(1, hostId) }
}

data class CheckHostStatus(val hostId: Long) {
    fun encode(): ByteArray = encodeMessage { writeFixed64(1, hostId) }
}

data class HostStatus(val status: Int = 0) {
    companion object {
        fun parse(r: ProtoReader): HostStatus {
            var status = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> status = r.readUInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return HostStatus(status)
        }
    }
}

data class RouterToPeer(
    val connectionOffer: ConnectionOffer? = null,
    val hostStatus: HostStatus? = null
) {
    companion object {
        fun parse(bytes: ByteArray): RouterToPeer {
            val r = ProtoReader(bytes)
            var offer: ConnectionOffer? = null
            var status: HostStatus? = null
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> r.skip(tag and 7) // host_id_response (not used by client)
                    2 -> offer = ConnectionOffer.parse(r.readMessage())
                    3 -> status = HostStatus.parse(r.readMessage())
                    else -> r.skip(tag and 7)
                }
            }
            return RouterToPeer(offer, status)
        }
    }
}

data class PeerToRouter(
    val connectionRequest: ConnectionRequest? = null,
    val checkHostStatus: CheckHostStatus? = null
) {
    fun encode(): ByteArray = encodeMessage {
        connectionRequest?.let { writeMessage(1) { it.encodeTo(this) } }
        checkHostStatus?.let { writeMessage(4) { it.encodeTo(this) } }
    }

    private fun ConnectionRequest.encodeTo(w: ProtoWriter) {
        w.writeFixed64(1, hostId)
    }

    private fun CheckHostStatus.encodeTo(w: ProtoWriter) {
        w.writeFixed64(1, hostId)
    }
}

data class PeerToRelay(
    val keyId: Int,
    val publicKey: ByteArray,
    val data: ByteArray
) {
    fun encode(): ByteArray = encodeMessage {
        writeUInt32(1, keyId)
        writeBytes(2, publicKey)
        writeBytes(3, data)
    }
}

data class KeyEvent(val usbKeycode: Int, val flags: Int) {
    fun write(w: ProtoWriter) {
        w.writeUInt32(1, usbKeycode)
        w.writeUInt32(2, flags)
    }
}

data class TextEvent(val text: String) {
    fun write(w: ProtoWriter) {
        w.writeString(1, text)
    }
}

data class MouseEvent(val mask: Int, val x: Int, val y: Int) {
    fun write(w: ProtoWriter) {
        w.writeUInt32(1, mask)
        w.writeInt32(2, x)
        w.writeInt32(3, y)
    }
}

data class ClipboardEvent(val mimeType: String, val data: ByteArray) {
    fun write(w: ProtoWriter) {
        w.writeString(1, mimeType)
        w.writeBytes(2, data)
    }

    companion object {
        fun parse(r: ProtoReader): ClipboardEvent {
            var mimeType = ""
            var data = ByteArray(0)
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> mimeType = r.readString()
                    2 -> data = r.readBytes()
                    else -> r.skip(tag and 7)
                }
            }
            return ClipboardEvent(mimeType, data)
        }
    }
}

data class CursorShape(
    val flags: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val hotspotX: Int = 0,
    val hotspotY: Int = 0,
    val data: ByteArray = ByteArray(0),
    val dpiX: Int = 0,
    val dpiY: Int = 0
) {
    companion object {
        fun parse(r: ProtoReader): CursorShape {
            var flags = 0
            var width = 0
            var height = 0
            var hotspotX = 0
            var hotspotY = 0
            var data = ByteArray(0)
            var dpiX = 0
            var dpiY = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> flags = r.readUInt32()
                    2 -> width = r.readInt32()
                    3 -> height = r.readInt32()
                    4 -> hotspotX = r.readInt32()
                    5 -> hotspotY = r.readInt32()
                    6 -> data = r.readBytes()
                    7 -> dpiX = r.readInt32()
                    8 -> dpiY = r.readInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return CursorShape(flags, width, height, hotspotX, hotspotY, data, dpiX, dpiY)
        }
    }
}

data class CursorPosition(val x: Int = 0, val y: Int = 0) {
    companion object {
        fun parse(r: ProtoReader): CursorPosition {
            var x = 0
            var y = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> x = r.readInt32()
                    2 -> y = r.readInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return CursorPosition(x, y)
        }
    }
}

data class Size(val width: Int = 0, val height: Int = 0) {
    fun write(w: ProtoWriter) {
        w.writeInt32(1, width)
        w.writeInt32(2, height)
    }

    companion object {
        fun parse(r: ProtoReader): Size {
            var width = 0
            var height = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> width = r.readInt32()
                    2 -> height = r.readInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return Size(width, height)
        }
    }
}

data class Rect(val x: Int = 0, val y: Int = 0, val width: Int = 0, val height: Int = 0) {
    fun write(w: ProtoWriter) {
        w.writeInt32(1, x)
        w.writeInt32(2, y)
        w.writeInt32(3, width)
        w.writeInt32(4, height)
    }

    companion object {
        fun parse(r: ProtoReader): Rect {
            var x = 0
            var y = 0
            var width = 0
            var height = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> x = r.readInt32()
                    2 -> y = r.readInt32()
                    3 -> width = r.readInt32()
                    4 -> height = r.readInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return Rect(x, y, width, height)
        }
    }
}

data class PixelFormat(
    val bitsPerPixel: Int = 0,
    val redMax: Int = 0,
    val greenMax: Int = 0,
    val blueMax: Int = 0,
    val redShift: Int = 0,
    val greenShift: Int = 0,
    val blueShift: Int = 0
) {
    fun write(w: ProtoWriter) {
        w.writeUInt32(1, bitsPerPixel)
        w.writeUInt32(2, redMax)
        w.writeUInt32(3, greenMax)
        w.writeUInt32(4, blueMax)
        w.writeUInt32(5, redShift)
        w.writeUInt32(6, greenShift)
        w.writeUInt32(7, blueShift)
    }

    companion object {
        fun parse(r: ProtoReader): PixelFormat {
            var bitsPerPixel = 0
            var redMax = 0
            var greenMax = 0
            var blueMax = 0
            var redShift = 0
            var greenShift = 0
            var blueShift = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> bitsPerPixel = r.readUInt32()
                    2 -> redMax = r.readUInt32()
                    3 -> greenMax = r.readUInt32()
                    4 -> blueMax = r.readUInt32()
                    5 -> redShift = r.readUInt32()
                    6 -> greenShift = r.readUInt32()
                    7 -> blueShift = r.readUInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return PixelFormat(bitsPerPixel, redMax, greenMax, blueMax, redShift, greenShift, blueShift)
        }

        fun rgb565(): PixelFormat = PixelFormat(16, 31, 63, 31, 11, 5, 0)
        fun rgb332(): PixelFormat = PixelFormat(8, 7, 7, 3, 5, 2, 0)
    }
}

data class VideoPacketFormat(
    val videoRect: Rect = Rect(),
    val pixelFormat: PixelFormat? = null,
    val screenSize: Size? = null,
    val capturerType: Int = 0
) {
    companion object {
        fun parse(r: ProtoReader): VideoPacketFormat {
            var videoRect = Rect()
            var pixelFormat: PixelFormat? = null
            var screenSize: Size? = null
            var capturerType = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> videoRect = Rect.parse(r.readMessage())
                    2 -> pixelFormat = PixelFormat.parse(r.readMessage())
                    3 -> screenSize = Size.parse(r.readMessage())
                    4 -> capturerType = r.readUInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return VideoPacketFormat(videoRect, pixelFormat, screenSize, capturerType)
        }
    }
}

data class VideoPacket(
    val encoding: Int = 0,
    val format: VideoPacketFormat? = null,
    val dirtyRects: List<Rect> = emptyList(),
    val data: ByteArray = ByteArray(0),
    val errorCode: Int = 0
) {
    companion object {
        fun parse(r: ProtoReader): VideoPacket {
            var encoding = 0
            var format: VideoPacketFormat? = null
            val dirtyRects = ArrayList<Rect>()
            var data = ByteArray(0)
            var errorCode = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> encoding = r.readUInt32()
                    2 -> format = VideoPacketFormat.parse(r.readMessage())
                    3 -> dirtyRects.add(Rect.parse(r.readMessage()))
                    4 -> data = r.readBytes()
                    5 -> errorCode = r.readUInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return VideoPacket(encoding, format, dirtyRects, data, errorCode)
        }
    }
}

data class DesktopExtension(val name: String = "", val data: ByteArray = ByteArray(0)) {
    fun write(w: ProtoWriter) {
        w.writeString(1, name)
        w.writeBytes(2, data)
    }

    companion object {
        fun parse(r: ProtoReader): DesktopExtension {
            var name = ""
            var data = ByteArray(0)
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> name = r.readString()
                    2 -> data = r.readBytes()
                    else -> r.skip(tag and 7)
                }
            }
            return DesktopExtension(name, data)
        }
    }
}

data class DesktopCapabilities(
    val extensions: String = "",
    val videoEncodings: Int = 0,
    val audioEncodings: Int = 0,
    val osType: Int = 0,
    val flags: List<Pair<String, Boolean>> = emptyList()
) {
    companion object {
        fun parse(r: ProtoReader): DesktopCapabilities {
            var extensions = ""
            var videoEncodings = 0
            var audioEncodings = 0
            var osType = 0
            val flags = ArrayList<Pair<String, Boolean>>()
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> extensions = r.readString()
                    2 -> videoEncodings = r.readUInt32()
                    3 -> audioEncodings = r.readUInt32()
                    4 -> osType = r.readUInt32()
                    5 -> {
                        val fr = r.readMessage()
                        var name = ""
                        var value = false
                        while (fr.hasMore()) {
                            val ftag = fr.readTag()
                            when (ftag ushr 3) {
                                1 -> name = fr.readString()
                                2 -> value = fr.readBool()
                                else -> fr.skip(ftag and 7)
                            }
                        }
                        flags.add(name to value)
                    }
                    else -> r.skip(tag and 7)
                }
            }
            return DesktopCapabilities(extensions, videoEncodings, audioEncodings, osType, flags)
        }
    }
}

data class DesktopConfig(
    val flags: Int = 0,
    val videoEncoding: Int = 0,
    val pixelFormat: PixelFormat? = null,
    val updateInterval: Int = 0,
    val compressRatio: Int = 0,
    val scaleFactor: Int = 0,
    val audioEncoding: Int = 0
) {
    fun write(w: ProtoWriter) {
        w.writeUInt32(1, flags)
        w.writeUInt32(2, videoEncoding)
        pixelFormat?.let { pf -> w.writeMessage(3) { pf.write(this) } }
        w.writeUInt32(4, updateInterval)
        w.writeUInt32(5, compressRatio)
        w.writeUInt32(6, scaleFactor)
        w.writeUInt32(7, audioEncoding)
    }

    companion object {
        fun parse(r: ProtoReader): DesktopConfig {
            var flags = 0
            var videoEncoding = 0
            var pixelFormat: PixelFormat? = null
            var updateInterval = 0
            var compressRatio = 0
            var scaleFactor = 0
            var audioEncoding = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> flags = r.readUInt32()
                    2 -> videoEncoding = r.readUInt32()
                    3 -> pixelFormat = PixelFormat.parse(r.readMessage())
                    4 -> updateInterval = r.readUInt32()
                    5 -> compressRatio = r.readUInt32()
                    6 -> scaleFactor = r.readUInt32()
                    7 -> audioEncoding = r.readUInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return DesktopConfig(flags, videoEncoding, pixelFormat, updateInterval, compressRatio, scaleFactor, audioEncoding)
        }

        fun defaultManage(): DesktopConfig = DesktopConfig(
            flags = DesktopFlags.ENABLE_CLIPBOARD or DesktopFlags.ENABLE_CURSOR_SHAPE or
                DesktopFlags.DISABLE_DESKTOP_EFFECTS or DesktopFlags.DISABLE_DESKTOP_WALLPAPER or
                DesktopFlags.CLEAR_CLIPBOARD,
            videoEncoding = VideoEncoding.VP8,
            pixelFormat = PixelFormat.rgb332(),
            updateInterval = 30,
            compressRatio = 8,
            scaleFactor = 100,
            audioEncoding = 3
        )

        fun defaultView(): DesktopConfig = DesktopConfig(
            flags = DesktopFlags.DISABLE_DESKTOP_EFFECTS or DesktopFlags.DISABLE_DESKTOP_WALLPAPER,
            videoEncoding = VideoEncoding.VP8,
            pixelFormat = PixelFormat.rgb332(),
            updateInterval = 30,
            compressRatio = 8,
            scaleFactor = 100,
            audioEncoding = 3
        )
    }
}

data class HostToClient(
    val videoPacket: VideoPacket? = null,
    val cursorShape: CursorShape? = null,
    val clipboardEvent: ClipboardEvent? = null,
    val extension: DesktopExtension? = null,
    val capabilities: DesktopCapabilities? = null,
    val cursorPosition: CursorPosition? = null
) {
    companion object {
        fun parse(bytes: ByteArray): HostToClient {
            val r = ProtoReader(bytes)
            var videoPacket: VideoPacket? = null
            var cursorShape: CursorShape? = null
            var clipboardEvent: ClipboardEvent? = null
            var extension: DesktopExtension? = null
            var capabilities: DesktopCapabilities? = null
            var cursorPosition: CursorPosition? = null
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> videoPacket = VideoPacket.parse(r.readMessage())
                    2 -> r.skip(tag and 7) // audio_packet (not used)
                    3 -> cursorShape = CursorShape.parse(r.readMessage())
                    4 -> clipboardEvent = ClipboardEvent.parse(r.readMessage())
                    5 -> extension = DesktopExtension.parse(r.readMessage())
                    6 -> capabilities = DesktopCapabilities.parse(r.readMessage())
                    7 -> cursorPosition = CursorPosition.parse(r.readMessage())
                    else -> r.skip(tag and 7)
                }
            }
            return HostToClient(videoPacket, cursorShape, clipboardEvent, extension, capabilities, cursorPosition)
        }
    }
}

data class ClientToHost(
    val mouseEvent: MouseEvent? = null,
    val keyEvent: KeyEvent? = null,
    val textEvent: TextEvent? = null,
    val clipboardEvent: ClipboardEvent? = null,
    val extension: DesktopExtension? = null,
    val config: DesktopConfig? = null
) {
    fun encode(): ByteArray = encodeMessage {
        mouseEvent?.let { e -> writeMessage(1) { e.write(this) } }
        keyEvent?.let { e -> writeMessage(2) { e.write(this) } }
        textEvent?.let { e -> writeMessage(4) { e.write(this) } }
        clipboardEvent?.let { e -> writeMessage(5) { e.write(this) } }
        extension?.let { e -> writeMessage(6) { e.write(this) } }
        config?.let { e -> writeMessage(7) { e.write(this) } }
    }
}

data class Point(val x: Int = 0, val y: Int = 0) {
    companion object {
        fun parse(r: ProtoReader): Point {
            var x = 0
            var y = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> x = r.readInt32()
                    2 -> y = r.readInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return Point(x, y)
        }
    }
}

data class Resolution(val width: Int = 0, val height: Int = 0) {
    companion object {
        fun parse(r: ProtoReader): Resolution {
            var width = 0
            var height = 0
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> width = r.readInt32()
                    2 -> height = r.readInt32()
                    else -> r.skip(tag and 7)
                }
            }
            return Resolution(width, height)
        }
    }
}

data class Screen(
    val id: Long = 0,
    val title: String = "",
    val position: Point = Point(),
    val resolution: Resolution = Resolution(),
    val dpi: Point = Point()
) {
    companion object {
        fun parse(r: ProtoReader): Screen {
            var id = 0L
            var title = ""
            var position = Point()
            var resolution = Resolution()
            var dpi = Point()
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> id = r.readInt64()
                    2 -> title = r.readString()
                    3 -> position = Point.parse(r.readMessage())
                    4 -> resolution = Resolution.parse(r.readMessage())
                    5 -> dpi = Point.parse(r.readMessage())
                    else -> r.skip(tag and 7)
                }
            }
            return Screen(id, title, position, resolution, dpi)
        }
    }
}

data class ScreenList(
    val screens: List<Screen> = emptyList(),
    val currentScreen: Long = 0,
    val primaryScreen: Long = 0,
    val resolutions: List<Resolution> = emptyList()
) {
    companion object {
        fun parse(bytes: ByteArray): ScreenList {
            val r = ProtoReader(bytes)
            val screens = ArrayList<Screen>()
            var current = 0L
            var primary = 0L
            val resolutions = ArrayList<Resolution>()
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> screens.add(Screen.parse(r.readMessage()))
                    2 -> current = r.readInt64()
                    3 -> primary = r.readInt64()
                    4 -> resolutions.add(Resolution.parse(r.readMessage()))
                    else -> r.skip(tag and 7)
                }
            }
            return ScreenList(screens, current, primary, resolutions)
        }
    }
}

data class PreferredSize(val width: Int, val height: Int) {
    fun encode(): ByteArray = encodeMessage {
        writeInt32(1, width)
        writeInt32(2, height)
    }
}

data class Pause(val enable: Boolean) {
    fun encode(): ByteArray = encodeMessage { writeBool(1, enable) }
}

data class ScreenType(val type: Int = 0, val name: String = "") {
    companion object {
        fun parse(bytes: ByteArray): ScreenType {
            val r = ProtoReader(bytes)
            var type = 0
            var name = ""
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> type = r.readUInt32()
                    2 -> name = r.readString()
                    else -> r.skip(tag and 7)
                }
            }
            return ScreenType(type, name)
        }
    }
}

// ---------------------------------------------------------------------------
// Address book messages
// ---------------------------------------------------------------------------

data class InheritConfig(
    val credentials: Boolean = false,
    val desktopManage: Boolean = false,
    val desktopView: Boolean = false
) {
    fun write(w: ProtoWriter) {
        w.writeBool(1, credentials)
        w.writeBool(2, desktopManage)
        w.writeBool(3, desktopView)
    }

    companion object {
        fun parse(r: ProtoReader): InheritConfig {
            var credentials = false
            var desktopManage = false
            var desktopView = false
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> credentials = r.readBool()
                    2 -> desktopManage = r.readBool()
                    3 -> desktopView = r.readBool()
                    else -> r.skip(tag and 7)
                }
            }
            return InheritConfig(credentials, desktopManage, desktopView)
        }
    }
}

data class SessionConfig(
    val desktopManage: DesktopConfig? = null,
    val desktopView: DesktopConfig? = null
) {
    fun write(w: ProtoWriter) {
        desktopManage?.let { c -> w.writeMessage(1) { c.write(this) } }
        desktopView?.let { c -> w.writeMessage(2) { c.write(this) } }
    }

    companion object {
        fun parse(r: ProtoReader): SessionConfig {
            var manage: DesktopConfig? = null
            var view: DesktopConfig? = null
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> manage = DesktopConfig.parse(r.readMessage())
                    2 -> view = DesktopConfig.parse(r.readMessage())
                    else -> r.skip(tag and 7)
                }
            }
            return SessionConfig(manage, view)
        }
    }
}

data class Computer(
    val createTime: Long = 0,
    val modifyTime: Long = 0,
    val name: String = "",
    val comment: String = "",
    val address: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = "",
    val inherit: InheritConfig? = null,
    val sessionType: Int = 0,
    val sessionConfig: SessionConfig? = null
) {
    fun write(w: ProtoWriter) {
        w.writeInt64(1, createTime)
        w.writeInt64(2, modifyTime)
        w.writeString(4, name)
        w.writeString(5, comment)
        w.writeString(6, address)
        w.writeUInt32(7, port)
        w.writeString(8, username)
        w.writeString(9, password)
        inherit?.let { i -> w.writeMessage(12) { i.write(this) } }
        w.writeUInt32(16, sessionType)
        sessionConfig?.let { c -> w.writeMessage(17) { c.write(this) } }
    }

    companion object {
        fun parse(r: ProtoReader): Computer {
            var createTime = 0L
            var modifyTime = 0L
            var name = ""
            var comment = ""
            var address = ""
            var port = 0
            var username = ""
            var password = ""
            var inherit: InheritConfig? = null
            var sessionType = 0
            var sessionConfig: SessionConfig? = null
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> createTime = r.readInt64()
                    2 -> modifyTime = r.readInt64()
                    4 -> name = r.readString()
                    5 -> comment = r.readString()
                    6 -> address = r.readString()
                    7 -> port = r.readUInt32()
                    8 -> username = r.readString()
                    9 -> password = r.readString()
                    12 -> inherit = InheritConfig.parse(r.readMessage())
                    16 -> sessionType = r.readUInt32()
                    17 -> sessionConfig = SessionConfig.parse(r.readMessage())
                    else -> r.skip(tag and 7)
                }
            }
            return Computer(createTime, modifyTime, name, comment, address, port, username, password, inherit, sessionType, sessionConfig)
        }
    }
}

data class ComputerGroupConfig(
    val inherit: InheritConfig? = null,
    val username: String = "",
    val password: String = "",
    val sessionConfig: SessionConfig? = null
) {
    fun write(w: ProtoWriter) {
        inherit?.let { i -> w.writeMessage(1) { i.write(this) } }
        w.writeString(2, username)
        w.writeString(3, password)
        sessionConfig?.let { c -> w.writeMessage(21) { c.write(this) } }
    }

    companion object {
        fun parse(r: ProtoReader): ComputerGroupConfig {
            var inherit: InheritConfig? = null
            var username = ""
            var password = ""
            var sessionConfig: SessionConfig? = null
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> inherit = InheritConfig.parse(r.readMessage())
                    2 -> username = r.readString()
                    3 -> password = r.readString()
                    21 -> sessionConfig = SessionConfig.parse(r.readMessage())
                    else -> r.skip(tag and 7)
                }
            }
            return ComputerGroupConfig(inherit, username, password, sessionConfig)
        }
    }
}

data class ComputerGroup(
    val createTime: Long = 0,
    val modifyTime: Long = 0,
    val computers: List<Computer> = emptyList(),
    val groups: List<ComputerGroup> = emptyList(),
    val name: String = "",
    val comment: String = "",
    val expanded: Boolean = false,
    val config: ComputerGroupConfig? = null
) {
    fun write(w: ProtoWriter) {
        w.writeInt64(1, createTime)
        w.writeInt64(2, modifyTime)
        computers.forEach { c -> w.writeMessage(3) { c.write(this) } }
        groups.forEach { g -> w.writeMessage(4) { g.write(this) } }
        w.writeString(5, name)
        w.writeString(6, comment)
        w.writeBool(7, expanded)
        config?.let { c -> w.writeMessage(21) { c.write(this) } }
    }

    companion object {
        fun parse(r: ProtoReader): ComputerGroup {
            var createTime = 0L
            var modifyTime = 0L
            val computers = ArrayList<Computer>()
            val groups = ArrayList<ComputerGroup>()
            var name = ""
            var comment = ""
            var expanded = false
            var config: ComputerGroupConfig? = null
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> createTime = r.readInt64()
                    2 -> modifyTime = r.readInt64()
                    3 -> computers.add(Computer.parse(r.readMessage()))
                    4 -> groups.add(parse(r.readMessage()))
                    5 -> name = r.readString()
                    6 -> comment = r.readString()
                    7 -> expanded = r.readBool()
                    21 -> config = ComputerGroupConfig.parse(r.readMessage())
                    else -> r.skip(tag and 7)
                }
            }
            return ComputerGroup(createTime, modifyTime, computers, groups, name, comment, expanded, config)
        }
    }
}

data class AddressBookRouter(
    val address: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = ""
) {
    fun write(w: ProtoWriter) {
        w.writeString(1, address)
        w.writeUInt32(2, port)
        w.writeString(3, username)
        w.writeString(4, password)
    }

    companion object {
        fun parse(r: ProtoReader): AddressBookRouter {
            var address = ""
            var port = 0
            var username = ""
            var password = ""
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> address = r.readString()
                    2 -> port = r.readUInt32()
                    3 -> username = r.readString()
                    4 -> password = r.readString()
                    else -> r.skip(tag and 7)
                }
            }
            return AddressBookRouter(address, port, username, password)
        }
    }
}

data class AddressBookData(
    val rootGroup: ComputerGroup = ComputerGroup(),
    val enableRouter: Boolean = false,
    val router: AddressBookRouter? = null,
    val guid: String = "",
    val displayName: String = ""
) {
    fun write(w: ProtoWriter) {
        w.writeMessage(2) { rootGroup.write(this) }
        w.writeBool(4, enableRouter)
        router?.let { r -> w.writeMessage(5) { r.write(this) } }
        w.writeString(6, guid)
        w.writeString(7, displayName)
    }

    companion object {
        fun parse(bytes: ByteArray): AddressBookData {
            val r = ProtoReader(bytes)
            var root = ComputerGroup()
            var enableRouter = false
            var router: AddressBookRouter? = null
            var guid = ""
            var displayName = ""
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    2 -> root = ComputerGroup.parse(r.readMessage())
                    4 -> enableRouter = r.readBool()
                    5 -> router = AddressBookRouter.parse(r.readMessage())
                    6 -> guid = r.readString()
                    7 -> displayName = r.readString()
                    else -> r.skip(tag and 7)
                }
            }
            return AddressBookData(root, enableRouter, router, guid, displayName)
        }
    }
}

data class AddressBookFile(
    val encryptionType: Int = 0,
    val hashingSalt: ByteArray = ByteArray(0),
    val data: ByteArray = ByteArray(0)
) {
    fun encode(): ByteArray = encodeMessage {
        writeUInt32(1, encryptionType)
        writeBytes(3, hashingSalt)
        writeBytes(9, data)
    }

    companion object {
        fun parse(bytes: ByteArray): AddressBookFile {
            val r = ProtoReader(bytes)
            var encryptionType = 0
            var salt = ByteArray(0)
            var data = ByteArray(0)
            while (r.hasMore()) {
                val tag = r.readTag()
                when (tag ushr 3) {
                    1 -> encryptionType = r.readUInt32()
                    3 -> salt = r.readBytes()
                    9 -> data = r.readBytes()
                    else -> r.skip(tag and 7)
                }
            }
            return AddressBookFile(encryptionType, salt, data)
        }
    }
}
