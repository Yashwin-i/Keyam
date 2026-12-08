package com.yashwin.keyam

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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

private enum class ShortcutPack { MAIN, BROWSER, MEDIA }

private data class ShortcutDef(val label: String, val action: () -> Unit)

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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (hidController.connectedDevice != null) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        hidController.sendMedia(HidDescriptors.MEDIA_VOL_UP)
                    }
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        hidController.sendMedia(HidDescriptors.MEDIA_VOL_DOWN)
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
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
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var hasConnectPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val connectPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasConnectPerm = granted
        if (granted) controller.start()
    }

    val advertisePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
            }
            context.startActivity(intent)
        }
    }

    fun makeDiscoverable() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            advertisePermLauncher.launch(Manifest.permission.BLUETOOTH_ADVERTISE)
        } else {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
            }
            context.startActivity(intent)
        }
    }

    LaunchedEffect(hasConnectPerm) {
        if (hasConnectPerm) {
            controller.start()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            connectPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    DisposableEffect(controller.connectedDevice) {
        val window = (context as? Activity)?.window
        if (controller.connectedDevice != null) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    var selectedDevice by remember { mutableStateOf<BluetoothDevice?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(controller.pairedDevices) {
        if (selectedDevice == null) {
            selectedDevice = controller.getSavedDevice()
        }
    }

    var sensitivity by remember { mutableFloatStateOf(controller.getSavedSensitivity()) }
    val liveSensitivity by rememberUpdatedState(sensitivity)

    var airMouseEnabled by remember { mutableStateOf(false) }
    var airMousePaused by remember { mutableStateOf(false) }

    var dragLocked by remember { mutableStateOf(false) }
    val liveDragLocked by rememberUpdatedState(dragLocked)

    var activePack by remember { mutableStateOf(ShortcutPack.MAIN) }

    val activeTouches = remember { mutableStateListOf<Offset>() }
    val glowTrail = remember { mutableStateListOf<Pair<Offset, Long>>() }
    var trailAnimating by remember { mutableStateOf(false) }
    var frameClock by remember { mutableLongStateOf(0L) }

    LaunchedEffect(trailAnimating) {
        if (!trailAnimating) return@LaunchedEffect
        while (activeTouches.isNotEmpty() || glowTrail.isNotEmpty()) {
            withFrameMillis {
                val now = System.currentTimeMillis()
                frameClock = now
                glowTrail.removeAll { now - it.second > 300L }
            }
        }
        trailAnimating = false
    }

    fun setDragLock(enabled: Boolean) {
        dragLocked = enabled
        controller.setButton(1, enabled)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun tapHaptic() = haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

    LaunchedEffect(controller.connectedDevice) {
        if (controller.connectedDevice == null && dragLocked) dragLocked = false
    }
    LaunchedEffect(sensitivity) { gyroController.sensitivity = sensitivity }
    LaunchedEffect(airMousePaused) { gyroController.isPaused = airMousePaused }

    DisposableEffect(airMouseEnabled) {
        if (airMouseEnabled) {
            gyroController.start()
        } else {
            gyroController.stop()
            airMousePaused = false
        }
        onDispose { gyroController.stop() }
    }

    var inputField by remember { mutableStateOf(TextFieldValue(SENTINEL, TextRange(1))) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // --- Top Connection Bar ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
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
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = selectedDevice?.name ?: "Select PC",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 13.sp
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (controller.pairedDevices.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No paired devices — tap Pair") },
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
                onClick = { makeDiscoverable() },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text("Pair", fontSize = 12.sp)
            }

            OutlinedButton(
                onClick = { controller.resetHid() },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text("↻", fontSize = 15.sp)
            }

            Button(
                onClick = {
                    if (controller.connectedDevice != null) controller.disconnect()
                    else selectedDevice?.let { controller.connect(it) }
                },
                enabled = controller.connectedDevice != null || selectedDevice != null,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(if (controller.connectedDevice != null) "Off" else "Connect", fontSize = 13.sp)
            }
        }

        // --- Status + Saved DPI Slider ---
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
                onValueChange = {
                    sensitivity = it
                    controller.saveSensitivity(it)
                },
                valueRange = 0.3f..2.5f,
                modifier = Modifier
                    .width(105.dp)
                    .height(24.dp)
            )
        }

        // --- Mode Switcher (Trackpad | Air Mouse) ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!airMouseEnabled) {
                Button(
                    onClick = { airMouseEnabled = false },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 5.dp)
                ) { Text("Trackpad", fontSize = 13.sp) }
                OutlinedButton(
                    onClick = { airMouseEnabled = true },
                    enabled = gyroController.hasGyro,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 5.dp)
                ) { Text(if (gyroController.hasGyro) "Air Mouse" else "No Gyro", fontSize = 13.sp) }
            } else {
                OutlinedButton(
                    onClick = { airMouseEnabled = false },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 5.dp)
                ) { Text("Trackpad", fontSize = 13.sp) }
                Button(
                    onClick = { airMouseEnabled = true },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 5.dp)
                ) { Text("Air Mouse (ON)", fontSize = 13.sp) }
            }
        }

        // --- Center Control Surface ---
        if (!airMouseEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (dragLocked) Color(0xFF241E16) else Color(0xFF1A1C20))
                    .border(
                        width = if (dragLocked) 1.5.dp else 1.dp,
                        color = if (dragLocked) Color(0xFFFF9800) else Color(0xFF333740),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .pointerInput(Unit) {
                        var lastTapTime = 0L
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            val downTime = System.currentTimeMillis()
                            var isTapDragging = false

                            activeTouches.clear()
                            activeTouches.add(firstDown.position)
                            glowTrail.add(firstDown.position to downTime)
                            trailAnimating = true

                            if (!liveDragLocked && (downTime - lastTapTime < 280L)) {
                                isTapDragging = true
                                lastTapTime = 0L
                                controller.setButton(1, true)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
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

                                activeTouches.clear()
                                val now = System.currentTimeMillis()
                                pressed.forEach { ch ->
                                    activeTouches.add(ch.position)
                                    val lastPt = glowTrail.lastOrNull()?.first
                                    if (lastPt == null || (ch.position - lastPt).getDistance() > 8f) {
                                        glowTrail.add(ch.position to now)
                                        if (glowTrail.size > 28) glowTrail.removeAt(0)
                                    }
                                }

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
                                        controller.sendMouse(0, 0, wheel = wheel)
                                    }
                                    pressed.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })

                            activeTouches.clear()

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
                                            tapHaptic()
                                            lastTapTime = upTime
                                        }
                                    }
                                    2 -> {
                                        controller.clickMouse(2)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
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
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val now = frameClock.takeIf { it > 0L } ?: System.currentTimeMillis()
                    val baseColor = if (dragLocked) Color(0xFFFF9800) else Color(0xFF38BDF8)

                    glowTrail.forEach { (pos, ts) ->
                        val age = (now - ts).coerceAtLeast(0L)
                        val progress = (1f - age / 300f).coerceIn(0f, 1f)
                        if (progress > 0f) {
                            val radius = 26f + 44f * progress
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(baseColor.copy(alpha = 0.28f * progress), Color.Transparent),
                                    center = pos,
                                    radius = radius
                                ),
                                radius = radius,
                                center = pos
                            )
                        }
                    }

                    activeTouches.forEach { pos ->
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.55f),
                                    baseColor.copy(alpha = 0.45f),
                                    baseColor.copy(alpha = 0.12f),
                                    Color.Transparent
                                ),
                                center = pos,
                                radius = 155f
                            ),
                            radius = 155f,
                            center = pos
                        )
                    }
                }

                Text(
                    text = if (dragLocked) {
                        "DRAG LOCKED — Move finger to drag\nTap pad or Drop to release"
                    } else {
                        "1-finger: Move / Tap = Click / Double-tap & hold = Drag\n2-finger: Natural Scroll / Tap = Right Click"
                    },
                    color = if (dragLocked) Color(0xFFFFB74D) else Color(0xFF565D6D),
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
                        color = if (airMousePaused || dragLocked) Color(0xFFFF9800) else Color(0xFF4FC3F7),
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
                                if (liveDragLocked) setDragLock(false)
                                else {
                                    controller.clickMouse(1)
                                    tapHaptic()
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
                            "Move phone to drag • Tap here or Drop to release"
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
                .height(46.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MouseButton(
                label = "Left",
                buttonMask = 1,
                controller = controller,
                onPress = ::tapHaptic,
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
                onPress = ::tapHaptic,
                modifier = Modifier.weight(1.2f)
            )
        }

        // --- Shortcut Pack Switcher ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PackTab("Main", activePack == ShortcutPack.MAIN, Modifier.weight(1f)) { activePack = ShortcutPack.MAIN }
            PackTab("Browser", activePack == ShortcutPack.BROWSER, Modifier.weight(1f)) { activePack = ShortcutPack.BROWSER }
            PackTab("Media / Nav", activePack == ShortcutPack.MEDIA, Modifier.weight(1f)) { activePack = ShortcutPack.MEDIA }
        }

        // --- Active 2-Row Shortcut Pack ---
        val winShift = (HidDescriptors.MOD_GUI.toInt() or HidDescriptors.MOD_SHIFT.toInt()).toByte()
        val ctrlShift = (HidDescriptors.MOD_CTRL.toInt() or HidDescriptors.MOD_SHIFT.toInt()).toByte()

        val (row1, row2) = when (activePack) {
            ShortcutPack.MAIN -> Pair(
                listOf(
                    ShortcutDef("All") { controller.sendKey(HidDescriptors.MOD_CTRL, 0x04) },
                    ShortcutDef("Copy") { controller.sendKey(HidDescriptors.MOD_CTRL, 0x06) },
                    ShortcutDef("Paste") { controller.sendKey(HidDescriptors.MOD_CTRL, 0x19) },
                    ShortcutDef("Undo") { controller.sendKey(HidDescriptors.MOD_CTRL, 0x1D) },
                    ShortcutDef("Save") { controller.sendKey(HidDescriptors.MOD_CTRL, 0x16) }
                ),
                listOf(
                    ShortcutDef("Snip") { controller.sendKey(winShift, 0x16) },
                    ShortcutDef("⌫") { controller.sendKey(0, HidDescriptors.KEY_BACKSPACE) },
                    ShortcutDef("⇧Enter") { controller.sendKey(HidDescriptors.MOD_SHIFT, HidDescriptors.KEY_ENTER) },
                    ShortcutDef("Enter") { controller.sendKey(0, HidDescriptors.KEY_ENTER) },
                    ShortcutDef("Win") { controller.sendKey(HidDescriptors.MOD_GUI, 0) }
                )
            )
            ShortcutPack.BROWSER -> Pair(
                listOf(
                    ShortcutDef("NewTab") { controller.sendKey(HidDescriptors.MOD_CTRL, 0x17) },
                    ShortcutDef("Close") { controller.sendKey(HidDescriptors.MOD_CTRL, 0x1A) },
                    ShortcutDef("Reopen") { controller.sendKey(ctrlShift, 0x17) },
                    ShortcutDef("Reload") { controller.sendKey(HidDescriptors.MOD_CTRL, 0x15) },
                    ShortcutDef("Full") { controller.sendKey(0, HidDescriptors.KEY_F11) }
                ),
                listOf(
                    ShortcutDef("AltTab") { controller.sendKey(HidDescriptors.MOD_ALT, HidDescriptors.KEY_TAB) },
                    ShortcutDef("Back") { controller.sendKey(HidDescriptors.MOD_ALT, HidDescriptors.KEY_LEFT) },
                    ShortcutDef("Fwd") { controller.sendKey(HidDescriptors.MOD_ALT, HidDescriptors.KEY_RIGHT) },
                    ShortcutDef("Desk") { controller.sendKey(HidDescriptors.MOD_GUI, 0x07) },
                    ShortcutDef("Lock") { controller.sendKey(HidDescriptors.MOD_GUI, 0x0F) }
                )
            )
            ShortcutPack.MEDIA -> Pair(
                listOf(
                    ShortcutDef("⏮") { controller.sendMedia(HidDescriptors.MEDIA_PREV) },
                    ShortcutDef("⏯") { controller.sendMedia(HidDescriptors.MEDIA_PLAY_PAUSE) },
                    ShortcutDef("⏭") { controller.sendMedia(HidDescriptors.MEDIA_NEXT) },
                    ShortcutDef("🔇") { controller.sendMedia(HidDescriptors.MEDIA_MUTE) },
                    ShortcutDef("Vol-") { controller.sendMedia(HidDescriptors.MEDIA_VOL_DOWN) },
                    ShortcutDef("Vol+") { controller.sendMedia(HidDescriptors.MEDIA_VOL_UP) }
                ),
                listOf(
                    ShortcutDef("←") { controller.sendKey(0, HidDescriptors.KEY_LEFT) },
                    ShortcutDef("↑") { controller.sendKey(0, HidDescriptors.KEY_UP) },
                    ShortcutDef("↓") { controller.sendKey(0, HidDescriptors.KEY_DOWN) },
                    ShortcutDef("→") { controller.sendKey(0, HidDescriptors.KEY_RIGHT) },
                    ShortcutDef("PgUp") { controller.sendKey(0, HidDescriptors.KEY_PGUP) },
                    ShortcutDef("PgDn") { controller.sendKey(0, HidDescriptors.KEY_PGDN) }
                )
            )
        }

        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ShortcutRow(row1, ::tapHaptic)
            ShortcutRow(row2, ::tapHaptic)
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
                    TextButton(onClick = { inputField = TextFieldValue(SENTINEL, TextRange(1)) }) {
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
private fun PackTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Color(0xFF2D3A4B) else Color(0xFF1A1A1A))
            .border(1.dp, if (selected) Color(0xFF4FC3F7) else Color(0xFF2E2E2E), RoundedCornerShape(8.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                    } while (event.changes.any { it.pressed })
                    onClick()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) Color(0xFF81D4FA) else Color(0xFF8E8E8E)
        )
    }
}

@Composable
private fun MouseButton(
    label: String,
    buttonMask: Int,
    controller: HidController,
    onPress: () -> Unit = {},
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
                    onPress()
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
private fun ShortcutRow(items: List<ShortcutDef>, onTap: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items.forEach { item ->
            FilledTonalButton(
                onClick = {
                    onTap()
                    item.action()
                },
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Text(
                    text = item.label,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}