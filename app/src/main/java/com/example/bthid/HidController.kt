package com.example.bthid

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.Executors

class HidController(private val context: Context) {
    private val btManager = context.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? = btManager?.adapter
    private val prefs = context.getSharedPreferences("bt_hid_prefs", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var hidDevice: BluetoothHidDevice? = null

    private val keyExecutor = Executors.newSingleThreadExecutor()

    var isRegistered by mutableStateOf(false)
        private set
    var connectedDevice by mutableStateOf<BluetoothDevice?>(null)
        private set
    var statusText by mutableStateOf("Initializing Bluetooth HID...")
        private set
    var pairedDevices by mutableStateOf<List<BluetoothDevice>>(emptyList())
        private set

    private var activeButtons: Int = 0

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        @SuppressLint("MissingPermission")
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            isRegistered = registered
            refreshPairedDevices()

            if (!registered) {
                connectedDevice = null
                statusText = "HID Unregistered — tap ↻"
                return
            }

            val existing = pluggedDevice?.takeIf {
                hidDevice?.getConnectionState(it) == BluetoothProfile.STATE_CONNECTED
            } ?: hidDevice?.getDevicesMatchingConnectionStates(
                intArrayOf(BluetoothProfile.STATE_CONNECTED)
            )?.firstOrNull()

            if (existing != null) {
                connectedDevice = existing
                statusText = "Connected to ${existing.name ?: "PC"}"
            } else {
                statusText = "HID Ready — Select your PC"
            }
        }

        @SuppressLint("MissingPermission")
        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedDevice = device
                    device?.let { saveLastDevice(it) }
                    statusText = "Connected to ${device?.name ?: "PC"}"
                }
                BluetoothProfile.STATE_CONNECTING -> {
                    statusText = "Connecting to ${device?.name ?: "PC"}..."
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connectedDevice == device) connectedDevice = null
                    statusText = "Disconnected"
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
            if (device == null) return
            val emptyReport = when (id.toInt()) {
                HidDescriptors.MOUSE_REPORT_ID -> ByteArray(4)
                HidDescriptors.CONSUMER_REPORT_ID -> ByteArray(2)
                else -> ByteArray(8)
            }
            hidDevice?.replyReport(device, type, id, emptyReport)
        }

        @SuppressLint("MissingPermission")
        override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) {
            if (device == null) return
            hidDevice?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice?) {
            if (connectedDevice == device) connectedDevice = null
            statusText = "PC unplugged HID — tap Pair & re-pair"
        }
    }

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        @SuppressLint("MissingPermission")
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            hidDevice = proxy as BluetoothHidDevice
            registerHidApp()
        }

        override fun onServiceDisconnected(profile: Int) {
            hidDevice = null
            isRegistered = false
            connectedDevice = null
            statusText = "HID Service Disconnected"
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerHidApp() {
        val hid = hidDevice ?: return
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Keyam",
            "Android Mouse, Keyboard & Media Remote",
            "Keyam",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            HidDescriptors.COMBO_DESCRIPTOR
        )
        val ok = hid.registerApp(sdp, null, null, context.mainExecutor, hidCallback)
        if (!ok) {
            statusText = "HID register failed — tap ↻"
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (adapter == null || !adapter.isEnabled) {
            statusText = "Turn on Bluetooth first"
            return
        }
        refreshPairedDevices()
        if (hidDevice != null) {
            registerHidApp()
        } else {
            adapter.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE)
        }
    }

    @SuppressLint("MissingPermission")
    fun resetHid() {
        statusText = "Resetting Bluetooth HID..."
        connectedDevice?.let { hidDevice?.disconnect(it) }
        connectedDevice = null
        hidDevice?.unregisterApp()
        mainHandler.postDelayed({
            if (hidDevice != null) {
                registerHidApp()
            } else {
                start()
            }
        }, 450)
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        pairedDevices = adapter?.bondedDevices?.toList().orEmpty()
    }

    fun getSavedDevice(): BluetoothDevice? {
        val mac = prefs.getString("last_mac", null) ?: return null
        return pairedDevices.firstOrNull { it.address == mac }
    }

    private fun saveLastDevice(device: BluetoothDevice) {
        prefs.edit().putString("last_mac", device.address).apply()
    }

    fun getSavedSensitivity(): Float = prefs.getFloat("dpi_sensitivity", 0.8f).coerceIn(0.3f, 2.5f)

    fun saveSensitivity(value: Float) {
        prefs.edit().putFloat("dpi_sensitivity", value).apply()
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice) {
        if (!isRegistered) {
            statusText = "HID not registered — tap ↻ first"
            return
        }
        saveLastDevice(device)
        if (hidDevice?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED) {
            connectedDevice = device
            statusText = "Connected to ${device.name ?: "PC"}"
            return
        }
        val queued = hidDevice?.connect(device) == true
        statusText = if (queued) {
            "Connecting to ${device.name ?: "PC"}..."
        } else {
            "Connect rejected — tap Pair & re-pair"
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        val host = connectedDevice ?: return
        hidDevice?.disconnect(host)
    }

    @SuppressLint("MissingPermission")
    fun sendMouse(dx: Int, dy: Int, wheel: Int = 0) {
        val host = connectedDevice ?: return
        val report = byteArrayOf(
            activeButtons.toByte(),
            dx.coerceIn(-127, 127).toByte(),
            dy.coerceIn(-127, 127).toByte(),
            wheel.coerceIn(-127, 127).toByte()
        )
        hidDevice?.sendReport(host, HidDescriptors.MOUSE_REPORT_ID, report)
    }

    fun setButton(buttonMask: Int, pressed: Boolean) {
        activeButtons = if (pressed) activeButtons or buttonMask else activeButtons and buttonMask.inv()
        sendMouse(0, 0, 0)
    }

    fun clickMouse(buttonMask: Int) {
        setButton(buttonMask, true)
        setButton(buttonMask, false)
    }

    @SuppressLint("MissingPermission")
    fun sendKey(modifier: Byte = 0, keyCode: Byte) {
        val host = connectedDevice ?: return
        keyExecutor.execute {
            val down = byteArrayOf(modifier, 0, keyCode, 0, 0, 0, 0, 0)
            val up = ByteArray(8)
            hidDevice?.sendReport(host, HidDescriptors.KEYBOARD_REPORT_ID, down)
            try {
                Thread.sleep(12)
            } catch (_: InterruptedException) {
                return@execute
            }
            hidDevice?.sendReport(host, HidDescriptors.KEYBOARD_REPORT_ID, up)
            try {
                Thread.sleep(12)
            } catch (_: InterruptedException) {
                return@execute
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun sendMedia(usage: Int) {
        val host = connectedDevice ?: return
        keyExecutor.execute {
            val down = byteArrayOf(
                (usage and 0xFF).toByte(),
                ((usage shr 8) and 0xFF).toByte()
            )
            val up = byteArrayOf(0, 0)
            hidDevice?.sendReport(host, HidDescriptors.CONSUMER_REPORT_ID, down)
            try {
                Thread.sleep(40)
            } catch (_: InterruptedException) {
                return@execute
            }
            hidDevice?.sendReport(host, HidDescriptors.CONSUMER_REPORT_ID, up)
            try {
                Thread.sleep(15)
            } catch (_: InterruptedException) {
                return@execute
            }
        }
    }

    fun sendChar(c: Char) {
        val (mod, code) = HidDescriptors.charToHid(c) ?: return
        sendKey(mod, code)
    }

    @SuppressLint("MissingPermission")
    fun release() {
        mainHandler.removeCallbacksAndMessages(null)
        keyExecutor.shutdownNow()
        connectedDevice?.let { hidDevice?.disconnect(it) }
        hidDevice?.unregisterApp()
        hidDevice?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        hidDevice = null
    }
}