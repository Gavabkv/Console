package ru.gavabkv.console.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.gavabkv.console.addressbook.ResolvedComputer
import ru.gavabkv.console.net.AspiaChannel
import ru.gavabkv.console.net.AuthException
import ru.gavabkv.console.net.ClientAuthenticator
import ru.gavabkv.console.net.DesktopSession
import ru.gavabkv.console.net.RouterConfig
import ru.gavabkv.console.net.RouterConnector
import ru.gavabkv.console.net.Tcp
import ru.gavabkv.console.proto.Rect
import ru.gavabkv.console.proto.ScreenList
import ru.gavabkv.console.proto.SessionType
import ru.gavabkv.console.video.CursorData
import ru.gavabkv.console.video.DecodedFrame

sealed class SessionUiState {
    abstract val computerName: String
    data class Connecting(override val computerName: String, val status: String) : SessionUiState()
    data class Connected(override val computerName: String) : SessionUiState()
    data class Error(override val computerName: String, val message: String) : SessionUiState()
}

class SessionController(
    private val context: Context,
    private val computer: ResolvedComputer,
    private val router: RouterConfig?,
    private val onState: (SessionUiState) -> Unit
) : InputSink {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var channel: AspiaChannel? = null

    @Volatile
    private var session: DesktopSession? = null

    @Volatile
    private var view: DesktopView? = null

    @Volatile
    private var closedByUser = false

    @Volatile
    private var connected = false

    @Volatile
    private var lastFrameTime = 0L

    private var clipboardManager: ClipboardManager? = null
    private var clipboardListener: ClipboardManager.OnPrimaryClipChangedListener? = null

    @Volatile
    private var lastClipboardText: String? = null

    @Volatile
    private var injectingClipboard = false

    private val screenList = ArrayList<ScreenList>()
    private val frameLock = Any()
    private var pendingFirstFrame: DecodedFrame? = null
    @Volatile
    private var lastFrameRef: DecodedFrame? = null
    private var lastCursor: CursorData? = null
    private var lastCursorX = -1
    private var lastCursorY = -1
    private var hasCursorPosition = false
    private var savedCursorX = -1
    private var savedCursorY = -1
    private var hasSavedCursor = false

    fun attachView(v: DesktopView) {
        view = v
        val pending: DecodedFrame?
        synchronized(frameLock) {
            pending = pendingFirstFrame
            pendingFirstFrame = null
        }
        if (pending != null) v.onFrame(pending)
        lastCursor?.let { v.setCursor(it) }
        if (hasSavedCursor) {
            v.setRemoteCursor(savedCursorX, savedCursorY)
        } else if (hasCursorPosition) {
            v.setRemoteCursor(lastCursorX, lastCursorY)
        }
    }

    fun detachView(v: DesktopView) {
        if (view === v) {
            view = null
            val cx = v.remoteCursorX()
            val cy = v.remoteCursorY()
            if (cx >= 0 && cy >= 0) {
                savedCursorX = cx
                savedCursorY = cy
                hasSavedCursor = true
            }
            val f = lastFrameRef
            if (f != null) {
                synchronized(frameLock) {
                    if (pendingFirstFrame == null) {
                        pendingFirstFrame = DecodedFrame(
                            width = f.width,
                            height = f.height,
                            pixels = f.pixels.copyOf(),
                            dirtyRects = listOf(Rect(0, 0, f.width, f.height)),
                            formatChanged = true
                        )
                    }
                }
            }
        }
    }

    fun connect() {
        scope.launch {
            try {
                postState(SessionUiState.Connecting(computer.name, "Подключение..."))
                val ch: AspiaChannel = if (computer.isHostId) {
                    val hostId = computer.address.toLongOrNull()
                        ?: throw AuthException(AuthException.Kind.ROUTER_ERROR, "Некорректный ID хоста: ${computer.address}")
                    val r = router ?: throw AuthException(
                        AuthException.Kind.ROUTER_ERROR,
                        "Для подключения по ID не настроен роутер в адресной книге"
                    )
                    val connector = RouterConnector(
                        router = r,
                        hostId = hostId,
                        displayName = deviceDisplayName(),
                        osName = osName(),
                        computerName = computerName(),
                        arch = arch()
                    )
                    connector.connect(scope) { status ->
                        postState(SessionUiState.Connecting(computer.name, status))
                    }
                } else {
                    postState(SessionUiState.Connecting(computer.name, "Подключение к ${computer.address}:${computer.port}..."))
                    val socket = try {
                        Tcp.connect(computer.address, computer.port)
                    } catch (e: Exception) {
                        throw AuthException(
                            AuthException.Kind.NETWORK_ERROR,
                            "Не удалось подключиться к ${computer.address}:${computer.port}: ${e.message ?: "ошибка сети"}",
                            e
                        )
                    }
                    AspiaChannel(socket, scope).also { it.start() }
                }

                channel = ch
                postState(SessionUiState.Connecting(computer.name, "Аутентификация..."))
                val authenticator = ClientAuthenticator(
                    channel = ch,
                    username = computer.username,
                    password = computer.password,
                    sessionType = SessionType.DESKTOP_MANAGE,
                    displayName = deviceDisplayName(),
                    osName = osName(),
                    computerName = computerName(),
                    arch = arch()
                )
                authenticator.authenticate()

                postState(SessionUiState.Connecting(computer.name, "Запуск сеанса..."))
                val desktop = DesktopSession(
                    channel = ch,
                    config = computer.desktopConfig,
                    listener = object : DesktopSession.Listener {
                        override fun onSessionReady() {
                            connected = true
                            postState(SessionUiState.Connected(computer.name))
                            startClipboardMonitor()
                        }

                        override fun onFrame(frame: DecodedFrame) {
                            lastFrameTime = SystemClock.elapsedRealtime()
                            lastFrameRef = frame
                            val v = view
                            if (v != null) {
                                v.onFrame(frame)
                            } else {
                                synchronized(frameLock) {
                                    if (pendingFirstFrame == null) {
                                        pendingFirstFrame = frame.copy(pixels = frame.pixels.copyOf())
                                    }
                                }
                            }
                        }

                        override fun onCursor(cursor: CursorData?) {
                            lastCursor = cursor
                            view?.setCursor(cursor)
                        }

                        override fun onCursorPosition(x: Int, y: Int) {
                            lastCursorX = x
                            lastCursorY = y
                            hasCursorPosition = true
                            view?.setRemoteCursor(x, y)
                        }

                        override fun onClipboard(text: String) {
                            mainHandler.post { applyRemoteClipboard(text) }
                        }

                        override fun onScreenList(list: ScreenList) {
                            synchronized(screenList) { screenList.add(list) }
                        }

                        override fun onVideoError(code: Int) {
                        }

                        override fun onClosed(error: Throwable?) {
                            if (!closedByUser) {
                                val text = when {
                                    error == null -> "Соединение закрыто"
                                    error.message != null -> "Соединение разорвано: ${error.message}"
                                    else -> "Соединение разорвано"
                                }
                                postState(SessionUiState.Error(computer.name, text))
                            }
                            closeInternal()
                        }
                    },
                    scope = scope
                )
                session = desktop
                desktop.start()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthException) {
                if (!closedByUser) {
                    postState(SessionUiState.Error(computer.name, e.message ?: "Ошибка подключения"))
                }
                closeInternal()
            } catch (e: Exception) {
                if (!closedByUser) {
                    postState(SessionUiState.Error(computer.name, "Ошибка подключения: ${e.message ?: "неизвестная ошибка"}"))
                }
                closeInternal()
            }
        }
    }

    fun disconnect() {
        closedByUser = true
        closeInternal()
    }

    fun shutdown() {
        closedByUser = true
        closeInternal()
    }

    private fun closeInternal() {
        connected = false
        session?.stop()
        session = null
        channel?.close()
        channel = null
        stopClipboardMonitor()
        view?.clearFrame()
        scope.cancel()
    }

    private fun postState(state: SessionUiState) {
        mainHandler.post { onState(state) }
    }

    private fun startClipboardMonitor() {
        mainHandler.post {
            if (!connected) return@post
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return@post
            if (clipboardListener != null) return@post
            clipboardManager = cm
            val listener = ClipboardManager.OnPrimaryClipChangedListener {
                if (injectingClipboard) return@OnPrimaryClipChangedListener
                val text = readClipboardText(cm) ?: return@OnPrimaryClipChangedListener
                if (text == lastClipboardText) return@OnPrimaryClipChangedListener
                lastClipboardText = text
                session?.sendClipboard(text)
            }
            clipboardListener = listener
            try {
                cm.addPrimaryClipChangedListener(listener)
            } catch (_: Exception) {
            }
            syncClipboardNow()
        }
    }

    fun syncClipboardFromSystem() {
        mainHandler.post { syncClipboardNow() }
    }

    private fun syncClipboardNow() {
        if (!connected) return
        val cm = clipboardManager ?: return
        if (injectingClipboard) return
        val text = readClipboardText(cm) ?: return
        if (text == lastClipboardText) return
        lastClipboardText = text
        session?.sendClipboard(text)
    }

    private fun stopClipboardMonitor() {
        mainHandler.post {
            val cm = clipboardManager
            val listener = clipboardListener
            if (cm != null && listener != null) {
                try {
                    cm.removePrimaryClipChangedListener(listener)
                } catch (_: Exception) {
                }
            }
            clipboardListener = null
            clipboardManager = null
        }
    }

    private fun readClipboardText(cm: ClipboardManager): String? {
        return try {
            val clip = cm.primaryClip ?: return null
            if (clip.itemCount == 0) return null
            clip.getItemAt(0).coerceToText(context)?.toString()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun applyRemoteClipboard(text: String) {
        val cm = clipboardManager ?: return
        if (text == lastClipboardText) return
        lastClipboardText = text
        injectingClipboard = true
        try {
            cm.setPrimaryClip(ClipData.newPlainText("Консоль", text))
        } catch (_: Exception) {
        }
        mainHandler.postDelayed({ injectingClipboard = false }, 300)
    }

    override fun sendMouse(mask: Int, x: Int, y: Int) {
        session?.sendMouse(mask, x, y)
    }

    override fun sendKey(usbKeycode: Int, pressed: Boolean) {
        session?.sendKey(usbKeycode, pressed)
    }

    override fun setKeyFlags(capsLock: Boolean, numLock: Boolean) {
        session?.setKeyFlags(capsLock, numLock)
    }

    fun frameAgeMs(): Long {
        val t = lastFrameTime
        if (t == 0L) return -1L
        return SystemClock.elapsedRealtime() - t
    }

    fun rttMs(): Long = view?.lastRttMs() ?: -1L

    override fun sendText(text: String) {
        session?.sendText(text)
    }

    private fun osName(): String = "Android ${Build.VERSION.RELEASE}"

    private fun computerName(): String = Build.MODEL.ifEmpty { "Android" }

    private fun deviceDisplayName(): String {
        val name = try {
            Settings.Global.getString(context.contentResolver, "device_name")
        } catch (_: Exception) {
            null
        }
        return name?.takeIf { it.isNotBlank() } ?: computerName()
    }

    private fun arch(): String {
        val abi = if (Build.SUPPORTED_ABIS.isNotEmpty()) Build.SUPPORTED_ABIS[0] else ""
        return when {
            abi.startsWith("arm64") -> "arm64"
            abi.startsWith("armeabi") -> "arm"
            abi.startsWith("x86_64") -> "x86_64"
            abi.startsWith("x86") -> "x86"
            else -> "arm64"
        }
    }
}
