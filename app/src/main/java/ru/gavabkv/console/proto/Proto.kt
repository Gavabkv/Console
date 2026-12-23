package ru.gavabkv.console.proto

import java.io.ByteArrayOutputStream

class ProtoException(message: String) : Exception(message)

/**
 * Minimal protobuf wire-format reader (proto3, LITE subset).
 */
class ProtoReader(private val buf: ByteArray, private var pos: Int = 0, private val limit: Int = buf.size) {

    fun hasMore(): Boolean = pos < limit

    fun readTag(): Int {
        val tag = readVarint().toInt()
        if (tag == 0) throw ProtoException("Invalid protobuf tag")
        return tag
    }

    fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            if (pos >= limit) throw ProtoException("Truncated varint")
            val b = buf[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result
            shift += 7
            if (shift >= 64) throw ProtoException("Varint too long")
        }
    }

    fun readUInt32(): Int = readVarint().toInt()

    fun readInt32(): Int = readVarint().toInt()

    fun readInt64(): Long = readVarint()

    fun readBool(): Boolean = readVarint() != 0L

    fun readFixed64(): Long {
        if (pos + 8 > limit) throw ProtoException("Truncated fixed64")
        var v = 0L
        for (i in 0 until 8) {
            v = v or ((buf[pos + i].toLong() and 0xFF) shl (8 * i))
        }
        pos += 8
        return v
    }

    fun readBytes(): ByteArray {
        val len = readVarint().toInt()
        if (len < 0 || pos + len > limit) throw ProtoException("Truncated bytes field")
        val out = buf.copyOfRange(pos, pos + len)
        pos += len
        return out
    }

    fun readString(): String = String(readBytes(), Charsets.UTF_8)

    fun readMessage(): ProtoReader {
        val len = readVarint().toInt()
        if (len < 0 || pos + len > limit) throw ProtoException("Truncated message field")
        val r = ProtoReader(buf, pos, pos + len)
        pos += len
        return r
    }

    fun skip(wireType: Int) {
        when (wireType) {
            0 -> readVarint()
            1 -> {
                if (pos + 8 > limit) throw ProtoException("Truncated fixed64")
                pos += 8
            }
            2 -> {
                val len = readVarint().toInt()
                if (len < 0 || pos + len > limit) throw ProtoException("Truncated length-delimited field")
                pos += len
            }
            5 -> {
                if (pos + 4 > limit) throw ProtoException("Truncated fixed32")
                pos += 4
            }
            else -> throw ProtoException("Unsupported wire type $wireType")
        }
    }
}

/**
 * Minimal protobuf wire-format writer.
 */
class ProtoWriter {
    private val out = ByteArrayOutputStream(64)

    fun writeVarint(value: Long) {
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
    }

    private fun tag(field: Int, wire: Int) {
        writeVarint(((field shl 3) or wire).toLong())
    }

    fun writeUInt32(field: Int, value: Int) {
        if (value != 0) {
            tag(field, 0)
            writeVarint(value.toLong() and 0xFFFFFFFFL)
        }
    }

    fun writeInt32(field: Int, value: Int) {
        if (value != 0) {
            tag(field, 0)
            writeVarint(value.toLong())
        }
    }

    fun writeInt64(field: Int, value: Long) {
        if (value != 0L) {
            tag(field, 0)
            writeVarint(value)
        }
    }

    fun writeBool(field: Int, value: Boolean) {
        if (value) {
            tag(field, 0)
            writeVarint(1)
        }
    }

    fun writeFixed64(field: Int, value: Long) {
        tag(field, 1)
        for (i in 0 until 8) {
            out.write(((value ushr (8 * i)) and 0xFF).toInt())
        }
    }

    fun writeBytes(field: Int, value: ByteArray) {
        if (value.isEmpty()) return
        tag(field, 2)
        writeVarint(value.size.toLong())
        out.write(value)
    }

    fun writeBytesAlways(field: Int, value: ByteArray) {
        tag(field, 2)
        writeVarint(value.size.toLong())
        out.write(value)
    }

    fun writeString(field: Int, value: String) {
        if (value.isEmpty()) return
        writeBytes(field, value.toByteArray(Charsets.UTF_8))
    }

    fun writeMessage(field: Int, block: ProtoWriter.() -> Unit) {
        val w = ProtoWriter()
        w.block()
        writeBytesAlways(field, w.toByteArray())
    }

    fun toByteArray(): ByteArray = out.toByteArray()
}

fun encodeMessage(block: ProtoWriter.() -> Unit): ByteArray = ProtoWriter().apply(block).toByteArray()
