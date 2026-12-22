package ru.aspia.console

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import ru.aspia.console.ui.AddressBookScreen
import ru.aspia.console.ui.AspiaTheme
import ru.aspia.console.ui.PasswordDialog
import ru.aspia.console.ui.SessionScreen

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val openBookLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.openUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            AspiaTheme {
                val book by viewModel.book.collectAsState()
                val loading by viewModel.loading.collectAsState()
                val error by viewModel.error.collectAsState()
                val passwordPrompt by viewModel.passwordPrompt.collectAsState()
                val session by viewModel.session.collectAsState()

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val currentSession = session
                    if (currentSession != null) {
                        SessionScreen(
                            state = currentSession,
                            controller = viewModel.getController(),
                            onDisconnect = { viewModel.disconnect() },
                            onBack = { viewModel.dismissSession() }
                        )
                    } else {
                        AddressBookScreen(
                            book = book,
                            loading = loading,
                            error = error,
                            onOpenFile = { openBookLauncher.launch(arrayOf("*/*")) },
                            onDismissError = { viewModel.clearError() },
                            onConnect = { computer ->
                                viewModel.connect(computer, book?.router, book?.displayName ?: "")
                            }
                        )
                    }
                }

                passwordPrompt?.let { prompt ->
                    PasswordDialog(
                        prompt = prompt,
                        onSubmit = { viewModel.submitPassword(it) },
                        onCancel = { viewModel.cancelPassword() }
                    )
                }
            }
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.syncClipboard()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) viewModel.syncClipboard()
    }

    private fun handleIntent(intent: Intent?) {
        val uriString = intent?.getStringExtra("open_uri") ?: return
        try {
            viewModel.openUri(Uri.parse(uriString))
        } catch (_: Exception) {
        }
    }
}
