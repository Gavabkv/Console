package ru.gavabkv.console.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

const val MOD_CTRL = 1
const val MOD_ALT = 2
const val MOD_SHIFT = 4
const val MOD_META = 8

private data class KeySpec(
    val label: String,
    val usb: Int = 0,
    val mod: Int = 0,
    val weight: Float = 1f,
    val action: (() -> Unit)? = null
)

@Composable
fun SpecialKeyboard(
    mods: Int,
    onModsChange: (Int) -> Unit,
    onKey: (Int) -> Unit,
    onRightClick: () -> Unit,
    onResetZoom: () -> Unit,
    onCtrlAltDel: () -> Unit,
    onStandardKeyboard: () -> Unit,
    onHide: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xF20B1220))
            .navigationBarsPadding()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        ScrollRow {
            SmallKey("ПКМ", onClick = onRightClick)
            SmallKey("1×", onClick = onResetZoom)
            SmallKey("Ctrl+Alt+Del", onClick = onCtrlAltDel)
            SmallKey("Клав. Android", onClick = onStandardKeyboard)
            SmallKey("Скрыть", onClick = onHide)
        }

        ScrollRow {
            SmallKey("Esc", usb = KeyMap.USB_ESC, onKey = onKey)
            val fKeys = listOf(
                "F1" to KeyMap.USB_F1, "F2" to KeyMap.USB_F2, "F3" to KeyMap.USB_F3,
                "F4" to KeyMap.USB_F4, "F5" to KeyMap.USB_F5, "F6" to KeyMap.USB_F6,
                "F7" to KeyMap.USB_F7, "F8" to KeyMap.USB_F8, "F9" to KeyMap.USB_F9,
                "F10" to KeyMap.USB_F10, "F11" to KeyMap.USB_F11, "F12" to KeyMap.USB_F12
            )
            for ((label, usb) in fKeys) {
                SmallKey(label, usb = usb, onKey = onKey)
            }
            SmallKey("PrtSc", usb = KeyMap.USB_PRINT_SCREEN, onKey = onKey)
            SmallKey("Pause", usb = KeyMap.USB_PAUSE, onKey = onKey)
            SmallKey("Ins", usb = KeyMap.USB_INSERT, onKey = onKey)
            SmallKey("Home", usb = KeyMap.USB_HOME, onKey = onKey)
            SmallKey("PgUp", usb = KeyMap.USB_PAGE_UP, onKey = onKey)
            SmallKey("Del", usb = KeyMap.USB_DELETE, onKey = onKey)
            SmallKey("End", usb = KeyMap.USB_END, onKey = onKey)
            SmallKey("PgDn", usb = KeyMap.USB_PAGE_DOWN, onKey = onKey)
        }

        ScrollRow {
            SmallKey("Tab", usb = KeyMap.USB_TAB, onKey = onKey)
            SmallKey("Caps", usb = KeyMap.USB_CAPS_LOCK, onKey = onKey)
            SmallKey("Num", usb = KeyMap.USB_NUM_LOCK, onKey = onKey)
            SmallKey("ScrLk", usb = KeyMap.USB_SCROLL_LOCK, onKey = onKey)
            SmallKey("Menu", usb = KeyMap.USB_MENU, onKey = onKey)
            SmallKey("←", usb = KeyMap.USB_LEFT, onKey = onKey)
            SmallKey("↑", usb = KeyMap.USB_UP, onKey = onKey)
            SmallKey("↓", usb = KeyMap.USB_DOWN, onKey = onKey)
            SmallKey("→", usb = KeyMap.USB_RIGHT, onKey = onKey)
        }

        val digitRow = listOf(
            KeySpec("1", KeyMap.USB_1, weight = 1f),
            KeySpec("2", KeyMap.USB_2, weight = 1f),
            KeySpec("3", KeyMap.USB_3, weight = 1f),
            KeySpec("4", KeyMap.USB_4, weight = 1f),
            KeySpec("5", KeyMap.USB_5, weight = 1f),
            KeySpec("6", KeyMap.USB_6, weight = 1f),
            KeySpec("7", KeyMap.USB_7, weight = 1f),
            KeySpec("8", KeyMap.USB_8, weight = 1f),
            KeySpec("9", KeyMap.USB_9, weight = 1f),
            KeySpec("0", KeyMap.USB_0, weight = 1f),
            KeySpec("-", KeyMap.USB_MINUS, weight = 1f),
            KeySpec("=", KeyMap.USB_EQUALS, weight = 1f),
            KeySpec("⌫", KeyMap.USB_BACKSPACE, weight = 1.6f)
        )
        WeightedRow(digitRow, onKey)

        val qRow = listOf(
            KeySpec("Q", KeyMap.USB_Q), KeySpec("W", KeyMap.USB_W), KeySpec("E", KeyMap.USB_E),
            KeySpec("R", KeyMap.USB_R), KeySpec("T", KeyMap.USB_T), KeySpec("Y", KeyMap.USB_Y),
            KeySpec("U", KeyMap.USB_U), KeySpec("I", KeyMap.USB_I), KeySpec("O", KeyMap.USB_O),
            KeySpec("P", KeyMap.USB_P), KeySpec("[", KeyMap.USB_LEFT_BRACKET),
            KeySpec("]", KeyMap.USB_RIGHT_BRACKET), KeySpec("\\", KeyMap.USB_BACKSLASH)
        )
        WeightedRow(qRow, onKey)

        val aRow = listOf(
            KeySpec("A", KeyMap.USB_A), KeySpec("S", KeyMap.USB_S), KeySpec("D", KeyMap.USB_D),
            KeySpec("F", KeyMap.USB_F), KeySpec("G", KeyMap.USB_G), KeySpec("H", KeyMap.USB_H),
            KeySpec("J", KeyMap.USB_J), KeySpec("K", KeyMap.USB_K), KeySpec("L", KeyMap.USB_L),
            KeySpec(";", KeyMap.USB_SEMICOLON), KeySpec("'", KeyMap.USB_APOSTROPHE),
            KeySpec("⏎", KeyMap.USB_ENTER, weight = 1.6f)
        )
        WeightedRow(aRow, onKey)

        val zRow = listOf(
            KeySpec("Shift", mod = MOD_SHIFT, weight = 1.6f),
            KeySpec("Z", KeyMap.USB_Z), KeySpec("X", KeyMap.USB_X), KeySpec("C", KeyMap.USB_C),
            KeySpec("V", KeyMap.USB_V), KeySpec("B", KeyMap.USB_B), KeySpec("N", KeyMap.USB_N),
            KeySpec("M", KeyMap.USB_M), KeySpec(",", KeyMap.USB_COMMA),
            KeySpec(".", KeyMap.USB_PERIOD), KeySpec("/", KeyMap.USB_SLASH),
            KeySpec("Shift", mod = MOD_SHIFT, weight = 1.6f)
        )
        WeightedRow(zRow, onKey, mods = mods, onModsChange = { onModsChange(it) })

        val bottomRow = listOf(
            KeySpec("Ctrl", mod = MOD_CTRL, weight = 1.2f),
            KeySpec("Win", mod = MOD_META, weight = 1.2f),
            KeySpec("Alt", mod = MOD_ALT, weight = 1.2f),
            KeySpec("Пробел", KeyMap.USB_SPACE, weight = 4f),
            KeySpec("Alt", mod = MOD_ALT, weight = 1.2f),
            KeySpec("Win", mod = MOD_META, weight = 1.2f),
            KeySpec("Ctrl", mod = MOD_CTRL, weight = 1.2f)
        )
        WeightedRow(bottomRow, onKey, mods = mods, onModsChange = { onModsChange(it) })
    }
}

@Composable
private fun ScrollRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
    }
}

@Composable
private fun WeightedRow(
    keys: List<KeySpec>,
    onKey: (Int) -> Unit,
    mods: Int = 0,
    onModsChange: ((Int) -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (key in keys) {
            val active = key.mod != 0 && (mods and key.mod) != 0
            KeyButton(
                label = key.label,
                active = active,
                modifier = Modifier.weight(key.weight),
                onClick = {
                    when {
                        key.mod != 0 -> onModsChange?.invoke(mods xor key.mod)
                        key.usb != 0 -> onKey(key.usb)
                        key.action != null -> key.action.invoke()
                    }
                }
            )
        }
    }
}

@Composable
private fun SmallKey(
    label: String,
    usb: Int = 0,
    onKey: ((Int) -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    KeyButton(
        label = label,
        active = false,
        modifier = Modifier.defaultMinSize(minWidth = 46.dp),
        onClick = {
            if (usb != 0 && onKey != null) onKey(usb)
            else onClick?.invoke()
        }
    )
}

@Composable
private fun KeyButton(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val background = if (active) MaterialTheme.colorScheme.primary else Color(0xFF2A323D)
    val textColor = if (active) MaterialTheme.colorScheme.onPrimary else Color.White
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
