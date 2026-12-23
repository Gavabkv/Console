package ru.gavabkv.console.ui

import android.view.KeyEvent

object KeyMap {
    const val USB_A = 0x070004
    const val USB_B = 0x070005
    const val USB_C = 0x070006
    const val USB_D = 0x070007
    const val USB_E = 0x070008
    const val USB_F = 0x070009
    const val USB_G = 0x07000A
    const val USB_H = 0x07000B
    const val USB_I = 0x07000C
    const val USB_J = 0x07000D
    const val USB_K = 0x07000E
    const val USB_L = 0x07000F
    const val USB_M = 0x070010
    const val USB_N = 0x070011
    const val USB_O = 0x070012
    const val USB_P = 0x070013
    const val USB_Q = 0x070014
    const val USB_R = 0x070015
    const val USB_S = 0x070016
    const val USB_T = 0x070017
    const val USB_U = 0x070018
    const val USB_V = 0x070019
    const val USB_W = 0x07001A
    const val USB_X = 0x07001B
    const val USB_Y = 0x07001C
    const val USB_Z = 0x07001D
    const val USB_1 = 0x07001E
    const val USB_2 = 0x07001F
    const val USB_3 = 0x070020
    const val USB_4 = 0x070021
    const val USB_5 = 0x070022
    const val USB_6 = 0x070023
    const val USB_7 = 0x070024
    const val USB_8 = 0x070025
    const val USB_9 = 0x070026
    const val USB_0 = 0x070027
    const val USB_ENTER = 0x070028
    const val USB_ESC = 0x070029
    const val USB_BACKSPACE = 0x07002A
    const val USB_TAB = 0x07002B
    const val USB_SPACE = 0x07002C
    const val USB_MINUS = 0x07002D
    const val USB_EQUALS = 0x07002E
    const val USB_LEFT_BRACKET = 0x07002F
    const val USB_RIGHT_BRACKET = 0x070030
    const val USB_BACKSLASH = 0x070031
    const val USB_SEMICOLON = 0x070033
    const val USB_APOSTROPHE = 0x070034
    const val USB_GRAVE = 0x070035
    const val USB_COMMA = 0x070036
    const val USB_PERIOD = 0x070037
    const val USB_SLASH = 0x070038
    const val USB_CAPS_LOCK = 0x070039
    const val USB_F1 = 0x07003A
    const val USB_F2 = 0x07003B
    const val USB_F3 = 0x07003C
    const val USB_F4 = 0x07003D
    const val USB_F5 = 0x07003E
    const val USB_F6 = 0x07003F
    const val USB_F7 = 0x070040
    const val USB_F8 = 0x070041
    const val USB_F9 = 0x070042
    const val USB_F10 = 0x070043
    const val USB_F11 = 0x070044
    const val USB_F12 = 0x070045
    const val USB_PRINT_SCREEN = 0x070046
    const val USB_SCROLL_LOCK = 0x070047
    const val USB_PAUSE = 0x070048
    const val USB_INSERT = 0x070049
    const val USB_HOME = 0x07004A
    const val USB_PAGE_UP = 0x07004B
    const val USB_DELETE = 0x07004C
    const val USB_END = 0x07004D
    const val USB_PAGE_DOWN = 0x07004E
    const val USB_RIGHT = 0x07004F
    const val USB_LEFT = 0x070050
    const val USB_DOWN = 0x070051
    const val USB_UP = 0x070052
    const val USB_NUM_LOCK = 0x070053
    const val USB_MENU = 0x070065
    const val USB_LEFT_CTRL = 0x0700E0
    const val USB_LEFT_SHIFT = 0x0700E1
    const val USB_LEFT_ALT = 0x0700E2
    const val USB_LEFT_META = 0x0700E3

    fun fromAndroidKeyCode(keyCode: Int): Int = when (keyCode) {
        KeyEvent.KEYCODE_A -> 0x070004
        KeyEvent.KEYCODE_B -> 0x070005
        KeyEvent.KEYCODE_C -> 0x070006
        KeyEvent.KEYCODE_D -> 0x070007
        KeyEvent.KEYCODE_E -> 0x070008
        KeyEvent.KEYCODE_F -> 0x070009
        KeyEvent.KEYCODE_G -> 0x07000A
        KeyEvent.KEYCODE_H -> 0x07000B
        KeyEvent.KEYCODE_I -> 0x07000C
        KeyEvent.KEYCODE_J -> 0x07000D
        KeyEvent.KEYCODE_K -> 0x07000E
        KeyEvent.KEYCODE_L -> 0x07000F
        KeyEvent.KEYCODE_M -> 0x070010
        KeyEvent.KEYCODE_N -> 0x070011
        KeyEvent.KEYCODE_O -> 0x070012
        KeyEvent.KEYCODE_P -> 0x070013
        KeyEvent.KEYCODE_Q -> 0x070014
        KeyEvent.KEYCODE_R -> 0x070015
        KeyEvent.KEYCODE_S -> 0x070016
        KeyEvent.KEYCODE_T -> 0x070017
        KeyEvent.KEYCODE_U -> 0x070018
        KeyEvent.KEYCODE_V -> 0x070019
        KeyEvent.KEYCODE_W -> 0x07001A
        KeyEvent.KEYCODE_X -> 0x07001B
        KeyEvent.KEYCODE_Y -> 0x07001C
        KeyEvent.KEYCODE_Z -> 0x07001D
        KeyEvent.KEYCODE_1 -> 0x07001E
        KeyEvent.KEYCODE_2 -> 0x07001F
        KeyEvent.KEYCODE_3 -> 0x070020
        KeyEvent.KEYCODE_4 -> 0x070021
        KeyEvent.KEYCODE_5 -> 0x070022
        KeyEvent.KEYCODE_6 -> 0x070023
        KeyEvent.KEYCODE_7 -> 0x070024
        KeyEvent.KEYCODE_8 -> 0x070025
        KeyEvent.KEYCODE_9 -> 0x070026
        KeyEvent.KEYCODE_0 -> 0x070027
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> USB_ENTER
        KeyEvent.KEYCODE_DEL -> USB_BACKSPACE
        KeyEvent.KEYCODE_TAB -> USB_TAB
        KeyEvent.KEYCODE_SPACE -> USB_SPACE
        KeyEvent.KEYCODE_MINUS -> 0x07002D
        KeyEvent.KEYCODE_EQUALS -> 0x07002E
        KeyEvent.KEYCODE_LEFT_BRACKET -> 0x07002F
        KeyEvent.KEYCODE_RIGHT_BRACKET -> 0x070030
        KeyEvent.KEYCODE_BACKSLASH -> 0x070031
        KeyEvent.KEYCODE_SEMICOLON -> 0x070033
        KeyEvent.KEYCODE_APOSTROPHE -> 0x070034
        KeyEvent.KEYCODE_GRAVE -> 0x070035
        KeyEvent.KEYCODE_COMMA -> 0x070036
        KeyEvent.KEYCODE_PERIOD -> 0x070037
        KeyEvent.KEYCODE_SLASH -> 0x070038
        KeyEvent.KEYCODE_ESCAPE -> USB_ESC
        KeyEvent.KEYCODE_FORWARD_DEL -> USB_DELETE
        KeyEvent.KEYCODE_INSERT -> 0x070049
        KeyEvent.KEYCODE_MOVE_HOME -> 0x07004A
        KeyEvent.KEYCODE_PAGE_UP -> 0x07004B
        KeyEvent.KEYCODE_MOVE_END -> 0x07004D
        KeyEvent.KEYCODE_PAGE_DOWN -> 0x07004E
        KeyEvent.KEYCODE_DPAD_RIGHT -> USB_RIGHT
        KeyEvent.KEYCODE_DPAD_LEFT -> USB_LEFT
        KeyEvent.KEYCODE_DPAD_DOWN -> USB_DOWN
        KeyEvent.KEYCODE_DPAD_UP -> USB_UP
        KeyEvent.KEYCODE_F1 -> 0x07003A
        KeyEvent.KEYCODE_F2 -> 0x07003B
        KeyEvent.KEYCODE_F3 -> 0x07003C
        KeyEvent.KEYCODE_F4 -> 0x07003D
        KeyEvent.KEYCODE_F5 -> 0x07003E
        KeyEvent.KEYCODE_F6 -> 0x07003F
        KeyEvent.KEYCODE_F7 -> 0x070040
        KeyEvent.KEYCODE_F8 -> 0x070041
        KeyEvent.KEYCODE_F9 -> 0x070042
        KeyEvent.KEYCODE_F10 -> 0x070043
        KeyEvent.KEYCODE_F11 -> 0x070044
        KeyEvent.KEYCODE_F12 -> 0x070045
        KeyEvent.KEYCODE_CTRL_LEFT -> USB_LEFT_CTRL
        KeyEvent.KEYCODE_SHIFT_LEFT -> USB_LEFT_SHIFT
        KeyEvent.KEYCODE_ALT_LEFT -> USB_LEFT_ALT
        KeyEvent.KEYCODE_META_LEFT -> USB_LEFT_META
        KeyEvent.KEYCODE_CTRL_RIGHT -> 0x0700E4
        KeyEvent.KEYCODE_SHIFT_RIGHT -> 0x0700E5
        KeyEvent.KEYCODE_ALT_RIGHT -> 0x0700E6
        KeyEvent.KEYCODE_META_RIGHT -> 0x0700E7
        KeyEvent.KEYCODE_MENU -> 0x070065
        KeyEvent.KEYCODE_CAPS_LOCK -> USB_CAPS_LOCK
        KeyEvent.KEYCODE_NUM_LOCK -> USB_NUM_LOCK
        KeyEvent.KEYCODE_SYSRQ -> USB_PRINT_SCREEN
        KeyEvent.KEYCODE_SCROLL_LOCK -> USB_SCROLL_LOCK
        KeyEvent.KEYCODE_BREAK -> USB_PAUSE
        else -> 0
    }

    fun isModifier(usbKeycode: Int): Boolean {
        return usbKeycode in 0x0700E0..0x0700E7
    }
}
