package ru.gavabkv.console.crypto

import org.bouncycastle.crypto.digests.Blake2bDigest
import org.bouncycastle.crypto.digests.Blake2sDigest
import org.bouncycastle.crypto.generators.SCrypt
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.math.ec.rfc7748.X25519
import java.math.BigInteger
import java.security.SecureRandom

object Crypto {
    private val random = SecureRandom()

    fun randomBytes(size: Int): ByteArray {
        val out = ByteArray(size)
        random.nextBytes(out)
        return out
    }

    fun blake2b512(vararg parts: ByteArray): ByteArray {
        val digest = Blake2bDigest(512)
        for (part in parts) digest.update(part, 0, part.size)
        val out = ByteArray(digest.digestSize)
        digest.doFinal(out, 0)
        return out
    }

    fun blake2s256(vararg parts: ByteArray): ByteArray {
        val digest = Blake2sDigest(256)
        for (part in parts) digest.update(part, 0, part.size)
        val out = ByteArray(digest.digestSize)
        digest.doFinal(out, 0)
        return out
    }

    /**
     * Returns tag (16 bytes) followed by ciphertext, matching Aspia's MessageEncryptor layout.
     */
    fun chacha20Poly1305Encrypt(key: ByteArray, nonce: ByteArray, plaintext: ByteArray): ByteArray {
        val cipher = ChaCha20Poly1305()
        cipher.init(true, AEADParameters(KeyParameter(key), 128, nonce, null))
        val out = ByteArray(plaintext.size + 16)
        val len = cipher.processBytes(plaintext, 0, plaintext.size, out, 0)
        val finalLen = cipher.doFinal(out, len)
        val total = len + finalLen
        val ciphertextLen = total - 16
        val mac = cipher.mac
        if (mac.size != 16 || ciphertextLen != plaintext.size) {
            throw IllegalStateException("Unexpected ChaCha20-Poly1305 output ($total, ${mac.size}, ${plaintext.size})")
        }
        val result = ByteArray(16 + ciphertextLen)
        System.arraycopy(mac, 0, result, 0, 16)
        System.arraycopy(out, 0, result, 16, ciphertextLen)
        return result
    }

    /**
     * Input is tag (16 bytes) followed by ciphertext. Returns null if authentication fails.
     */
    fun chacha20Poly1305Decrypt(key: ByteArray, nonce: ByteArray, data: ByteArray): ByteArray? {
        if (data.size < 16) return null
        val tag = data.copyOfRange(0, 16)
        val ciphertext = data.copyOfRange(16, data.size)
        val combined = ByteArray(ciphertext.size + 16)
        System.arraycopy(ciphertext, 0, combined, 0, ciphertext.size)
        System.arraycopy(tag, 0, combined, ciphertext.size, 16)
        return try {
            val cipher = ChaCha20Poly1305()
            cipher.init(false, AEADParameters(KeyParameter(key), 128, nonce, null))
            val out = ByteArray(ciphertext.size + 16)
            val len = cipher.processBytes(combined, 0, combined.size, out, 0)
            val finalLen = cipher.doFinal(out, len)
            out.copyOf(len + finalLen)
        } catch (_: Exception) {
            null
        }
    }

    fun scrypt(password: ByteArray, salt: ByteArray, n: Int = 16384, r: Int = 8, p: Int = 2, dkLen: Int = 32): ByteArray {
        return SCrypt.generate(password, salt, n, r, p, dkLen)
    }

    fun x25519KeyPair(): Pair<ByteArray, ByteArray> {
        val privateKey = ByteArray(32)
        X25519.generatePrivateKey(random, privateKey)
        val publicKey = ByteArray(32)
        X25519.generatePublicKey(privateKey, 0, publicKey, 0)
        return privateKey to publicKey
    }

    fun x25519Shared(privateKey: ByteArray, peerPublicKey: ByteArray): ByteArray {
        if (peerPublicKey.size != 32) throw IllegalArgumentException("Invalid X25519 public key size")
        val shared = ByteArray(32)
        if (!X25519.calculateAgreement(privateKey, 0, peerPublicKey, 0, shared, 0)) {
            throw IllegalStateException("X25519 agreement failed")
        }
        return shared
    }

    fun toUnsignedBigInteger(bytes: ByteArray): BigInteger = BigInteger(1, bytes)

    fun toMinimalUnsignedBytes(value: BigInteger): ByteArray {
        val bytes = value.toByteArray()
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
    }

    fun padLeft(bytes: ByteArray, length: Int): ByteArray {
        if (bytes.size == length) return bytes
        if (bytes.size > length) return bytes.copyOfRange(bytes.size - length, bytes.size)
        val out = ByteArray(length)
        System.arraycopy(bytes, 0, out, length - bytes.size, bytes.size)
        return out
    }
}
