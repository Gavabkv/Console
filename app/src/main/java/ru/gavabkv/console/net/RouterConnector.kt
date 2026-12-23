package ru.gavabkv.console.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import ru.gavabkv.console.crypto.Crypto
import ru.gavabkv.console.proto.CheckHostStatus
import ru.gavabkv.console.proto.ConnectionOffer
import ru.gavabkv.console.proto.ConnectionOfferError
import ru.gavabkv.console.proto.ConnectionRequest
import ru.gavabkv.console.proto.HostStatusValue
import ru.gavabkv.console.proto.PeerRole
import ru.gavabkv.console.proto.PeerToRelay
import ru.gavabkv.console.proto.PeerToRouter
import ru.gavabkv.console.proto.RouterSession
import ru.gavabkv.console.proto.RouterToPeer
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class RouterConfig(
    val address: String,
    val port: Int,
    val username: String,
    val password: String
)

object Tcp {
    suspend fun connect(address: String, port: Int, timeoutMs: Int = 15000): Socket = withContext(Dispatchers.IO) {
        val socket = Socket()
        try {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.connect(InetSocketAddress(address, port), timeoutMs)
            socket
        } catch (e: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            throw e
        }
    }
}

class RouterConnector(
    private val router: RouterConfig,
    private val hostId: Long,
    private val displayName: String,
    private val osName: String,
    private val computerName: String,
    private val arch: String
) {
    suspend fun connect(
        scope: CoroutineScope,
        onStatus: (String) -> Unit
    ): AspiaChannel {
        onStatus("Подключение к роутеру ${router.address}:${router.port}...")
        val routerSocket = try {
            Tcp.connect(router.address, router.port)
        } catch (e: Exception) {
            throw AuthException(
                AuthException.Kind.ROUTER_ERROR,
                "Не удалось подключиться к роутеру ${router.address}:${router.port}: ${e.message ?: "ошибка сети"}",
                e
            )
        }
        val routerChannel = AspiaChannel(routerSocket, scope)
        routerChannel.start()
        var relayChannel: AspiaChannel? = null
        try {
            val auth = ClientAuthenticator(
                channel = routerChannel,
                username = router.username,
                password = router.password,
                sessionType = RouterSession.CLIENT,
                displayName = displayName,
                osName = osName,
                computerName = computerName,
                arch = arch
            )
            try {
                auth.authenticate()
            } catch (e: AuthException) {
                val msg = when (e.kind) {
                    AuthException.Kind.ACCESS_DENIED -> "Роутер: неверный логин или пароль"
                    AuthException.Kind.SESSION_DENIED -> "Роутер запретил подключение клиента"
                    else -> "Роутер: ${e.message}"
                }
                throw AuthException(
                    if (e.kind == AuthException.Kind.ACCESS_DENIED) AuthException.Kind.ACCESS_DENIED else AuthException.Kind.ROUTER_ERROR,
                    msg,
                    e
                )
            }

            onStatus("Поиск хоста ID $hostId...")
            val req = PeerToRouter(connectionRequest = ConnectionRequest(hostId)).encode()
            routerChannel.send(0, req)

            var waitingForHost = false
            while (true) {
                if (waitingForHost) {
                    delay(5000)
                    routerChannel.send(0, PeerToRouter(checkHostStatus = CheckHostStatus(hostId)).encode())
                }
                val message = withTimeout(30_000) {
                    RouterToPeer.parse(routerChannel.receive().data)
                }
                val offer = message.connectionOffer
                val status = message.hostStatus

                if (offer != null) {
                    waitingForHost = false
                    if (offer.errorCode == ConnectionOfferError.SUCCESS && offer.peerRole == PeerRole.CLIENT) {
                        if (offer.relay == null) {
                            throw AuthException(AuthException.Kind.ROUTER_ERROR, "Роутер не передал параметры Relay")
                        }
                        onStatus("Подключение через Relay ${offer.relay.host}:${offer.relay.port}...")
                        relayChannel = connectRelay(offer, scope)
                        routerChannel.close()
                        return relayChannel
                    } else if (offer.errorCode == ConnectionOfferError.PEER_NOT_FOUND) {
                        onStatus("Хост не в сети. Ожидание хоста...")
                        waitingForHost = true
                    } else {
                        val text = when (offer.errorCode) {
                            ConnectionOfferError.ACCESS_DENIED -> "Роутер отклонил подключение: доступ запрещён"
                            ConnectionOfferError.KEY_POOL_EMPTY -> "На Relay нет свободных ключей, попробуйте позже"
                            ConnectionOfferError.UNKNOWN_ERROR -> "Роутер вернул ошибку подключения"
                            else -> "Роутер вернул ошибку подключения (${offer.errorCode})"
                        }
                        throw AuthException(AuthException.Kind.ROUTER_ERROR, text)
                    }
                } else if (status != null) {
                    if (status.status == HostStatusValue.ONLINE) {
                        waitingForHost = false
                        onStatus("Хост в сети. Подключение...")
                        routerChannel.send(0, PeerToRouter(connectionRequest = ConnectionRequest(hostId)).encode())
                    } else {
                        onStatus("Хост не в сети. Ожидание хоста...")
                        waitingForHost = true
                    }
                }
            }
        } catch (e: Exception) {
            relayChannel?.close()
            routerChannel.close()
            throw e
        }
    }

    private suspend fun connectRelay(offer: ConnectionOffer, scope: CoroutineScope): AspiaChannel {
        val relay = offer.relay ?: throw AuthException(AuthException.Kind.ROUTER_ERROR, "Нет параметров Relay")
        val key = relay.key ?: throw AuthException(AuthException.Kind.ROUTER_ERROR, "Нет ключа Relay")
        if (key.type != 1 || key.encryption != 1) {
            throw AuthException(AuthException.Kind.ROUTER_ERROR, "Неподдерживаемый тип ключа Relay")
        }
        if (key.publicKey.size != 32 || key.iv.size != 12) {
            throw AuthException(AuthException.Kind.ROUTER_ERROR, "Некорректный ключ Relay")
        }
        if (relay.secret.isEmpty()) {
            throw AuthException(AuthException.Kind.ROUTER_ERROR, "Relay не передал секрет")
        }
        val socket = try {
            Tcp.connect(relay.host, relay.port)
        } catch (e: Exception) {
            throw AuthException(
                AuthException.Kind.ROUTER_ERROR,
                "Не удалось подключиться к Relay ${relay.host}:${relay.port}: ${e.message ?: "ошибка сети"}",
                e
            )
        }
        try {
            val (privateKey, publicKey) = Crypto.x25519KeyPair()
            val shared = Crypto.x25519Shared(privateKey, key.publicKey)
            val sessionKey = Crypto.blake2s256(shared)
            val encryptedSecret = Crypto.chacha20Poly1305Encrypt(sessionKey, key.iv, relay.secret)
            val message = PeerToRelay(key.keyId, publicKey, encryptedSecret).encode()
            val length = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(message.size).array()
            val out = socket.getOutputStream()
            out.write(length)
            out.write(message)
            out.flush()
        } catch (e: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            throw AuthException(AuthException.Kind.ROUTER_ERROR, "Ошибка подключения к Relay: ${e.message}", e)
        }
        val channel = AspiaChannel(socket, scope)
        channel.start()
        return channel
    }
}
