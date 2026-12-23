package ru.gavabkv.console.net

import ru.gavabkv.console.crypto.Crypto
import ru.gavabkv.console.proto.ClientHello
import ru.gavabkv.console.proto.Encryption
import ru.gavabkv.console.proto.Identify
import ru.gavabkv.console.proto.ServerHello
import ru.gavabkv.console.proto.SessionChallenge
import ru.gavabkv.console.proto.SessionResponse
import ru.gavabkv.console.proto.SrpClientKeyExchange
import ru.gavabkv.console.proto.SrpIdentify
import ru.gavabkv.console.proto.SrpServerKeyExchange
import ru.gavabkv.console.proto.Version
import java.math.BigInteger

class AuthException(val kind: Kind, message: String, cause: Throwable? = null) : Exception(message, cause) {
    enum class Kind {
        NETWORK_ERROR,
        PROTOCOL_ERROR,
        VERSION_ERROR,
        ACCESS_DENIED,
        SESSION_DENIED,
        ROUTER_ERROR,
        UNKNOWN
    }

    val isAccessDenied: Boolean get() = kind == Kind.ACCESS_DENIED
}

object AspiaVersion {
    val CLIENT_VERSION = Version(2, 7, 0, 4866)
    const val MIN_SUPPORTED_MAJOR = 2
    const val MIN_SUPPORTED_MINOR = 3
}

class ClientAuthenticator(
    private val channel: AspiaChannel,
    private val username: String,
    private val password: String,
    private val sessionType: Int,
    private val displayName: String,
    private val osName: String,
    private val computerName: String,
    private val arch: String
) {
    var peerVersion: Version = Version()
        private set
    var peerOsName: String = ""
        private set
    var peerComputerName: String = ""
        private set
    var peerArch: String = ""
        private set
    var peerDisplayName: String = ""
        private set
    var sessionTypes: Int = 0
        private set

    suspend fun authenticate() {
        try {
            val clientHello = ClientHello(
                encryption = Encryption.CHACHA20_POLY1305,
                identify = Identify.SRP,
                version = AspiaVersion.CLIENT_VERSION
            )
            channel.send(0, clientHello.encode())
            val serverHello = ServerHello.parse(receive())
            if (serverHello.version != null) {
                peerVersion = serverHello.version
            }
            if (serverHello.encryption != Encryption.CHACHA20_POLY1305 &&
                serverHello.encryption != Encryption.AES256_GCM
            ) {
                throw AuthException(AuthException.Kind.PROTOCOL_ERROR, "Неподдерживаемый алгоритм шифрования")
            }
            if (serverHello.encryption == Encryption.AES256_GCM) {
                throw AuthException(AuthException.Kind.PROTOCOL_ERROR, "Сервер выбрал неподдерживаемый алгоритм шифрования")
            }

            channel.send(0, SrpIdentify(username).encode())
            val ske = SrpServerKeyExchange.parse(receive())
            if (ske.salt.isEmpty() || ske.b.isEmpty() || ske.iv.size != 12) {
                throw AuthException(AuthException.Kind.PROTOCOL_ERROR, "Некорректный ответ сервера")
            }
            val decryptIv = ske.iv

            val nBytes = Crypto.toMinimalUnsignedBytes(Crypto.toUnsignedBigInteger(ske.number))
            val gBytes = Crypto.toMinimalUnsignedBytes(Crypto.toUnsignedBigInteger(ske.generator))
            val saltBytes = Crypto.toMinimalUnsignedBytes(Crypto.toUnsignedBigInteger(ske.salt))
            val bBytes = Crypto.toMinimalUnsignedBytes(Crypto.toUnsignedBigInteger(ske.b))

            val n = BigInteger(1, nBytes)
            val g = BigInteger(1, gBytes)
            val b = BigInteger(1, bBytes)
            val nLen = nBytes.size

            val a = Crypto.toUnsignedBigInteger(Crypto.randomBytes(128))
            val bigA = g.modPow(a, n)
            if (b.mod(n).signum() == 0) {
                throw AuthException(AuthException.Kind.PROTOCOL_ERROR, "Некорректный ключ сервера")
            }

            val u = Crypto.toUnsignedBigInteger(
                Crypto.blake2b512(
                    Crypto.padLeft(Crypto.toMinimalUnsignedBytes(bigA), nLen),
                    Crypto.padLeft(bBytes, nLen)
                )
            )
            val inner = Crypto.blake2b512(
                (username.lowercase() + ":").toByteArray(Charsets.UTF_8),
                password.toByteArray(Charsets.UTF_8)
            )
            val x = Crypto.toUnsignedBigInteger(Crypto.blake2b512(saltBytes, inner))
            val k = Crypto.toUnsignedBigInteger(
                Crypto.blake2b512(Crypto.padLeft(nBytes, nLen), Crypto.padLeft(gBytes, nLen))
            )

            val gx = g.modPow(x, n)
            val base = b.subtract(k.multiply(gx).mod(n)).mod(n)
            val exponent = a.add(u.multiply(x))
            val s = base.modPow(exponent, n)
            val srpKey = Crypto.toMinimalUnsignedBytes(s)
            if (srpKey.isEmpty()) {
                throw AuthException(AuthException.Kind.PROTOCOL_ERROR, "Не удалось вычислить ключ сессии")
            }
            val sessionKey = Crypto.blake2s256(srpKey)

            val encryptIv = Crypto.randomBytes(12)
            val decryptor = MessageCipher(sessionKey, decryptIv, false)
            val encryptor = MessageCipher(sessionKey, encryptIv, true)

            // Server's next message (SessionChallenge) is already encrypted, so install decryptor first.
            channel.setDecryptor(decryptor)
            val clientKeyExchange = SrpClientKeyExchange(
                a = Crypto.toMinimalUnsignedBytes(bigA),
                iv = encryptIv
            )
            channel.sendAndWait(0, clientKeyExchange.encode())
            channel.setEncryptor(encryptor)

            val challenge = SessionChallenge.parse(receive())
            if (!peerVersion.isValid()) {
                challenge.version?.let { peerVersion = it }
            }
            if (!peerVersion.isValid()) {
                throw AuthException(AuthException.Kind.PROTOCOL_ERROR, "Сервер не передал версию")
            }
            if (peerVersion.major < AspiaVersion.MIN_SUPPORTED_MAJOR ||
                (peerVersion.major == AspiaVersion.MIN_SUPPORTED_MAJOR && peerVersion.minor < AspiaVersion.MIN_SUPPORTED_MINOR)
            ) {
                throw AuthException(
                    AuthException.Kind.VERSION_ERROR,
                    "Неподдерживаемая версия сервера: ${peerVersion.toString()}"
                )
            }

            sessionTypes = challenge.sessionTypes
            peerOsName = challenge.osName
            peerComputerName = challenge.computerName
            peerArch = challenge.arch
            peerDisplayName = challenge.displayName

            if (challenge.sessionTypes and sessionType == 0) {
                throw AuthException(
                    AuthException.Kind.SESSION_DENIED,
                    "Пользователю запрещён этот тип подключения"
                )
            }

            val response = SessionResponse(
                version = AspiaVersion.CLIENT_VERSION,
                sessionType = sessionType,
                cpuCores = Runtime.getRuntime().availableProcessors(),
                osName = osName,
                computerName = computerName,
                arch = arch,
                displayName = displayName
            )
            channel.sendAndWait(0, response.encode())

            if (peerVersion.isAtLeast(2, 6, 0)) {
                channel.setChannelIdSupport(true)
            }
        } catch (e: AuthException) {
            throw e
        } catch (e: SecurityException) {
            throw AuthException(AuthException.Kind.ACCESS_DENIED, "Неверный логин или пароль", e)
        } catch (e: Exception) {
            val closed = channel.closeError
            if (closed is SecurityException) {
                throw AuthException(AuthException.Kind.ACCESS_DENIED, "Неверный логин или пароль", closed)
            }
            throw AuthException(AuthException.Kind.NETWORK_ERROR, "Ошибка сети: ${e.message ?: "соединение разорвано"}", e)
        }
    }

    private suspend fun receive(): ByteArray {
        return try {
            channel.receive().data
        } catch (e: Exception) {
            val closed = channel.closeError
            if (closed is SecurityException) throw closed
            throw e
        }
    }
}

private fun Version.isValid(): Boolean = major != 0 || minor != 0 || patch != 0 || revision != 0
