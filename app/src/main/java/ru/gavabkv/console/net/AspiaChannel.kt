package ru.gavabkv.console.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.gavabkv.console.crypto.Crypto
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class MessageCipher(key: ByteArray, iv: ByteArray, private val encrypt: Boolean) {
    private val key = key.copyOf()
    private val iv = iv.copyOf()

    @Synchronized
    fun process(data: ByteArray): ByteArray {
        val result = if (encrypt) {
            Crypto.chacha20Poly1305Encrypt(key, iv, data)
        } else {
            Crypto.chacha20Poly1305Decrypt(key, iv, data)
                ?: throw SecurityException("Message decryption failed")
        }
        incrementIv()
        return result
    }

    private fun incrementIv() {
        for (i in iv.indices.reversed()) {
            iv[i] = (iv[i] + 1).toByte()
            if (iv[i] != 0.toByte()) break
        }
    }
}

class AspiaChannel(private val socket: Socket, private val scope: CoroutineScope) {

    data class Incoming(val channelId: Int, val data: ByteArray)

    private sealed class Outgoing {
        class User(val channelId: Int, val data: ByteArray, val done: kotlinx.coroutines.CompletableDeferred<Unit>? = null) : Outgoing()
        class Service(val data: ByteArray) : Outgoing()
    }

    private val incoming = Channel<Incoming>(Channel.UNLIMITED)
    private val outgoing = Channel<Outgoing>(Channel.UNLIMITED)
    private val closed = AtomicBoolean(false)

    @Volatile
    private var encryptor: MessageCipher? = null

    @Volatile
    private var decryptor: MessageCipher? = null

    @Volatile
    private var channelIdSupport = false

    private var readerJob: Job? = null
    private var writerJob: Job? = null

    @Volatile
    var closeError: Throwable? = null
        private set

    fun start() {
        readerJob = scope.launch(Dispatchers.IO) { readLoop() }
        writerJob = scope.launch(Dispatchers.IO) { writeLoop() }
    }

    fun setDecryptor(cipher: MessageCipher) {
        decryptor = cipher
    }

    fun setEncryptor(cipher: MessageCipher) {
        encryptor = cipher
    }

    fun setChannelIdSupport(enable: Boolean) {
        channelIdSupport = enable
    }

    suspend fun receive(): Incoming = incoming.receive()

    fun tryReceive(): Incoming? = incoming.tryReceive().getOrNull()

    fun send(channelId: Int, data: ByteArray) {
        outgoing.trySend(Outgoing.User(channelId, data))
    }

    suspend fun sendAndWait(channelId: Int, data: ByteArray) {
        val done = kotlinx.coroutines.CompletableDeferred<Unit>()
        outgoing.send(Outgoing.User(channelId, data, done))
        done.await()
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            socket.close()
        } catch (_: Exception) {
        }
        readerJob?.cancel()
        writerJob?.cancel()
        incoming.close()
    }

    private fun fail(error: Throwable) {
        if (closed.compareAndSet(false, true)) {
            closeError = error
            try {
                socket.close()
            } catch (_: Exception) {
            }
            incoming.close(error)
            readerJob?.cancel()
            writerJob?.cancel()
        }
    }

    private suspend fun writeLoop() {
        try {
            val out = BufferedOutputStream(socket.getOutputStream(), 64 * 1024)
            for (msg in outgoing) {
                when (msg) {
                    is Outgoing.User -> {
                        val encrypted = encryptor?.process(msg.data) ?: msg.data
                        val payload = if (channelIdSupport) {
                            val p = ByteArray(encrypted.size + 2)
                            p[0] = msg.channelId.toByte()
                            p[1] = 0
                            System.arraycopy(encrypted, 0, p, 2, encrypted.size)
                            p
                        } else {
                            encrypted
                        }
                        out.write(encodeVariableSize(payload.size))
                        out.write(payload)
                        out.flush()
                        msg.done?.complete(Unit)
                    }
                    is Outgoing.Service -> {
                        out.write(msg.data)
                        out.flush()
                    }
                }
            }
        } catch (e: Exception) {
            fail(e)
        }
    }

    private suspend fun readLoop() {
        try {
            val input = BufferedInputStream(socket.getInputStream(), 256 * 1024)
            while (currentCoroutineContext().isActive) {
                val size = readVariableSize(input)
                if (size == 0) {
                    val header = readFully(input, 8)
                    val type = header[0].toInt() and 0xFF
                    val flags = header[1].toInt() and 0xFF
                    val length = (header[4].toInt() and 0xFF) or
                        ((header[5].toInt() and 0xFF) shl 8) or
                        ((header[6].toInt() and 0xFF) shl 16) or
                        ((header[7].toInt() and 0xFF) shl 24)
                    if (length < 0 || length > MAX_MESSAGE_SIZE) throw IOException("Invalid service message length")
                    val data = readFully(input, length)
                    if (type == 1 && (flags and 1) != 0) {
                        sendKeepAlivePong(data)
                    }
                    continue
                }
                if (size > MAX_MESSAGE_SIZE) throw IOException("Incoming message too big: $size")
                val payload = readFully(input, size)
                val channelId: Int
                val encrypted: ByteArray
                if (channelIdSupport) {
                    if (payload.size < 2) throw IOException("Invalid payload")
                    channelId = payload[0].toInt() and 0xFF
                    encrypted = payload.copyOfRange(2, payload.size)
                } else {
                    channelId = 0
                    encrypted = payload
                }
                val plain = decryptor?.process(encrypted) ?: encrypted
                incoming.trySend(Incoming(channelId, plain))
            }
        } catch (e: Exception) {
            fail(e)
        }
    }

    private fun sendKeepAlivePong(data: ByteArray) {
        val packet = ByteArray(1 + 8 + data.size)
        packet[0] = 0
        packet[1] = 1 // KEEP_ALIVE
        packet[2] = 0 // PONG
        packet[3] = 0
        packet[4] = 0
        packet[5] = (data.size and 0xFF).toByte()
        packet[6] = ((data.size ushr 8) and 0xFF).toByte()
        packet[7] = ((data.size ushr 16) and 0xFF).toByte()
        packet[8] = ((data.size ushr 24) and 0xFF).toByte()
        System.arraycopy(data, 0, packet, 9, data.size)
        outgoing.trySend(Outgoing.Service(packet))
    }

    companion object {
        const val MAX_MESSAGE_SIZE = 7 * 1024 * 1024

        private fun readVariableSize(input: InputStream): Int {
            var result = 0
            for (i in 0 until 4) {
                val b = input.read()
                if (b < 0) throw EOFException("Connection closed")
                if (i == 3) {
                    result = result or (b shl 21)
                    break
                }
                result = result or ((b and 0x7F) shl (7 * i))
                if ((b and 0x80) == 0) break
            }
            return result
        }

        private fun encodeVariableSize(size: Int): ByteArray {
            val out = ArrayList<Byte>(4)
            var v = size
            while (true) {
                if (out.size == 3) {
                    out.add((v and 0xFF).toByte())
                    break
                }
                val b = v and 0x7F
                v = v ushr 7
                if (v != 0) {
                    out.add((b or 0x80).toByte())
                } else {
                    out.add(b.toByte())
                    break
                }
            }
            return out.toByteArray()
        }

        private fun readFully(input: InputStream, size: Int): ByteArray {
            val out = ByteArray(size)
            var offset = 0
            while (offset < size) {
                val n = input.read(out, offset, size - offset)
                if (n < 0) throw EOFException("Connection closed")
                offset += n
            }
            return out
        }
    }
}
