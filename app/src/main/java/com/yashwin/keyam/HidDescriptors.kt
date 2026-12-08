package com.yashwin.keyam

object HidDescriptors {
    const val MOUSE_REPORT_ID = 1
    const val KEYBOARD_REPORT_ID = 2
    const val CONSUMER_REPORT_ID = 3

    const val MOD_CTRL: Byte = 0x01
    const val MOD_SHIFT: Byte = 0x02
    const val MOD_ALT: Byte = 0x04
    const val MOD_GUI: Byte = 0x08 // Windows / Super key

    // Common keyboard HID usages
    const val KEY_ENTER: Byte = 0x28
    const val KEY_ESC: Byte = 0x29
    const val KEY_BACKSPACE: Byte = 0x2A
    const val KEY_TAB: Byte = 0x2B
    const val KEY_SPACE: Byte = 0x2C
    const val KEY_F11: Byte = 0x44
    const val KEY_PGUP: Byte = 0x4B
    const val KEY_PGDN: Byte = 0x4E
    const val KEY_RIGHT: Byte = 0x4F
    const val KEY_LEFT: Byte = 0x50
    const val KEY_DOWN: Byte = 0x51
    const val KEY_UP: Byte = 0x52

    // Standard 16-bit USB HID Consumer Control usages (Report ID 3)
    const val MEDIA_PLAY_PAUSE = 0x00CD
    const val MEDIA_NEXT = 0x00B5
    const val MEDIA_PREV = 0x00B6
    const val MEDIA_MUTE = 0x00E2
    const val MEDIA_VOL_UP = 0x00E9
    const val MEDIA_VOL_DOWN = 0x00EA

    private fun bytes(vararg values: Int): ByteArray =
        ByteArray(values.size) { values[it].toByte() }

    // Combo Mouse (ID 1: 4B) + Keyboard (ID 2: 8B) + Consumer Media (ID 3: 2B)
    val COMBO_DESCRIPTOR: ByteArray = bytes(
        // --- Mouse (Report ID 1) ---
        0x05, 0x01, // Usage Page (Generic Desktop)
        0x09, 0x02, // Usage (Mouse)
        0xA1, 0x01, // Collection (Application)
        0x85, MOUSE_REPORT_ID, // Report ID (1)
        0x09, 0x01, //   Usage (Pointer)
        0xA1, 0x00, //   Collection (Physical)
        0x05, 0x09, //     Usage Page (Button)
        0x19, 0x01, //     Usage Minimum (Button 1)
        0x29, 0x03, //     Usage Maximum (Button 3)
        0x15, 0x00, //     Logical Minimum (0)
        0x25, 0x01, //     Logical Maximum (1)
        0x95, 0x03, //     Report Count (3)
        0x75, 0x01, //     Report Size (1)
        0x81, 0x02, //     Input (Data, Var, Abs)
        0x95, 0x01, //     Report Count (1)
        0x75, 0x05, //     Report Size (5)
        0x81, 0x03, //     Input (Const) - 5-bit padding
        0x05, 0x01, //     Usage Page (Generic Desktop)
        0x09, 0x30, //     Usage (X)
        0x09, 0x31, //     Usage (Y)
        0x09, 0x38, //     Usage (Wheel)
        0x15, 0x81, //     Logical Minimum (-127)
        0x25, 0x7F, //     Logical Maximum (127)
        0x75, 0x08, //     Report Size (8)
        0x95, 0x03, //     Report Count (3)
        0x81, 0x06, //     Input (Data, Var, Rel)
        0xC0,       //   End Collection
        0xC0,       // End Collection

        // --- Keyboard (Report ID 2) ---
        0x05, 0x01, // Usage Page (Generic Desktop)
        0x09, 0x06, // Usage (Keyboard)
        0xA1, 0x01, // Collection (Application)
        0x85, KEYBOARD_REPORT_ID, // Report ID (2)
        0x05, 0x07, //   Usage Page (Keyboard/Keypad)
        0x19, 0xE0, //   Usage Minimum (Left Control)
        0x29, 0xE7, //   Usage Maximum (Right GUI)
        0x15, 0x00, //   Logical Minimum (0)
        0x25, 0x01, //   Logical Maximum (1)
        0x75, 0x01, //   Report Size (1)
        0x95, 0x08, //   Report Count (8)
        0x81, 0x02, //   Input (Data, Var, Abs) - Modifier byte
        0x95, 0x01, //   Report Count (1)
        0x75, 0x08, //   Report Size (8)
        0x81, 0x03, //   Input (Const) - Reserved byte
        0x95, 0x06, //   Report Count (6)
        0x75, 0x08, //   Report Size (8)
        0x15, 0x00, //   Logical Minimum (0)
        0x25, 0x65, //   Logical Maximum (101)
        0x05, 0x07, //   Usage Page (Keyboard/Keypad)
        0x19, 0x00, //   Usage Minimum (0)
        0x29, 0x65, //   Usage Maximum (101)
        0x81, 0x00, //   Input (Data, Array) - 6 keycodes
        0xC0,       // End Collection

        // --- Consumer Control / Media (Report ID 3: 2-byte Usage Array) ---
        0x05, 0x0C,       // Usage Page (Consumer)
        0x09, 0x01,       // Usage (Consumer Control)
        0xA1, 0x01,       // Collection (Application)
        0x85, CONSUMER_REPORT_ID, // Report ID (3)
        0x15, 0x00,       //   Logical Minimum (0)
        0x26, 0xFF, 0x03, //   Logical Maximum (0x03FF)
        0x19, 0x00,       //   Usage Minimum (0)
        0x2A, 0xFF, 0x03, //   Usage Maximum (0x03FF)
        0x75, 0x10,       //   Report Size (16)
        0x95, 0x01,       //   Report Count (1)
        0x81, 0x00,       //   Input (Data, Array, Abs)
        0xC0              // End Collection
    )

    fun charToHid(c: Char): Pair<Byte, Byte>? = when (c) {
        in 'a'..'z' -> 0.toByte() to (0x04 + (c - 'a')).toByte()
        in 'A'..'Z' -> MOD_SHIFT to (0x04 + (c - 'A')).toByte()
        in '1'..'9' -> 0.toByte() to (0x1E + (c - '1')).toByte()
        '0' -> 0.toByte() to 0x27.toByte()
        '\n' -> 0.toByte() to KEY_ENTER
        '\t' -> 0.toByte() to KEY_TAB
        ' ' -> 0.toByte() to KEY_SPACE
        '-' -> 0.toByte() to 0x2D.toByte()
        '_' -> MOD_SHIFT to 0x2D.toByte()
        '=' -> 0.toByte() to 0x2E.toByte()
        '+' -> MOD_SHIFT to 0x2E.toByte()
        '[' -> 0.toByte() to 0x2F.toByte()
        '{' -> MOD_SHIFT to 0x2F.toByte()
        ']' -> 0.toByte() to 0x30.toByte()
        '}' -> MOD_SHIFT to 0x30.toByte()
        '\\' -> 0.toByte() to 0x31.toByte()
        '|' -> MOD_SHIFT to 0x31.toByte()
        ';' -> 0.toByte() to 0x33.toByte()
        ':' -> MOD_SHIFT to 0x33.toByte()
        '\'' -> 0.toByte() to 0x34.toByte()
        '"' -> MOD_SHIFT to 0x34.toByte()
        ',' -> 0.toByte() to 0x36.toByte()
        '<' -> MOD_SHIFT to 0x36.toByte()
        '.' -> 0.toByte() to 0x37.toByte()
        '>' -> MOD_SHIFT to 0x37.toByte()
        '/' -> 0.toByte() to 0x38.toByte()
        '?' -> MOD_SHIFT to 0x38.toByte()
        '!' -> MOD_SHIFT to 0x1E.toByte()
        '@' -> MOD_SHIFT to 0x1F.toByte()
        '#' -> MOD_SHIFT to 0x20.toByte()
        '$' -> MOD_SHIFT to 0x21.toByte()
        '%' -> MOD_SHIFT to 0x22.toByte()
        '^' -> MOD_SHIFT to 0x23.toByte()
        '&' -> MOD_SHIFT to 0x24.toByte()
        '*' -> MOD_SHIFT to 0x25.toByte()
        '(' -> MOD_SHIFT to 0x26.toByte()
        ')' -> MOD_SHIFT to 0x27.toByte()
        else -> null
    }
}