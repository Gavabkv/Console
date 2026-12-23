package ru.gavabkv.console.addressbook

import ru.gavabkv.console.crypto.Crypto
import ru.gavabkv.console.net.RouterConfig
import ru.gavabkv.console.proto.AddressBookData
import ru.gavabkv.console.proto.AddressBookEncryption
import ru.gavabkv.console.proto.AddressBookFile
import ru.gavabkv.console.proto.Computer
import ru.gavabkv.console.proto.ComputerGroup
import ru.gavabkv.console.proto.ComputerGroupConfig
import ru.gavabkv.console.proto.DesktopConfig
import ru.gavabkv.console.proto.DesktopFlags
import ru.gavabkv.console.proto.InheritConfig
import ru.gavabkv.console.proto.PixelFormat
import ru.gavabkv.console.proto.SessionType
import ru.gavabkv.console.proto.VideoEncoding

class AddressBookException(message: String, val wrongPassword: Boolean = false) : Exception(message)

data class GroupNode(
    val name: String,
    val comment: String,
    val computers: List<Computer>,
    val groups: List<GroupNode>,
    val config: ComputerGroupConfig?
)

data class AddressBook(
    val name: String,
    val displayName: String,
    val enableRouter: Boolean,
    val router: RouterConfig?,
    val root: GroupNode
)

data class ResolvedComputer(
    val name: String,
    val comment: String,
    val address: String,
    val port: Int,
    val username: String,
    val password: String,
    val sessionType: Int,
    val desktopConfig: DesktopConfig,
    val isHostId: Boolean
)

object AddressBookParser {
    const val DEFAULT_HOST_PORT = 8050
    const val DEFAULT_ROUTER_PORT = 8060

    fun parse(bytes: ByteArray, password: String?): AddressBook {
        val file = try {
            AddressBookFile.parse(bytes)
        } catch (e: Exception) {
            throw AddressBookException("Файл адресной книги повреждён или имеет неизвестный формат")
        }

        val dataBytes: ByteArray = when (file.encryptionType) {
            AddressBookEncryption.NONE -> file.data
            AddressBookEncryption.CHACHA20_POLY1305 -> {
                if (password == null) {
                    throw AddressBookException("Требуется пароль", wrongPassword = false)
                }
                if (file.data.size <= 28) {
                    throw AddressBookException("Файл адресной книги повреждён")
                }
                val key = Crypto.scrypt(
                    password.toByteArray(Charsets.UTF_8),
                    file.hashingSalt,
                    16384, 8, 2, 32
                )
                val iv = file.data.copyOfRange(0, 12)
                val tagAndCipher = file.data.copyOfRange(12, file.data.size)
                val decrypted = Crypto.chacha20Poly1305Decrypt(key, iv, tagAndCipher)
                    ?: throw AddressBookException("Неверный пароль", wrongPassword = true)
                decrypted
            }
            AddressBookEncryption.XCHACHA20_POLY1305 -> {
                throw AddressBookException("Книга зашифрована устаревшим алгоритмом XChaCha20-Poly1305, который не поддерживается")
            }
            else -> throw AddressBookException("Неподдерживаемый тип шифрования адресной книги (${file.encryptionType})")
        }

        val data = try {
            AddressBookData.parse(dataBytes)
        } catch (e: Exception) {
            throw AddressBookException("Не удалось разобрать адресную книгу")
        }

        val router = if (data.enableRouter && data.router != null &&
            data.router.address.isNotEmpty() && data.router.username.isNotEmpty() && data.router.password.isNotEmpty()
        ) {
            val (host, portFromAddress) = splitHostPort(data.router.address)
            val port = when {
                data.router.port > 0 -> data.router.port
                portFromAddress > 0 -> portFromAddress
                else -> DEFAULT_ROUTER_PORT
            }
            RouterConfig(host, port, data.router.username, data.router.password)
        } else {
            null
        }

        return AddressBook(
            name = data.rootGroup.name,
            displayName = data.displayName,
            enableRouter = data.enableRouter,
            router = router,
            root = convertGroup(data.rootGroup)
        )
    }

    private fun convertGroup(group: ComputerGroup): GroupNode {
        return GroupNode(
            name = group.name,
            comment = group.comment,
            computers = group.computers,
            groups = group.groups.map { convertGroup(it) },
            config = group.config
        )
    }

    private fun splitHostPort(address: String): Pair<String, Int> {
        val trimmed = address.trim()
        if (trimmed.startsWith("[")) {
            val end = trimmed.indexOf(']')
            if (end > 0) {
                val host = trimmed.substring(1, end)
                val rest = trimmed.substring(end + 1)
                if (rest.startsWith(":")) {
                    val port = rest.substring(1).toIntOrNull() ?: 0
                    return host to port
                }
                return host to 0
            }
        }
        val firstColon = trimmed.indexOf(':')
        if (firstColon > 0 && trimmed.indexOf(':', firstColon + 1) < 0) {
            val port = trimmed.substring(firstColon + 1).toIntOrNull()
            if (port != null) {
                return trimmed.substring(0, firstColon) to port
            }
        }
        return trimmed to 0
    }

    private data class GroupDefaults(
        val username: String,
        val password: String,
        val desktopManage: DesktopConfig,
        val desktopView: DesktopConfig
    )

    private fun groupDefaults(chain: List<GroupNode>): GroupDefaults {
        var username = ""
        var password = ""
        var hasCredentials = false
        var manage: DesktopConfig? = null
        var view: DesktopConfig? = null

        for (group in chain.asReversed()) {
            val cfg = group.config ?: continue
            val inherit = cfg.inherit ?: InheritConfig()
            if (!inherit.credentials && !hasCredentials) {
                username = cfg.username
                password = cfg.password
                hasCredentials = true
            }
            if (!inherit.desktopManage && manage == null) {
                manage = cfg.sessionConfig?.desktopManage
            }
            if (!inherit.desktopView && view == null) {
                view = cfg.sessionConfig?.desktopView
            }
        }

        return GroupDefaults(
            username = username,
            password = password,
            desktopManage = manage ?: DesktopConfig.defaultManage(),
            desktopView = view ?: DesktopConfig.defaultView()
        )
    }

    fun resolve(computer: Computer, groupChain: List<GroupNode>): ResolvedComputer {
        val defaults = groupDefaults(groupChain)
        val inherit = computer.inherit ?: InheritConfig(false, false, false)

        val username = if (inherit.credentials) defaults.username else computer.username
        val password = if (inherit.credentials) defaults.password else computer.password

        var manage = computer.sessionConfig?.desktopManage
        if (inherit.desktopManage) manage = defaults.desktopManage
        if (manage == null) manage = DesktopConfig.defaultManage()

        val (host, portFromAddress) = splitHostPort(computer.address)
        val port = when {
            computer.port > 0 -> computer.port
            portFromAddress > 0 -> portFromAddress
            else -> DEFAULT_HOST_PORT
        }

        val address = host.trim()
        val isHostId = address.isNotEmpty() && address.all { it.isDigit() }

        return ResolvedComputer(
            name = computer.name,
            comment = computer.comment,
            address = address,
            port = port,
            username = username,
            password = password,
            sessionType = if (computer.sessionType == 0) SessionType.DESKTOP_MANAGE else computer.sessionType,
            desktopConfig = prepareDesktopConfig(manage),
            isHostId = isHostId
        )
    }

    /**
     * Adapts the address book desktop config to what this client supports:
     * ZSTD video with RGB565 pixels, clipboard and cursor shape enabled, audio disabled.
     */
    fun prepareDesktopConfig(source: DesktopConfig): DesktopConfig {
        val ratio = if (source.compressRatio in 1..22) source.compressRatio else 8
        return DesktopConfig(
            flags = source.flags or DesktopFlags.ENABLE_CLIPBOARD or DesktopFlags.ENABLE_CURSOR_SHAPE or
                DesktopFlags.CURSOR_POSITION,
            videoEncoding = VideoEncoding.ZSTD,
            pixelFormat = PixelFormat.rgb565(),
            updateInterval = 30,
            compressRatio = ratio,
            scaleFactor = 100,
            audioEncoding = 0
        )
    }
}
