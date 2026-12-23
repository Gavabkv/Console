package ru.gavabkv.console.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import ru.gavabkv.console.proto.MouseButton
import ru.gavabkv.console.video.CursorData
import ru.gavabkv.console.video.DecodedFrame
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

interface InputSink {
    fun sendMouse(mask: Int, x: Int, y: Int)
    fun sendKey(usbKeycode: Int, pressed: Boolean)
    fun setKeyFlags(capsLock: Boolean, numLock: Boolean)
    fun sendText(text: String)
}

class DesktopView(context: Context) : View(context) {

    var input: InputSink? = null

    private val lock = Any()
    private var bitmap: Bitmap? = null
    private var cursorBitmap: Bitmap? = null
    private var cursorData: CursorData? = null

    @Volatile
    private var remoteWidth = 0

    @Volatile
    private var remoteHeight = 0

    @Volatile
    private var lastRemoteX = 0

    @Volatile
    private var lastRemoteY = 0

    @Volatile
    private var lastSentX = -1

    @Volatile
    private var lastSentY = -1

    private data class SentPos(val x: Int, val y: Int, val time: Long)

    private val sentPositions = ArrayDeque<SentPos>()

    @Volatile
    private var lastRttMs = -1L

    @Volatile
    private var capsLock = false

    @Volatile
    private var numLock = true

    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val handler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    @Volatile
    private var mode = MODE_NONE
    private var downX = 0f
    private var downY = 0f
    private var touchpadLastX = 0f
    private var touchpadLastY = 0f
    private var cursorFracX = 0f
    private var cursorFracY = 0f

    private var lastTapUpTime = 0L
    private var lastGestureWasTap = false

    private var twoFingerStartTime = 0L
    private var twoFingerStartDist = 0f
    private var twoFingerStartZoom = 1f
    private var twoFingerRemoteX = 0f
    private var twoFingerRemoteY = 0f
    private var twoFingerLastCentroidX = 0f
    private var twoFingerLastCentroidY = 0f
    private var twoFingerMoved = false
    private var twoFingerPinching = false
    private var scrollAccum = 0f

    private val longPressRunnable = Runnable {
        if (mode == MODE_PENDING) {
            mode = MODE_CONSUMED
            lastGestureWasTap = false
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            sendMouseAt(MouseButton.RIGHT, lastRemoteX, lastRemoteY)
            sendMouseAt(MouseButton.EMPTY, lastRemoteX, lastRemoteY)
        }
    }

    private fun sendMouseAt(mask: Int, x: Int, y: Int) {
        val now = SystemClock.uptimeMillis()
        lastSentX = x
        lastSentY = y
        synchronized(lock) {
            sentPositions.addLast(SentPos(x, y, now))
            while (sentPositions.size > MAX_SENT_HISTORY) sentPositions.removeFirst()
            while (sentPositions.isNotEmpty() && now - sentPositions.first().time > SENT_HISTORY_MS) {
                sentPositions.removeFirst()
            }
        }
        input?.sendMouse(mask, x, y)
    }

    private fun isRecentSentPosition(x: Int, y: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        var matched: SentPos? = null
        synchronized(lock) {
            while (sentPositions.isNotEmpty() && now - sentPositions.first().time > SENT_HISTORY_MS) {
                sentPositions.removeFirst()
            }
            for (p in sentPositions) {
                if (abs(p.x - x) <= 2 && abs(p.y - y) <= 2) {
                    if (matched == null || p.time > matched!!.time) matched = p
                }
            }
        }
        val m = matched ?: return false
        lastRttMs = now - m.time
        return true
    }

    fun lastRttMs(): Long = lastRttMs

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        setBackgroundColor(Color.BLACK)
    }

    fun onFrame(frame: DecodedFrame) {
        synchronized(lock) {
            val current = bitmap
            if (frame.formatChanged || current == null || current.width != frame.width || current.height != frame.height) {
                val oldW = remoteWidth
                val oldH = remoteHeight
                val bmp = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888)
                bmp.setPixels(frame.pixels, 0, frame.width, 0, 0, frame.width, frame.height)
                bitmap = bmp
                remoteWidth = frame.width
                remoteHeight = frame.height
                if (oldW > 0 && oldH > 0 && (oldW != frame.width || oldH != frame.height)) {
                    lastRemoteX = (lastRemoteX.toLong() * frame.width / oldW).toInt().coerceIn(0, frame.width - 1)
                    lastRemoteY = (lastRemoteY.toLong() * frame.height / oldH).toInt().coerceIn(0, frame.height - 1)
                    if (lastSentX >= 0 && lastSentY >= 0) {
                        lastSentX = (lastSentX.toLong() * frame.width / oldW).toInt().coerceIn(0, frame.width - 1)
                        lastSentY = (lastSentY.toLong() * frame.height / oldH).toInt().coerceIn(0, frame.height - 1)
                    }
                    val rescaled = ArrayList<SentPos>(sentPositions.size)
                    for (p in sentPositions) {
                        rescaled.add(
                            SentPos(
                                (p.x.toLong() * frame.width / oldW).toInt().coerceIn(0, frame.width - 1),
                                (p.y.toLong() * frame.height / oldH).toInt().coerceIn(0, frame.height - 1),
                                p.time
                            )
                        )
                    }
                    sentPositions.clear()
                    sentPositions.addAll(rescaled)
                }
                if (lastRemoteX == 0 && lastRemoteY == 0) {
                    lastRemoteX = frame.width / 2
                    lastRemoteY = frame.height / 2
                }
            } else {
                for (r in frame.dirtyRects) {
                    current.setPixels(
                        frame.pixels,
                        r.y * frame.width + r.x,
                        frame.width,
                        r.x,
                        r.y,
                        r.width,
                        r.height
                    )
                }
            }
        }
        postInvalidate()
    }

    fun setCursor(cursor: CursorData?) {
        val bmp = cursor?.let {
            try {
                Bitmap.createBitmap(it.pixels, it.width, it.height, Bitmap.Config.ARGB_8888)
            } catch (_: Exception) {
                null
            }
        }
        synchronized(lock) {
            cursorData = cursor
            cursorBitmap = bmp
        }
        postInvalidate()
    }

    fun remoteCursorX(): Int = lastRemoteX

    fun remoteCursorY(): Int = lastRemoteY

    fun setRemoteCursor(x: Int, y: Int) {
        handler.post {
            val rw = remoteWidth
            val rh = remoteHeight
            if (rw <= 0 || rh <= 0) return@post
            val cx = x.coerceIn(0, rw - 1)
            val cy = y.coerceIn(0, rh - 1)
            if (mode != MODE_NONE && mode != MODE_CONSUMED) return@post
            if (isRecentSentPosition(cx, cy)) return@post
            if (cx == lastRemoteX && cy == lastRemoteY) return@post
            lastRemoteX = cx
            lastRemoteY = cy
            cursorFracX = 0f
            cursorFracY = 0f
            ensureCursorVisible()
            postInvalidate()
        }
    }

    fun resetZoom() {
        zoom = 1f
        panX = 0f
        panY = 0f
        postInvalidate()
    }

    fun clearFrame() {
        synchronized(lock) {
            bitmap = null
            cursorBitmap = null
            cursorData = null
            remoteWidth = 0
            remoteHeight = 0
        }
        zoom = 1f
        panX = 0f
        panY = 0f
        cursorFracX = 0f
        cursorFracY = 0f
        postInvalidate()
    }

    private fun baseScale(): Float {
        val rw = remoteWidth
        val rh = remoteHeight
        if (rw <= 0 || rh <= 0 || width <= 0 || height <= 0) return 0f
        return min(width.toFloat() / rw, height.toFloat() / rh)
    }

    private fun offsetX(bs: Float): Float {
        val rw = remoteWidth
        if (rw <= 0) return 0f
        return (width - rw * bs) / 2f
    }

    private fun offsetY(bs: Float): Float {
        val rh = remoteHeight
        if (rh <= 0) return 0f
        return (height - rh * bs) / 2f
    }

    private fun clampPan() {
        val rw = remoteWidth
        val rh = remoteHeight
        val bs = baseScale()
        if (rw <= 0 || rh <= 0 || bs <= 0f) {
            panX = 0f
            panY = 0f
            return
        }
        val ox = offsetX(bs)
        val oy = offsetY(bs)
        val scaledW = rw * bs * zoom
        val scaledH = rh * bs * zoom
        panX = if (scaledW <= width) {
            (width - scaledW) / 2f - ox
        } else {
            panX.coerceIn(width - ox - scaledW, -ox)
        }
        panY = if (scaledH <= height) {
            (height - scaledH) / 2f - oy
        } else {
            panY.coerceIn(height - oy - scaledH, -oy)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        clampPan()
    }

    override fun onDraw(canvas: Canvas) {
        synchronized(lock) {
            val bmp = bitmap
            if (bmp == null) {
                canvas.drawColor(Color.BLACK)
                return
            }
            val vw = width.toFloat()
            val vh = height.toFloat()
            if (vw <= 0f || vh <= 0f) return
            clampPan()
            val bs = baseScale()
            if (bs <= 0f) return
            val ox = offsetX(bs)
            val oy = offsetY(bs)
            canvas.drawColor(Color.BLACK)
            canvas.save()
            canvas.translate(ox + panX, oy + panY)
            canvas.scale(bs * zoom, bs * zoom)
            canvas.drawBitmap(bmp, 0f, 0f, paint)
            val cb = cursorBitmap
            val cd = cursorData
            if (cb != null && cd != null) {
                canvas.drawBitmap(
                    cb,
                    (lastRemoteX - cd.hotspotX).toFloat(),
                    (lastRemoteY - cd.hotspotY).toFloat(),
                    null
                )
            }
            canvas.restore()
        }
    }

    private fun toRemote(x: Float, y: Float): Pair<Int, Int> {
        val rw = remoteWidth
        val rh = remoteHeight
        val bs = baseScale()
        if (rw <= 0 || rh <= 0 || bs <= 0f) return 0 to 0
        val scale = bs * zoom
        val rx = ((x - offsetX(bs) - panX) / scale).toInt().coerceIn(0, rw - 1)
        val ry = ((y - offsetY(bs) - panY) / scale).toInt().coerceIn(0, rh - 1)
        return rx to ry
    }

    private fun centroidY(event: MotionEvent): Float {
        val count = min(2, event.pointerCount)
        var sum = 0f
        for (i in 0 until count) sum += event.getY(i)
        return sum / count
    }

    private fun centroidX(event: MotionEvent): Float {
        val count = min(2, event.pointerCount)
        var sum = 0f
        for (i in 0 until count) sum += event.getX(i)
        return sum / count
    }

    private fun fingerDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        return hypot(
            (event.getX(0) - event.getX(1)).toDouble(),
            (event.getY(0) - event.getY(1)).toDouble()
        ).toFloat()
    }

    private fun moveCursorBy(dxView: Float, dyView: Float, mask: Int) {
        val rw = remoteWidth
        val rh = remoteHeight
        val bs = baseScale()
        if (rw <= 0 || rh <= 0 || bs <= 0f) return
        val scale = bs * zoom
        cursorFracX += dxView / scale
        cursorFracY += dyView / scale
        val stepX = cursorFracX.toInt()
        val stepY = cursorFracY.toInt()
        cursorFracX -= stepX
        cursorFracY -= stepY
        if (stepX == 0 && stepY == 0) return
        val nx = (lastRemoteX + stepX).coerceIn(0, rw - 1)
        val ny = (lastRemoteY + stepY).coerceIn(0, rh - 1)
        if (nx == lastRemoteX) cursorFracX = 0f
        if (ny == lastRemoteY) cursorFracY = 0f
        if (nx != lastRemoteX || ny != lastRemoteY) {
            lastRemoteX = nx
            lastRemoteY = ny
            sendMouseAt(mask, nx, ny)
            ensureCursorVisible()
            postInvalidate()
        }
    }

    private fun ensureCursorVisible() {
        if (zoom <= 1.001f) return
        val rw = remoteWidth
        val rh = remoteHeight
        val bs = baseScale()
        if (rw <= 0 || rh <= 0 || bs <= 0f) return
        val scale = bs * zoom
        val sx = offsetX(bs) + panX + lastRemoteX * scale
        val sy = offsetY(bs) + panY + lastRemoteY * scale
        val marginX = width * 0.15f
        val marginY = height * 0.15f
        var dx = 0f
        var dy = 0f
        if (sx < marginX) dx = marginX - sx
        else if (sx > width - marginX) dx = (width - marginX) - sx
        if (sy < marginY) dy = marginY - sy
        else if (sy > height - marginY) dy = (height - marginY) - sy
        if (dx != 0f || dy != 0f) {
            panX += dx
            panY += dy
            clampPan()
            postInvalidate()
        }
    }

    private fun startTwoFinger(event: MotionEvent) {
        handler.removeCallbacks(longPressRunnable)
        if (mode == MODE_DRAG || mode == MODE_DRAG_PENDING) {
            sendMouseAt(MouseButton.EMPTY, lastRemoteX, lastRemoteY)
        }
        mode = MODE_TWO
        lastGestureWasTap = false
        twoFingerStartTime = SystemClock.uptimeMillis()
        twoFingerMoved = false
        twoFingerPinching = false
        twoFingerStartDist = fingerDistance(event)
        twoFingerStartZoom = zoom
        twoFingerLastCentroidX = centroidX(event)
        twoFingerLastCentroidY = centroidY(event)
        scrollAccum = 0f
        val bs = baseScale()
        if (bs > 0f) {
            val scale = bs * zoom
            twoFingerRemoteX = ((twoFingerLastCentroidX - offsetX(bs) - panX) / scale)
                .coerceIn(0f, (remoteWidth - 1).coerceAtLeast(0).toFloat())
            twoFingerRemoteY = ((twoFingerLastCentroidY - offsetY(bs) - panY) / scale)
                .coerceIn(0f, (remoteHeight - 1).coerceAtLeast(0).toFloat())
        } else {
            twoFingerRemoteX = 0f
            twoFingerRemoteY = 0f
        }
    }

    private fun updateTwoFinger(event: MotionEvent) {
        val dist = fingerDistance(event)
        val cx = centroidX(event)
        val cy = centroidY(event)
        val ratio = if (twoFingerStartDist > 1f) dist / twoFingerStartDist else 1f
        val moved = hypot((cx - twoFingerLastCentroidX).toDouble(), (cy - twoFingerLastCentroidY).toDouble())
        if (abs(ratio - 1f) > 0.05f) twoFingerPinching = true
        if (moved > 2f || abs(ratio - 1f) > 0.05f) twoFingerMoved = true
        if (twoFingerPinching || zoom > 1.001f) {
            val bs = baseScale()
            if (bs > 0f) {
                val newZoom = (twoFingerStartZoom * ratio).coerceIn(1f, MAX_ZOOM)
                panX = cx - offsetX(bs) - twoFingerRemoteX * bs * newZoom
                panY = cy - offsetY(bs) - twoFingerRemoteY * bs * newZoom
                zoom = newZoom
                clampPan()
                postInvalidate()
            }
        } else {
            val dy = cy - twoFingerLastCentroidY
            scrollAccum += dy
            if (abs(scrollAccum) >= 36f) {
                val mask = if (scrollAccum < 0f) MouseButton.WHEEL_DOWN else MouseButton.WHEEL_UP
                sendMouseAt(mask, lastRemoteX, lastRemoteY)
                scrollAccum = 0f
            }
        }
        twoFingerLastCentroidX = cx
        twoFingerLastCentroidY = cy
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (input == null || remoteWidth <= 0) return false
        if (!isFocused) requestFocus()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                touchpadLastX = event.x
                touchpadLastY = event.y
                handler.removeCallbacks(longPressRunnable)
                val now = SystemClock.uptimeMillis()
                if (lastGestureWasTap && now - lastTapUpTime < DOUBLE_TAP_TIMEOUT) {
                    mode = MODE_DRAG_PENDING
                    lastGestureWasTap = false
                    sendMouseAt(MouseButton.LEFT, lastRemoteX, lastRemoteY)
                } else {
                    mode = MODE_PENDING
                    handler.postDelayed(longPressRunnable, LONG_PRESS_TIMEOUT)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    startTwoFinger(event)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    if (mode != MODE_TWO) {
                        startTwoFinger(event)
                    } else {
                        updateTwoFinger(event)
                    }
                } else if (event.pointerCount == 1) {
                    when (mode) {
                        MODE_PENDING -> {
                            val dist = hypot((event.x - downX).toDouble(), (event.y - downY).toDouble())
                            if (dist > touchSlop) {
                                handler.removeCallbacks(longPressRunnable)
                                mode = MODE_TOUCHPAD
                                lastGestureWasTap = false
                                touchpadLastX = event.x
                                touchpadLastY = event.y
                                moveCursorBy(event.x - downX, event.y - downY, MouseButton.EMPTY)
                            }
                        }
                        MODE_TOUCHPAD -> {
                            moveCursorBy(event.x - touchpadLastX, event.y - touchpadLastY, MouseButton.EMPTY)
                            touchpadLastX = event.x
                            touchpadLastY = event.y
                        }
                        MODE_DRAG_PENDING -> {
                            val dist = hypot((event.x - downX).toDouble(), (event.y - downY).toDouble())
                            if (dist > touchSlop) {
                                mode = MODE_DRAG
                                touchpadLastX = event.x
                                touchpadLastY = event.y
                                moveCursorBy(event.x - downX, event.y - downY, MouseButton.LEFT)
                            }
                        }
                        MODE_DRAG -> {
                            moveCursorBy(event.x - touchpadLastX, event.y - touchpadLastY, MouseButton.LEFT)
                            touchpadLastX = event.x
                            touchpadLastY = event.y
                        }
                    }
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (mode == MODE_TWO) {
                    val now = SystemClock.uptimeMillis()
                    if (!twoFingerMoved && now - twoFingerStartTime < TWO_FINGER_TAP_TIMEOUT) {
                        sendMouseAt(MouseButton.RIGHT, lastRemoteX, lastRemoteY)
                        sendMouseAt(MouseButton.EMPTY, lastRemoteX, lastRemoteY)
                        mode = MODE_CONSUMED
                    } else {
                        mode = MODE_NONE
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                when (mode) {
                    MODE_PENDING -> {
                        performClick()
                        sendMouseAt(MouseButton.LEFT, lastRemoteX, lastRemoteY)
                        sendMouseAt(MouseButton.EMPTY, lastRemoteX, lastRemoteY)
                        lastTapUpTime = SystemClock.uptimeMillis()
                        lastGestureWasTap = true
                    }
                    MODE_DRAG_PENDING -> {
                        sendMouseAt(MouseButton.EMPTY, lastRemoteX, lastRemoteY)
                        lastTapUpTime = SystemClock.uptimeMillis()
                        lastGestureWasTap = true
                    }
                    MODE_DRAG -> {
                        sendMouseAt(MouseButton.EMPTY, lastRemoteX, lastRemoteY)
                        lastGestureWasTap = false
                    }
                    MODE_TOUCHPAD -> {
                        lastGestureWasTap = false
                    }
                    MODE_TWO -> {
                        lastGestureWasTap = false
                    }
                }
                mode = MODE_NONE
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                if (mode == MODE_DRAG || mode == MODE_DRAG_PENDING) {
                    sendMouseAt(MouseButton.EMPTY, lastRemoteX, lastRemoteY)
                }
                mode = MODE_NONE
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun applyKeyFlags() {
        input?.setKeyFlags(capsLock, numLock)
    }

    private fun toggleLockKey(usbKeycode: Int) {
        if (usbKeycode == KeyMap.USB_CAPS_LOCK) capsLock = !capsLock
        if (usbKeycode == KeyMap.USB_NUM_LOCK) numLock = !numLock
    }

    fun sendKeyTap(usbKeycode: Int) {
        applyKeyFlags()
        input?.sendKey(usbKeycode, true)
        input?.sendKey(usbKeycode, false)
        toggleLockKey(usbKeycode)
    }

    fun sendKeyWithModifiers(
        usbKeycode: Int,
        ctrl: Boolean,
        alt: Boolean,
        shift: Boolean,
        meta: Boolean
    ) {
        val sink = input ?: return
        applyKeyFlags()
        if (ctrl) sink.sendKey(KeyMap.USB_LEFT_CTRL, true)
        if (alt) sink.sendKey(KeyMap.USB_LEFT_ALT, true)
        if (shift) sink.sendKey(KeyMap.USB_LEFT_SHIFT, true)
        if (meta) sink.sendKey(KeyMap.USB_LEFT_META, true)
        sink.sendKey(usbKeycode, true)
        sink.sendKey(usbKeycode, false)
        if (meta) sink.sendKey(KeyMap.USB_LEFT_META, false)
        if (shift) sink.sendKey(KeyMap.USB_LEFT_SHIFT, false)
        if (alt) sink.sendKey(KeyMap.USB_LEFT_ALT, false)
        if (ctrl) sink.sendKey(KeyMap.USB_LEFT_CTRL, false)
        toggleLockKey(usbKeycode)
    }

    fun sendCtrlAltDel() {
        val sink = input ?: return
        sink.sendKey(KeyMap.USB_LEFT_CTRL, true)
        sink.sendKey(KeyMap.USB_LEFT_ALT, true)
        sink.sendKey(KeyMap.USB_DELETE, true)
        sink.sendKey(KeyMap.USB_DELETE, false)
        sink.sendKey(KeyMap.USB_LEFT_ALT, false)
        sink.sendKey(KeyMap.USB_LEFT_CTRL, false)
    }

    fun sendRightClick() {
        val sink = input ?: return
        val x = if (remoteWidth > 0) lastRemoteX else 0
        val y = if (remoteHeight > 0) lastRemoteY else 0
        sink.sendMouse(MouseButton.RIGHT, x, y)
        sink.sendMouse(MouseButton.EMPTY, x, y)
    }

    fun showKeyboard() {
        requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(windowToken, 0)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION or EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val str = text?.toString() ?: return true
                sendCommittedText(str)
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                val sink = input ?: return true
                repeat(beforeLength.coerceAtMost(64)) {
                    sink.sendKey(KeyMap.USB_BACKSPACE, true)
                    sink.sendKey(KeyMap.USB_BACKSPACE, false)
                }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0) return true
                val usb = KeyMap.fromAndroidKeyCode(event.keyCode)
                if (usb != 0) {
                    input?.sendKey(usb, event.action == KeyEvent.ACTION_DOWN)
                    return true
                }
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val ch = event.unicodeChar
                    if (ch != 0) {
                        input?.sendText(String(Character.toChars(ch)))
                    }
                }
                return true
            }

            override fun performEditorAction(actionCode: Int): Boolean {
                sendKeyTap(KeyMap.USB_ENTER)
                return true
            }
        }
    }

    private fun sendCommittedText(text: String) {
        if (text.isEmpty()) return
        val parts = text.split('\n')
        for ((index, part) in parts.withIndex()) {
            if (index > 0) sendKeyTap(KeyMap.USB_ENTER)
            if (part.isNotEmpty()) input?.sendText(part)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val usb = KeyMap.fromAndroidKeyCode(keyCode)
        if (usb == 0) return super.onKeyDown(keyCode, event)
        applyKeyFlags()
        if (KeyMap.isModifier(usb)) {
            if (event.repeatCount == 0) input?.sendKey(usb, true)
            return true
        }
        val meta = event.metaState
        val ctrl = (meta and KeyEvent.META_CTRL_ON) != 0
        val alt = (meta and KeyEvent.META_ALT_ON) != 0
        val metaKey = (meta and KeyEvent.META_META_ON) != 0
        if (!ctrl && !alt && !metaKey) {
            val ch = event.unicodeChar
            if (ch != 0 && !Character.isISOControl(ch)) {
                if (event.repeatCount == 0) input?.sendText(String(Character.toChars(ch)))
                return true
            }
        }
        if (event.repeatCount == 0) {
            input?.sendKey(usb, true)
            toggleLockKey(usb)
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val usb = KeyMap.fromAndroidKeyCode(keyCode)
        if (usb == 0) return super.onKeyUp(keyCode, event)
        applyKeyFlags()
        if (KeyMap.isModifier(usb)) {
            input?.sendKey(usb, false)
            return true
        }
        val meta = event.metaState
        val ctrl = (meta and KeyEvent.META_CTRL_ON) != 0
        val alt = (meta and KeyEvent.META_ALT_ON) != 0
        val metaKey = (meta and KeyEvent.META_META_ON) != 0
        if (!ctrl && !alt && !metaKey) {
            val ch = event.unicodeChar
            if (ch != 0 && !Character.isISOControl(ch)) {
                return true
            }
        }
        input?.sendKey(usb, false)
        return true
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(longPressRunnable)
        super.onDetachedFromWindow()
    }

    companion object {
        private const val MODE_NONE = 0
        private const val MODE_PENDING = 1
        private const val MODE_TOUCHPAD = 2
        private const val MODE_DRAG_PENDING = 3
        private const val MODE_DRAG = 4
        private const val MODE_TWO = 5
        private const val MODE_CONSUMED = 6

        private const val MAX_ZOOM = 4f
        private const val LONG_PRESS_TIMEOUT = 500L
        private const val DOUBLE_TAP_TIMEOUT = 350L
        private const val TWO_FINGER_TAP_TIMEOUT = 300L
        private const val SENT_HISTORY_MS = 30000L
        private const val MAX_SENT_HISTORY = 500
    }
}
