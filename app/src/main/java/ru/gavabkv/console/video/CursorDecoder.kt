package ru.gavabkv.console.video

import com.github.luben.zstd.Zstd
import ru.gavabkv.console.proto.CursorShape

data class CursorData(
    val width: Int,
    val height: Int,
    val hotspotX: Int,
    val hotspotY: Int,
    val pixels: IntArray
)

class CursorDecoder {
    private val cache = ArrayList<CursorData>()
    private var cacheSize: Int? = null

    fun decode(shape: CursorShape): CursorData? {
        val flags = shape.flags
        if (flags and FLAG_CACHE != 0) {
            val index = flags and 0x1F
            return cache.getOrNull(index)
        }

        val w = shape.width
        val h = shape.height
        if (w <= 0 || h <= 0 || w > 512 || h > 512) return null
        if (shape.data.isEmpty()) return null

        val size = w * h * 4
        val bgra = ByteArray(size)
        val ret = try {
            Zstd.decompress(bgra, shape.data)
        } catch (_: Exception) {
            return null
        }
        if (ret != size.toLong()) return null

        val pixels = IntArray(w * h)
        var p = 0
        for (i in pixels.indices) {
            val b = bgra[p].toInt() and 0xFF
            val g = bgra[p + 1].toInt() and 0xFF
            val r = bgra[p + 2].toInt() and 0xFF
            val a = bgra[p + 3].toInt() and 0xFF
            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            p += 4
        }

        val cursor = CursorData(w, h, shape.hotspotX, shape.hotspotY, pixels)

        if (flags and FLAG_RESET_CACHE != 0) {
            val newSize = flags and 0x1F
            if (newSize < 2 || newSize > 30) return null
            cacheSize = newSize
            cache.clear()
        }

        val limit = cacheSize ?: return null
        cache.add(cursor)
        if (cache.size > limit) cache.removeAt(0)
        return cursor
    }

    companion object {
        private const val FLAG_RESET_CACHE = 64
        private const val FLAG_CACHE = 128
    }
}
