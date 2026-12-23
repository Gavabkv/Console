package ru.gavabkv.console.video

import com.github.luben.zstd.Zstd
import ru.gavabkv.console.proto.PixelFormat
import ru.gavabkv.console.proto.Rect
import ru.gavabkv.console.proto.VideoErrorCode
import ru.gavabkv.console.proto.VideoPacket

data class DecodedFrame(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
    val dirtyRects: List<Rect>,
    val formatChanged: Boolean
)

class ZstdVideoDecoder {
    var width: Int = 0
        private set
    var height: Int = 0
        private set

    private var pixels = IntArray(0)
    private var bpp = 2
    private var currentFormat: PixelFormat? = null
    private var formatChanged = false

    private var redTable = IntArray(0)
    private var greenTable = IntArray(0)
    private var blueTable = IntArray(0)
    private var lut8 = IntArray(0)
    private var lut16 = IntArray(0)
    private var redMax = 0
    private var greenMax = 0
    private var blueMax = 0
    private var redShift = 0
    private var greenShift = 0
    private var blueShift = 0

    fun decode(packet: VideoPacket): DecodedFrame? {
        if (packet.errorCode != VideoErrorCode.OK) return null

        val format = packet.format
        if (format != null) {
            val w = format.videoRect.width
            val h = format.videoRect.height
            if (w <= 0 || h <= 0 || w > 16384 || h > 16384) return null
            val pf = format.pixelFormat ?: PixelFormat.rgb565()
            val newBpp = pf.bitsPerPixel / 8
            if (newBpp != 1 && newBpp != 2 && newBpp != 4) return null
            if (w != width || h != height || newBpp != bpp || pf != currentFormat) {
                width = w
                height = h
                pixels = IntArray(w * h)
                formatChanged = true
            }
            bpp = newBpp
            currentFormat = pf
            setupTables(pf)
        }

        if (width == 0 || height == 0) return null

        val rects = packet.dirtyRects
        if (rects.isEmpty() || packet.data.isEmpty()) return null

        var total = 0L
        for (r in rects) {
            if (r.x < 0 || r.y < 0 || r.width <= 0 || r.height <= 0 ||
                r.x + r.width > width || r.y + r.height > height
            ) {
                return null
            }
            total += r.width.toLong() * r.height * bpp
        }
        if (total <= 0 || total > 64L * 1024 * 1024) return null

        val decompressed = ByteArray(total.toInt())
        val ret = try {
            Zstd.decompress(decompressed, packet.data)
        } catch (_: Exception) {
            return null
        }
        if (ret != total) return null

        var pos = 0
        when (bpp) {
            2 -> {
                val lut = lut16
                for (r in rects) {
                    for (y in 0 until r.height) {
                        var dst = (r.y + y) * width + r.x
                        for (x in 0 until r.width) {
                            val v = (decompressed[pos].toInt() and 0xFF) or
                                ((decompressed[pos + 1].toInt() and 0xFF) shl 8)
                            pos += 2
                            pixels[dst++] = lut[v]
                        }
                    }
                }
            }
            1 -> {
                val lut = lut8
                for (r in rects) {
                    for (y in 0 until r.height) {
                        var dst = (r.y + y) * width + r.x
                        for (x in 0 until r.width) {
                            pixels[dst++] = lut[decompressed[pos++].toInt() and 0xFF]
                        }
                    }
                }
            }
            else -> {
                for (r in rects) {
                    for (y in 0 until r.height) {
                        var dst = (r.y + y) * width + r.x
                        for (x in 0 until r.width) {
                            val v = (decompressed[pos].toInt() and 0xFF) or
                                ((decompressed[pos + 1].toInt() and 0xFF) shl 8) or
                                ((decompressed[pos + 2].toInt() and 0xFF) shl 16) or
                                ((decompressed[pos + 3].toInt() and 0xFF) shl 24)
                            pos += 4
                            pixels[dst++] = v
                        }
                    }
                }
            }
        }

        val changed = formatChanged
        formatChanged = false
        return DecodedFrame(width, height, pixels, rects, changed)
    }

    private fun setupTables(pf: PixelFormat) {
        redMax = pf.redMax
        greenMax = pf.greenMax
        blueMax = pf.blueMax
        redShift = pf.redShift
        greenShift = pf.greenShift
        blueShift = pf.blueShift
        if (pf.bitsPerPixel == 32) return
        redTable = IntArray(redMax + 1) { i ->
            ((i * 255 + redMax / 2) / redMax) shl 16
        }
        greenTable = IntArray(greenMax + 1) { i ->
            ((i * 255 + greenMax / 2) / greenMax) shl 8
        }
        blueTable = IntArray(blueMax + 1) { i ->
            (i * 255 + blueMax / 2) / blueMax
        }
        when (pf.bitsPerPixel) {
            16 -> {
                lut16 = IntArray(65536) { v ->
                    0xFF000000.toInt() or
                        redTable[(v ushr redShift) and redMax] or
                        greenTable[(v ushr greenShift) and greenMax] or
                        blueTable[(v ushr blueShift) and blueMax]
                }
            }
            8 -> {
                lut8 = IntArray(256) { v ->
                    0xFF000000.toInt() or
                        redTable[(v ushr redShift) and redMax] or
                        greenTable[(v ushr greenShift) and greenMax] or
                        blueTable[(v ushr blueShift) and blueMax]
                }
            }
        }
    }
}
