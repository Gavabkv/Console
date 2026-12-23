package ru.gavabkv.console.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun SessionScreen(
    state: SessionUiState,
    controller: SessionController?,
    onDisconnect: () -> Unit,
    onBack: () -> Unit
) {
    var desktopView by remember { mutableStateOf<DesktopView?>(null) }
    var specialKeyboardVisible by remember { mutableStateOf(false) }
    var standardKeyboardVisible by remember { mutableStateOf(false) }
    var mods by remember { mutableStateOf(0) }

    val rootView = LocalView.current
    DisposableEffect(Unit) {
        rootView.keepScreenOn = true
        onDispose { rootView.keepScreenOn = false }
    }

    BackHandler {
        when {
            specialKeyboardVisible -> specialKeyboardVisible = false
            state is SessionUiState.Connected -> {
                desktopView?.hideKeyboard()
                standardKeyboardVisible = false
                onDisconnect()
            }
            else -> onBack()
        }
    }

    val frameAge by produceState(initialValue = -1L, controller) {
        while (true) {
            value = controller?.frameAgeMs() ?: -1L
            delay(200)
        }
    }
    val rtt by produceState(initialValue = -1L, controller) {
        while (true) {
            value = controller?.rttMs() ?: -1L
            delay(500)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (state is SessionUiState.Connected && controller != null) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AndroidView(
                        factory = { ctx ->
                            DesktopView(ctx).apply {
                                input = controller
                                controller.attachView(this)
                                desktopView = this
                            }
                        },
                        update = { view ->
                            view.input = controller
                        },
                        onRelease = { view ->
                            controller.detachView(view)
                            if (desktopView === view) desktopView = null
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .background(Color(0xAA000000))
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            state.computerName,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        FreshnessChip(frameAge, rtt)
                        Spacer(Modifier.width(4.dp))
                        ToolButton("Клавиши", active = specialKeyboardVisible) {
                            specialKeyboardVisible = !specialKeyboardVisible
                            if (specialKeyboardVisible) {
                                desktopView?.hideKeyboard()
                                standardKeyboardVisible = false
                            }
                        }
                        Spacer(Modifier.padding(horizontal = 2.dp))
                        ToolButton("Клав.", active = standardKeyboardVisible) {
                            if (standardKeyboardVisible) {
                                desktopView?.hideKeyboard()
                                standardKeyboardVisible = false
                            } else {
                                specialKeyboardVisible = false
                                desktopView?.showKeyboard()
                                standardKeyboardVisible = true
                            }
                        }
                        Spacer(Modifier.padding(horizontal = 2.dp))
                        ToolButton("Отключиться", active = false, accent = MaterialTheme.colorScheme.error) {
                            desktopView?.hideKeyboard()
                            standardKeyboardVisible = false
                            onDisconnect()
                        }
                    }
                }

                if (specialKeyboardVisible) {
                    fun sendKey(usb: Int) {
                        val v = desktopView ?: return
                        v.sendKeyWithModifiers(
                            usb,
                            ctrl = (mods and MOD_CTRL) != 0,
                            alt = (mods and MOD_ALT) != 0,
                            shift = (mods and MOD_SHIFT) != 0,
                            meta = (mods and MOD_META) != 0
                        )
                        mods = 0
                    }

                    SpecialKeyboard(
                        mods = mods,
                        onModsChange = { mods = it },
                        onKey = { sendKey(it) },
                        onRightClick = { desktopView?.sendRightClick() },
                        onResetZoom = { desktopView?.resetZoom() },
                        onCtrlAltDel = { desktopView?.sendCtrlAltDel() },
                        onStandardKeyboard = {
                            specialKeyboardVisible = false
                            desktopView?.showKeyboard()
                            standardKeyboardVisible = true
                        },
                        onHide = { specialKeyboardVisible = false }
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (state) {
                    is SessionUiState.Connecting -> {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(18.dp))
                        Text(
                            state.status,
                            color = Color.White,
                            fontSize = 16.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            state.computerName,
                            color = Color(0xFF9FB0C3),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(26.dp))
                        Button(onClick = onBack) { Text("Отмена") }
                    }
                    is SessionUiState.Error -> {
                        Text(
                            "Не удалось подключиться",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            state.computerName,
                            color = Color(0xFF9FB0C3),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            state.message,
                            color = Color.White,
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(26.dp))
                        Button(onClick = onBack) { Text("Назад") }
                    }
                    is SessionUiState.Connected -> {
                    }
                }
            }
        }
    }
}

@Composable
private fun FreshnessChip(ageMs: Long, rttMs: Long) {
    val pictureAgeMs = if (ageMs < 0) -1L else ageMs + if (rttMs >= 0) rttMs else 0L
    val color = when {
        pictureAgeMs < 0 -> Color(0xFF9FB0C3)
        pictureAgeMs < 500 -> Color(0xFF4CAF50)
        pictureAgeMs < 1500 -> Color(0xFFFFC107)
        else -> Color(0xFFF44336)
    }
    val ageText = if (pictureAgeMs < 0) "…" else String.format(Locale.ROOT, "%.1f с", pictureAgeMs / 1000.0)
    val text = if (rttMs >= 0) "$ageText · $rttMs мс" else ageText
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xAA000000))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text,
            color = Color.White,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun ToolButton(
    label: String,
    active: Boolean = false,
    accent: Color? = null,
    onClick: () -> Unit
) {
    val background = when {
        active -> MaterialTheme.colorScheme.primary
        else -> Color(0xFF2A323D)
    }
    val textColor = when {
        active -> MaterialTheme.colorScheme.onPrimary
        accent != null -> accent
        else -> Color.White
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
