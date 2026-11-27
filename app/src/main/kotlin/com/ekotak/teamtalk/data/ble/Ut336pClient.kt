package com.ekotak.teamtalk.data.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Połączenie z manometrem UT336P. Jedno na aplikację, bo miernik trzyma
 * jedno połączenie naraz — iENV2.0 musi być wtedy rozłączone.
 *
 * Cała rozmowa z GATT-em chodzi po wątku głównym ([main]), żeby kolejne
 * operacje (CCCD → start strumienia) nie wyprzedzały się nawzajem.
 * Zerwane połączenie wznawiamy sami, dopóki ktoś go chce ([wanted]) —
 * 40 minut próby w piwnicy to dużo czasu na jedno zgubione łącze.
 */
@Singleton
class Ut336pClient @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    enum class Status { IDLE, SCANNING, CONNECTING, CONNECTED, LIVE, ERROR }

    data class State(
        val status: Status = Status.IDLE,
        val deviceName: String? = null,
        val address: String? = null,
        val reading: Ut336pProtocol.Reading? = null,
        /** `SystemClock`-niezależny czas ostatniego odczytu (ms od epoki). */
        val readingAt: Long = 0L,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _readings = MutableSharedFlow<Ut336pProtocol.Reading>(extraBufferCapacity = 64)
    /** Każdy pomiar z miernika, w kolejności przyjścia. */
    val readings: SharedFlow<Ut336pProtocol.Reading> = _readings.asSharedFlow()

    private val main = Handler(Looper.getMainLooper())
    private val prefs = context.getSharedPreferences("ut336p", Context.MODE_PRIVATE)
    private val assembler = Ut336pProtocol.FrameAssembler()

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var wanted = false
    private var scanning = false
    private var reconnectDelayMs = RECONNECT_MIN_MS

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    fun hasPermissions(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /** Połącz z miernikiem: najpierw ostatnio używany, a jak go nie ma — skan po nazwie. */
    fun connect() = main.post {
        wanted = true
        if (gatt != null || scanning) return@post
        if (!hasPermissions()) return@post fail("Brak zgody na Bluetooth.")
        val bt = adapter
        if (bt == null || !bt.isEnabled) return@post fail("Włącz Bluetooth w telefonie.")
        startScan()
    }

    /** Rozłącz i przestań wznawiać. Miernik dostaje „stop” i wraca do pracy bez telefonu. */
    @SuppressLint("MissingPermission")
    fun disconnect() = main.post {
        wanted = false
        main.removeCallbacksAndMessages(null)
        stopScan()
        val g = gatt
        if (g != null && hasPermissions()) {
            runCatching { write(Ut336pProtocol.stopLive()) }
            main.postDelayed({
                runCatching { g.disconnect(); g.close() }
            }, 300)
        }
        gatt = null
        writeChar = null
        assembler.clear()
        _state.value = State()
    }

    // ── Skan ─────────────────────────────────────────────────────────────────

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull()
            if (name == null || !name.contains(Ut336pProtocol.DEVICE_NAME, ignoreCase = true)) return
            main.post {
                if (!scanning) return@post
                stopScan()
                prefs.edit().putString(KEY_ADDRESS, result.device.address).apply()
                openGatt(result.device, name)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            main.post {
                scanning = false
                fail("Skan Bluetooth nie ruszył (kod $errorCode).")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: return fail("Bluetooth niedostępny.")
        scanning = true
        _state.update { it.copy(status = Status.SCANNING, error = null) }
        // Bez filtra po nazwie w ScanFilter: UT336P podaje nazwę w odpowiedzi na
        // skan, nie zawsze w samym rozgłoszeniu — filtr systemowy by go przegapił.
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        runCatching { scanner.startScan(null, settings, scanCallback) }
            .onFailure { scanning = false; return fail("Skan Bluetooth nie ruszył.") }
        main.postDelayed({
            if (scanning) {
                stopScan()
                // Nie widać po nazwie — spróbuj ostatnio sparowanego adresu.
                val last = prefs.getString(KEY_ADDRESS, null)
                val device = last?.let { runCatching { adapter?.getRemoteDevice(it) }.getOrNull() }
                if (device != null) {
                    openGatt(device, Ut336pProtocol.DEVICE_NAME)
                } else {
                    fail("Nie widzę UT336P. Włącz miernik i rozłącz go w iENV2.0.")
                }
            }
        }, SCAN_TIMEOUT_MS)
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        if (!scanning) return
        scanning = false
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    // ── GATT ─────────────────────────────────────────────────────────────────

    @SuppressLint("MissingPermission")
    private fun openGatt(device: BluetoothDevice, name: String) {
        _state.update {
            it.copy(status = Status.CONNECTING, deviceName = name, address = device.address, error = null)
        }
        assembler.clear()
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (g != gatt) return@post
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    reconnectDelayMs = RECONNECT_MIN_MS
                    _state.update { it.copy(status = Status.CONNECTED) }
                    g.discoverServices()
                } else {
                    Log.w(TAG, "Rozłączono (status=$status, stan=$newState)")
                    runCatching { g.close() }
                    gatt = null
                    writeChar = null
                    scheduleReconnect()
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                if (g != gatt) return@post
                val service = g.getService(Ut336pProtocol.SERVICE)
                val notify = service?.getCharacteristic(Ut336pProtocol.CHAR_NOTIFY)
                writeChar = service?.getCharacteristic(Ut336pProtocol.CHAR_WRITE)
                if (notify == null || writeChar == null) {
                    wanted = false
                    runCatching { g.disconnect(); g.close() }
                    gatt = null
                    return@post fail("To urządzenie nie wygląda na UT336P.")
                }
                g.setCharacteristicNotification(notify, true)
                val cccd = notify.getDescriptor(Ut336pProtocol.CCCD)
                if (cccd == null) {
                    startLive()
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(cccd)
                }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            main.post { if (g == gatt) startLive() }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            onChunk(value)
        }

        @Deprecated("Android < 13")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            @Suppress("DEPRECATION")
            c.value?.let { onChunk(it.copyOf()) }
        }
    }

    /** Wysyła „start” i pilnuje, żeby strumień faktycznie ruszył — miernik bywa głuchy na pierwszą komendę. */
    private fun startLive() {
        liveTries = 0
        write(Ut336pProtocol.startLive())
        main.removeCallbacks(liveWatch)
        main.postDelayed(liveWatch, LIVE_SILENCE_MS)
    }

    private var liveTries = 0
    private val liveWatch: Runnable = object : Runnable {
        override fun run() {
            if (gatt == null || !wanted) return
            val silentMs = System.currentTimeMillis() - _state.value.readingAt
            if (silentMs > LIVE_SILENCE_MS && liveTries < LIVE_RETRIES) {
                liveTries++
                write(Ut336pProtocol.startLive())
            }
            main.postDelayed(this, LIVE_SILENCE_MS)
        }
    }

    @SuppressLint("MissingPermission")
    private fun write(bytes: ByteArray) {
        val g = gatt ?: return
        val c = writeChar ?: return
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(c, bytes, type)
        } else {
            @Suppress("DEPRECATION")
            c.writeType = type
            @Suppress("DEPRECATION")
            c.value = bytes
            @Suppress("DEPRECATION")
            g.writeCharacteristic(c)
        }
    }

    private fun onChunk(chunk: ByteArray) {
        main.post {
            for (frame in assembler.push(chunk)) {
                val reading = Ut336pProtocol.parseLive(frame) ?: continue
                liveTries = 0
                _state.update {
                    it.copy(status = Status.LIVE, reading = reading, readingAt = System.currentTimeMillis(), error = null)
                }
                _readings.tryEmit(reading)
            }
        }
    }

    private fun scheduleReconnect() {
        if (!wanted) {
            _state.value = State()
            return
        }
        _state.update { it.copy(status = Status.CONNECTING, error = "Zerwane połączenie — łączę ponownie…") }
        val delay = reconnectDelayMs
        reconnectDelayMs = (reconnectDelayMs * 2).coerceAtMost(RECONNECT_MAX_MS)
        main.postDelayed({
            if (!wanted || gatt != null || scanning) return@postDelayed
            val address = _state.value.address ?: prefs.getString(KEY_ADDRESS, null)
            val device = address?.let { runCatching { adapter?.getRemoteDevice(it) }.getOrNull() }
            if (device != null && hasPermissions()) {
                openGatt(device, _state.value.deviceName ?: Ut336pProtocol.DEVICE_NAME)
            } else {
                startScan()
            }
        }, delay)
    }

    private fun fail(message: String) {
        Log.w(TAG, message)
        _state.update { it.copy(status = Status.ERROR, error = message) }
    }

    companion object {
        private const val TAG = "Ut336p"
        private const val KEY_ADDRESS = "address"
        private const val SCAN_TIMEOUT_MS = 12_000L
        private const val LIVE_SILENCE_MS = 3_000L
        private const val LIVE_RETRIES = 5
        private const val RECONNECT_MIN_MS = 1_000L
        private const val RECONNECT_MAX_MS = 15_000L

        fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
}
