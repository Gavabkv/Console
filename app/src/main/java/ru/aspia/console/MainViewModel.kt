package ru.aspia.console

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.aspia.console.addressbook.AddressBook
import ru.aspia.console.addressbook.AddressBookException
import ru.aspia.console.addressbook.AddressBookParser
import ru.aspia.console.addressbook.ResolvedComputer
import ru.aspia.console.net.RouterConfig
import ru.aspia.console.ui.DesktopView
import ru.aspia.console.ui.SessionController
import ru.aspia.console.ui.SessionUiState
import java.io.FileNotFoundException

data class PasswordPrompt(
    val fileName: String,
    val error: String? = null,
    val loading: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("aspia", Context.MODE_PRIVATE)

    val book = MutableStateFlow<AddressBook?>(null)
    val loading = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val passwordPrompt = MutableStateFlow<PasswordPrompt?>(null)
    val session = MutableStateFlow<SessionUiState?>(null)

    private var pendingUri: Uri? = null
    private var pendingFileName: String = ""
    private var controller: SessionController? = null
    private var openGeneration = 0

    init {
        restoreLastBook()
    }

    private fun restoreLastBook() {
        val saved = prefs.getString("last_uri", null) ?: return
        val uri = try {
            Uri.parse(saved)
        } catch (_: Exception) {
            return
        }
        val gen = openGeneration
        viewModelScope.launch {
            val bytes = try {
                readUri(uri)
            } catch (_: Exception) {
                prefs.edit().remove("last_uri").apply()
                return@launch
            }
            if (gen != openGeneration) return@launch
            pendingUri = uri
            pendingFileName = uri.lastPathSegment ?: "address.aab"
            openBytes(bytes, null, silent = true)
        }
    }

    fun openUri(uri: Uri) {
        viewModelScope.launch {
            val gen = ++openGeneration
            loading.value = true
            error.value = null
            passwordPrompt.value = null
            pendingUri = uri
            pendingFileName = uri.lastPathSegment ?: "address.aab"
            try {
                val bytes = readUri(uri)
                if (gen != openGeneration) return@launch
                openBytes(bytes, null)
            } catch (e: Exception) {
                if (gen != openGeneration) return@launch
                loading.value = false
                error.value = "Не удалось прочитать файл: ${e.message ?: "ошибка"}"
            }
        }
    }

    private suspend fun readUri(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val resolver = getApplication<Application>().contentResolver
        resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw FileNotFoundException("Файл недоступен")
    }

    private suspend fun openBytes(bytes: ByteArray, password: String?, silent: Boolean = false) {
        val gen = openGeneration
        loading.value = true
        pendingBytes = bytes
        val result = withContext(Dispatchers.Default) {
            try {
                Result.success(AddressBookParser.parse(bytes, password))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
        if (gen != openGeneration) return
        loading.value = false
        result.onSuccess { opened ->
            book.value = opened
            error.value = null
            passwordPrompt.value = null
            pendingBytes = null
            val uri = pendingUri
            if (uri != null) {
                try {
                    getApplication<Application>().contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }
                prefs.edit().putString("last_uri", uri.toString()).apply()
            }
        }.onFailure { e ->
            if (e is AddressBookException) {
                if (e.wrongPassword || e.message == "Требуется пароль") {
                    passwordPrompt.value = PasswordPrompt(
                        fileName = pendingFileName,
                        error = if (e.wrongPassword) "Неверный пароль" else null,
                        loading = false
                    )
                    return@onFailure
                }
                if (!silent) error.value = e.message ?: "Ошибка адресной книги"
                else prefs.edit().remove("last_uri").apply()
            } else {
                if (!silent) error.value = "Ошибка адресной книги: ${e.message ?: "неизвестная ошибка"}"
                else prefs.edit().remove("last_uri").apply()
            }
            passwordPrompt.value = null
        }
    }

    fun submitPassword(password: String) {
        val prompt = passwordPrompt.value ?: return
        val bytes = pendingBytes ?: return
        passwordPrompt.value = prompt.copy(loading = true, error = null)
        viewModelScope.launch {
            openBytes(bytes, password)
        }
    }

    private var pendingBytes: ByteArray? = null

    fun cancelPassword() {
        passwordPrompt.value = null
        pendingBytes = null
        pendingUri = null
    }

    fun clearError() {
        error.value = null
    }

    fun connect(computer: ResolvedComputer, router: RouterConfig?, displayName: String) {
        controller?.shutdown()
        val ctrl = SessionController(
            context = getApplication(),
            computer = computer,
            router = router,
            displayName = displayName.ifEmpty { computer.name },
            onState = { state -> session.value = state }
        )
        controller = ctrl
        session.value = SessionUiState.Connecting(computer.name, "Подключение...")
        ctrl.connect()
    }

    fun disconnect() {
        controller?.disconnect()
        controller = null
        session.value = null
    }

    fun dismissSession() {
        controller?.shutdown()
        controller = null
        session.value = null
    }

    fun syncClipboard() {
        controller?.syncClipboardFromSystem()
    }

    fun attachView(view: DesktopView) {
        controller?.attachView(view)
    }

    fun detachView(view: DesktopView) {
        controller?.detachView(view)
    }

    fun getController(): SessionController? = controller

    override fun onCleared() {
        controller?.shutdown()
        controller = null
        super.onCleared()
    }
}
