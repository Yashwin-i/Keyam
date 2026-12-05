package com.example.bthid

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.abs

private const val SENTINEL = "\u200B"

class MainActivity : ComponentActivity() {
    private lateinit var hidController: HidController
    private lateinit var gyroController: GyroController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hidController = HidController(this)
        gyroController = GyroController(this) { dx, dy ->
            hidController.sendMouse(dx, dy)
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF121212)) {
                    TrackpadApp(hidController, gyroController)
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        gyroController.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        gyroController.stop()
        hidController.release()
    }
}

@SuppressLint("MissingPermission")
@Composable
fun TrackpadApp(controller: HidController, gyroController: GyroController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) controller.start()
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            controller.start()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    var selectedDevice by remember { mutableStateOf<BluetoothDevice?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(controller.pairedDevices) {
        if (selectedDevice == null) {
            selectedDevice = controller.getSavedDevice()
        }
    }

    var sensitivity by remember { mutableFloatStateOf(0.8f) }
    val liveSensitivity by rememberUpdatedState(sensitivity)

    var airMouseEnabled by remember { mutableStateOf(false) }
    var airMousePaused by remember { mutableStateOf(false) }

    var dragLocked by remember { mutableStateOf(false) }
    val liveDragLocked by rememberUpdatedState(dragLocked)

    fun setDragLock(enabled: Boolean) {
        dragLocked = enabled
        controller.setButton(1, enabled)
    }

    LaunchedEffect(controller.connectedDevice) {
        if (controller.connectedDevice == null && dragLocked) {
            dragLocked = false
        }
    }

    LaunchedEffect(sensitivity) {
        gyroController.sensitivity = sensitivity
    }

    LaunchedEffect(airMousePaused) {
        gyroController.isPaused = airMousePaused
    }

    DisposableEffect(airMouseEnabled) {
        if (airMouseEnabled) {
            gyroController.start()
        } else {
            gyroController.stop()
            airMousePaused = false
        }
        onDispose {
            gyroController.stop()
        }
    }

    var inputField by remember { mutableStateOf(TextFieldValue(SENTINEL, TextRange(1))) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // --- Top Connection Bar ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (controller.connectedDevice != null) Color(0xFF4CAF50) else Color(0xFFFF9800))
            )

            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = {
                        controller.refreshPairedDevices()
                        menuExpanded = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = selectedDevice?.name ?: "Select Paired PC",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (controller.pairedDevices.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No paired Bluetooth devices") },
                            onClick = { menuExpanded = false }
                        )
                    } else {
                        controller.pairedDevices.forEach { dev ->
                            DropdownMenuItem(
                                text = { Text(dev.name ?: dev.address) },
                                onClick = {
                                    selectedDevice = dev
                                    menuExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { controller.resetHid() },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("↻", fontSize = 16.sp)
            }

            Button(
                onClick = {
                    if (controller.connectedDevice != null) {
                        controller.disconnect()
                    } else {
                        selectedDevice?.let { controller.connect(it) }
                    }
                },
                enabled = controller.connectedDevice != null || selectedDevice != null,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(if (controller.connectedDevice != null) "Disconnect" else "Connect")
            }
        }

        // --- Status + DPI Slider ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = controller.statusText,
                color = Color(0xFFB0B0B0),
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "DPI ${String.format(Locale.US, "%.1f", sensitivity)}x",
                color = Color(0xFFD0D0D0),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Slider(
                value = sensitivity,
                onValueChange = { sensitivity = it },
                valueRange = 0.3f..2.5f,
                modifier = Modifier
                    .width(110.dp)
                    .height(24.dp)
            )
        }

        // --- Mode Switcher (Trackpad vs Air Mouse) ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!airMouseEnabled) {
                Button(
                    onClick = { airMouseEnabled = false },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    Text("Trackpad")
                }
                OutlinedButton(
                    onClick = { airMouseEnabled = true },
                    enabled = gyroController.hasGyro,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    Text(if (gyroController.hasGyro) "Air Mouse" else "No Gyro")
                }
            } else {
                OutlinedButton(
                    onClick = { airMouseEnabled = false },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    Text("Trackpad")
                }
                Button(
                    onClick = { airMouseEnabled = true },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    Text("Air Mouse (ON)")
                }
            }
        }

        // --- Center Control Surface (Trackpad or Air Mouse) ---
        if (!airMouseEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (dragLocked) Color(0xFF282218) else Color(0xFF1E1E1E))
                    .border(
                        width = if (dragLocked) 1.5.dp else 1.dp,
                        color = if (dragLocked) Color(0xFFFF9800) else Color(0xFF333333),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .pointerInput(Unit) {
                        var lastTapTime = 0L
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            val downTime = System.currentTimeMillis()
                            var isTapDragging = false

                            // Double-tap & hold starts drag automatically
                            if (!liveDragLocked && (downTime - lastTapTime < 280L)) {
                                isTapDragging = true
                                lastTapTime = 0L
                                controller.setButton(1, true)
                            }

                            var maxPointers = 1
                            var totalDrag = 0f
                            var accX = 0f
                            var accY = 0f
                            var accScroll = 0f

                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size > maxPointers) maxPointers = pressed.size

                                if (pressed.size == 1 && maxPointers == 1) {
                                    val change = pressed[0]
                                    val delta = change.positionChange()
                                    totalDrag += delta.getDistance()
                                    accX += delta.x * liveSensitivity
                                    accY += delta.y * liveSensitivity
                                    val dx = accX.toInt()
                                    val dy = accY.toInt()
                                    if (dx != 0 || dy != 0) {
                                        accX -= dx
                                        accY -= dy
                                        controller.sendMouse(dx, dy)
                                    }
                                    change.consume()
                                } else if (pressed.size == 2 && !isTapDragging) {
                                    val avgDy = (pressed[0].positionChange().y + pressed[1].positionChange().y) / 2f
                                    totalDrag += abs(avgDy)
                                    accScroll += avgDy / 24f
                                    val wheel = accScroll.toInt()
                                    if (wheel != 0) {
                                        accScroll -= wheel
                                        controller.sendMouse(0, 0, wheel = -wheel)
                                    }
                                    pressed.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })

                            val upTime = System.currentTimeMillis()
                            if (isTapDragging) {
                                controller.setButton(1, false)
                            } else if (totalDrag < 18f && upTime - downTime < 250L) {
                                when (maxPointers) {
                                    1 -> {
                                        if (liveDragLocked) {
                                            setDragLock(false)
                                        } else {
                                            controller.clickMouse(1)
                                            lastTapTime = upTime
                                        }
                                    }
                                    2 -> {
                                        controller.clickMouse(2)
                                        lastTapTime = 0L
                                    }
                                }
                            } else {
                                lastTapTime = 0L
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (dragLocked) {
                        "DRAG LOCKED — Move finger to drag\nTap pad or Drag button to drop"
                    } else {
                        "1-finger: Move / Tap = Click / Double-tap & hold = Drag\n2-finger: Scroll / Tap = Right Click"
                    },
                    color = if (dragLocked) Color(0xFFFFB74D) else Color(0xFF555555),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        when {
                            airMousePaused -> Color(0xFF2B2218)
                            dragLocked -> Color(0xFF282018)
                            else -> Color(0xFF17222B)
                        }
                    )
                    .border(
                        width = 1.5.dp,
                        color = when {
                            airMousePaused || dragLocked -> Color(0xFFFF9800)
                            else -> Color(0xFF4FC3F7)
                        },
                        shape = RoundedCornerShape(16.dp)
                    )
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            val downTime = System.currentTimeMillis()
                            airMousePaused = true
                            do {
                                val event = awaitPointerEvent()
                            } while (event.changes.any { it.pressed })
                            airMousePaused = false

                            if (System.currentTimeMillis() - downTime < 200L) {
                                if (liveDragLocked) {
                                    setDragLock(false)
                                } else {
                                    controller.clickMouse(1)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = when {
                            airMousePaused -> "PAUSED — Reposition Hand"
                            dragLocked -> "AIR DRAG ACTIVE"
                            else -> "AIR MOUSE ACTIVE"
                        },
                        color = if (airMousePaused || dragLocked) Color(0xFFFFB74D) else Color(0xFF81D4FA),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (dragLocked) {
                            "Move phone to drag • Tap here or Drag button to drop"
                        } else {
                            "Point phone like a remote to move cursor\nHold here to pause & recenter • Tap = Left Click"
                        },
                        color = Color(0xFF9E9E9E),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // --- Left Click / Drag Lock / Right Click ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MouseButton(
                label = "Left",
                buttonMask = 1,
                controller = controller,
                onRelease = { if (dragLocked) dragLocked = false },
                modifier = Modifier.weight(1.2f)
            )
            Box(
                modifier = Modifier
                    .weight(0.9f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (dragLocked) Color(0xFF5D3A00) else Color(0xFF252525))
                    .border(
                        width = if (dragLocked) 1.5.dp else 1.dp,
                        color = if (dragLocked) Color(0xFFFF9800) else Color(0xFF3E3E3E),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                            } while (event.changes.any { it.pressed })
                            setDragLock(!liveDragLocked)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (dragLocked) "Drop" else "Drag",
                    fontWeight = FontWeight.SemiBold,
                    color = if (dragLocked) Color(0xFFFFB74D) else Color.White,
                    fontSize = 13.sp
                )
            }
            MouseButton(
                label = "Right",
                buttonMask = 2,
                controller = controller,
                modifier = Modifier.weight(1.2f)
            )
        }

        // --- Visible 2-Row Shortcut Grid ---
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ShortcutTile("All", Modifier.weight(1f)) {
                    controller.sendKey(HidDescriptors.MOD_CTRL, 0x04) // Ctrl+A
                }
                ShortcutTile("Copy", Modifier.weight(1f)) {
                    controller.sendKey(HidDescriptors.MOD_CTRL, 0x06) // Ctrl+C
                }
                ShortcutTile("Paste", Modifier.weight(1f)) {
                    controller.sendKey(HidDescriptors.MOD_CTRL, 0x19) // Ctrl+V
                }
                ShortcutTile("Undo", Modifier.weight(1f)) {
                    controller.sendKey(HidDescriptors.MOD_CTRL, 0x1D) // Ctrl+Z
                }
                ShortcutTile("Save", Modifier.weight(1f)) {
                    controller.sendKey(HidDescriptors.MOD_CTRL, 0x16) // Ctrl+S
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ShortcutTile("Snip", Modifier.weight(1f)) {
                    val winShift = (HidDescriptors.MOD_GUI.toInt() or HidDescriptors.MOD_SHIFT.toInt()).toByte()
                    controller.sendKey(winShift, 0x16) // Win+Shift+S
                }
                ShortcutTile("⌫", Modifier.weight(1f)) {
                    controller.sendKey(0, HidDescriptors.KEY_BACKSPACE)
                }
                ShortcutTile("⇧Enter", Modifier.weight(1f)) {
                    controller.sendKey(HidDescriptors.MOD_SHIFT, HidDescriptors.KEY_ENTER)
                }
                ShortcutTile("Enter", Modifier.weight(1f)) {
                    controller.sendKey(0, HidDescriptors.KEY_ENTER)
                }
                ShortcutTile("Win", Modifier.weight(1f)) {
                    controller.sendKey(HidDescriptors.MOD_GUI, 0)
                }
            }
        }

        // --- Live Keyboard Input Bar ---
        OutlinedTextField(
            value = inputField,
            onValueChange = { newValue ->
                val oldText = inputField.text
                val newText = newValue.text

                if (newText == oldText) {
                    val fixedSel = if (newValue.selection.start == 0 && newValue.selection.end == 0) {
                        TextRange(newText.length)
                    } else {
                        newValue.selection
                    }
                    inputField = newValue.copy(selection = fixedSel)
                    return@OutlinedTextField
                }

                if (oldText == SENTINEL && newText.isEmpty()) {
                    controller.sendKey(0, HidDescriptors.KEY_BACKSPACE)
                    inputField = TextFieldValue(SENTINEL, TextRange(1))
                    return@OutlinedTextField
                }

                val oldClean = oldText.replace(SENTINEL, "")
                val newClean = newText.replace(SENTINEL, "")
                val prefixLen = oldClean.commonPrefixWith(newClean).length
                val deletes = oldClean.length - prefixLen
                val inserts = newClean.substring(prefixLen)

                repeat(deletes) { controller.sendKey(0, HidDescriptors.KEY_BACKSPACE) }
                inserts.forEach { controller.sendChar(it) }

                val trimmed = if (newClean.length > 50) newClean.takeLast(35) else newClean
                val nextText = SENTINEL + trimmed
                inputField = TextFieldValue(nextText, TextRange(nextText.length))
            },
            label = { Text("Type to PC") },
            trailingIcon = {
                if (inputField.text.length > 1) {
                    TextButton(onClick = {
                        inputField = TextFieldValue(SENTINEL, TextRange(1))
                    }) {
                        Text("Clear", fontSize = 12.sp)
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Send
            ),
            keyboardActions = KeyboardActions(
                onSend = { controller.sendKey(0, HidDescriptors.KEY_ENTER) }
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MouseButton(
    label: String,
    buttonMask: Int,
    controller: HidController,
    onRelease: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(12.dp))
            .background(if (pressed) Color(0xFF3A3A3A) else Color(0xFF252525))
            .border(1.dp, Color(0xFF3E3E3E), RoundedCornerShape(12.dp))
            .pointerInput(buttonMask) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    controller.setButton(buttonMask, true)
                    do {
                        val event = awaitPointerEvent()
                    } while (event.changes.any { it.pressed })
                    pressed = false
                    controller.setButton(buttonMask, false)
                    onRelease()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontWeight = FontWeight.Medium, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun ShortcutTile(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}