package ru.aspia.console.net

import com.github.luben.zstd.Zstd
import com.github.luben.zstd.ZstdInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.aspia.console.proto.ClientToHost
import ru.aspia.console.proto.ClipboardEvent
import ru.aspia.console.proto.DesktopConfig
import ru.aspia.console.proto.DesktopExtension
import ru.aspia.console.proto.HostToClient
import ru.aspia.console.proto.KeyEvent
import ru.aspia.console.proto.KeyFlags
import ru.aspia.console.proto.MouseEvent
import ru.aspia.console.proto.PreferredSize
import ru.aspia.console.proto.ScreenList
import ru.aspia.console.proto.ScreenType
import ru.aspia.console.proto.TextEvent
import ru.aspia.console.proto.VideoEncoding
import ru.aspia.console.proto.VideoErrorCode
import ru.aspia.console.video.CursorData
import ru.aspia.console.video.CursorDecoder
import ru.aspia.console.video.DecodedFrame
import ru.aspia.console.video.ZstdVideoDecoder
import java.io.ByteArrayInputStream

class DesktopSession(
    private val channel: AspiaChannel,
    private val config: DesktopConfig,
    private val listener: Listener,
    private val scope: CoroutineScope,
    private val preferredWidth: Int = MAX_VIDEO_WIDTH
) {
    interface Listener {
        fun onSessionReady()
        fun onFrame(frame: DecodedFrame)
        fun onCursor(cursor: CursorData?)
        fun onCursorPosition(x: Int, y: Int) {}
        fun onClipboard(text: String)
        fun onScreenList(list: ScreenList)
        fun onVideoError(code: Int)
        fun onClosed(error: Throwable?)
    }

    private val videoDecoder = ZstdVideoDecoder()
    private val cursorDecoder = CursorDecoder()
    private var job: Job? = null

    @Volatile
    private var keyFlags = DEFAULT_KEY_FLAGS

    fun start() {
        job = scope.launch(Dispatchers.IO) { run() }
    }

    fun stop() {
        job?.cancel()
    }

    private suspend fun run() {
        try {
            while (kotlinx.coroutines.currentCoroutineContext().isActive) {
                val incoming = channel.receive()
                val message = HostToClient.parse(incoming.data)

                message.capabilities?.let { handleCapabilities(it.videoEncodings) }
                message.videoPacket?.let { handleVideo(it) }
                message.cursorShape?.let { shape ->
                    cursorDecoder.decode(shape)?.let { listener.onCursor(it) }
                }
                message.cursorPosition?.let { pos ->
                    listener.onCursorPosition(pos.x, pos.y)
                }
                message.clipboardEvent?.let { event ->
                    val text = decodeClipboard(event)
                    if (text != null) listener.onClipboard(text)
                }
                message.extension?.let { handleExtension(it.name, it.data) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            listener.onClosed(channel.closeError ?: e)
        }
    }

    private fun handleCapabilities(videoEncodings: Int) {
        if (videoEncodings and VideoEncoding.ZSTD == 0) {
            listener.onClosed(Exception("Хост не поддерживает кодирование видео ZSTD"))
            return
        }
        send(ClientToHost(config = config))
        listener.onSessionReady()
    }

    private fun handleVideo(packet: ru.aspia.console.proto.VideoPacket) {
        if (packet.errorCode != VideoErrorCode.OK) {
            listener.onVideoError(packet.errorCode)
            return
        }
        val format = packet.format
        if (format != null && format.videoRect.width > preferredWidth) {
            val newWidth = preferredWidth
            val newHeight = (format.videoRect.height.toLong() * newWidth / format.videoRect.width)
                .toInt().coerceAtLeast(1)
            sendExtension("preferred_size", PreferredSize(newWidth, newHeight).encode())
        }
        val frame = videoDecoder.decode(packet) ?: return
        listener.onFrame(frame)
    }

    private fun handleExtension(name: String, data: ByteArray) {
        when (name) {
            "select_screen" -> {
                try {
                    listener.onScreenList(ScreenList.parse(data))
                } catch (_: Exception) {
                }
            }
            "screen_type" -> {
                try {
                    ScreenType.parse(data)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun decodeClipboard(event: ClipboardEvent): String? {
        return try {
            when (event.mimeType) {
                MIME_TEXT -> String(event.data, Charsets.UTF_8)
                MIME_TEXT_ZSTD -> {
                    val bytes = ZstdInputStream(ByteArrayInputStream(event.data)).use { it.readBytes() }
                    String(bytes, Charsets.UTF_8)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun sendMouse(mask: Int, x: Int, y: Int) {
        send(ClientToHost(mouseEvent = MouseEvent(mask, x, y)))
    }

    fun setKeyFlags(capsLock: Boolean, numLock: Boolean) {
        keyFlags = (if (capsLock) KeyFlags.CAPSLOCK else 0) or
            (if (numLock) KeyFlags.NUMLOCK else 0)
    }

    fun sendKey(usbKeycode: Int, pressed: Boolean) {
        val flags = keyFlags or (if (pressed) KeyFlags.PRESSED else 0)
        send(ClientToHost(keyEvent = KeyEvent(usbKeycode, flags)))
    }

    fun sendKeyTap(usbKeycode: Int) {
        sendKey(usbKeycode, true)
        sendKey(usbKeycode, false)
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        send(ClientToHost(textEvent = TextEvent(text)))
    }

    fun sendClipboard(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size > 512) {
            val compressed = Zstd.compress(bytes, 8)
            send(ClientToHost(clipboardEvent = ClipboardEvent(MIME_TEXT_ZSTD, compressed)))
        } else {
            send(ClientToHost(clipboardEvent = ClipboardEvent(MIME_TEXT, bytes)))
        }
    }

    fun sendExtension(name: String, data: ByteArray = ByteArray(0)) {
        send(ClientToHost(extension = DesktopExtension(name, data)))
    }

    private fun send(message: ClientToHost) {
        channel.send(0, message.encode())
    }

    companion object {
        const val MIME_TEXT = "text/plain; charset=UTF-8"
        const val MIME_TEXT_ZSTD = "text/plain; charset=UTF-8; compression=ZSTD"
        const val MAX_VIDEO_WIDTH = 1280
        const val DEFAULT_KEY_FLAGS = KeyFlags.NUMLOCK
    }
}
