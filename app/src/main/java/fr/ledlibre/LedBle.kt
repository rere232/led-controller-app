package fr.ledlibre

import fr.ledlibre.protocol.BjProtocol

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gestion BLE : scan, connexion, et file d'écriture "conflatée"
 * (si tu glisses un slider, seule la dernière couleur est envoyée, pas 300 trames en retard).
 */
@SuppressLint("MissingPermission") // les permissions sont demandées dans MainActivity
class LedBle(private val ctx: Context, private val scope: CoroutineScope) {

    enum class Status { IDLE, SCANNING, CONNECTING, CONNECTED }

    data class Found(val address: String, val name: String?, val rssi: Int)

    private val _status = MutableStateFlow(Status.IDLE)
    val status: StateFlow<Status> = _status
    private val _devices = MutableStateFlow<List<Found>>(emptyList())
    val devices: StateFlow<List<Found>> = _devices
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val adapter get() = ctx.getSystemService(BluetoothManager::class.java)?.adapter

    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var writeChar: BluetoothGattCharacteristic? = null
    @Volatile private var writeAck: CompletableDeferred<Unit>? = null

    private val lock = Any()
    private val pending = LinkedHashMap<String, ByteArray>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var scanTimeout: Job? = null

    init {
        scope.launch { writerLoop() }
    }

    // ---------- Scan ----------

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name
            val addr = result.device.address
            if (name == BjProtocol.DEVICE_NAME || addr.startsWith("FF:FF")) {
                val list = _devices.value.filter { it.address != addr } + Found(addr, name, result.rssi)
                _devices.value = list.sortedByDescending { it.rssi }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _message.value = "Échec du scan (code $errorCode)"
            _status.value = Status.IDLE
        }
    }

    fun startScan() {
        val a = adapter
        if (a == null || !a.isEnabled) {
            _message.value = "Active le Bluetooth"
            return
        }
        val scanner = a.bluetoothLeScanner ?: return
        _message.value = null
        _devices.value = emptyList()
        _status.value = Status.SCANNING
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, scanCb)
        scanTimeout?.cancel()
        scanTimeout = scope.launch {
            delay(10_000)
            scanTimeout = null
            stopScan()
            if (_devices.value.isEmpty()) {
                _message.value = "Aucun BJ_LED trouvé. Ferme l'app MohuanLED (une seule connexion à la fois)."
            }
        }
    }

    fun stopScan() {
        scanTimeout?.cancel()
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCb) }
        if (_status.value == Status.SCANNING) _status.value = Status.IDLE
    }

    // ---------- Connexion ----------

    fun connect(address: String) {
        stopScan()
        disconnect()
        val a = adapter
        if (a == null || !a.isEnabled) {
            _message.value = "Active le Bluetooth"
            return
        }
        val device = runCatching { a.getRemoteDevice(address) }.getOrNull() ?: return
        _message.value = null
        _status.value = Status.CONNECTING
        gatt = device.connectGatt(ctx, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        val g = gatt
        gatt = null
        writeChar = null
        writeAck?.complete(Unit)
        g?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        if (_status.value != Status.SCANNING) _status.value = Status.IDLE
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
            if (g != gatt) return
            if (newState == BluetoothProfile.STATE_CONNECTED && statusCode == BluetoothGatt.GATT_SUCCESS) {
                g.discoverServices()
            } else {
                writeChar = null
                gatt = null
                writeAck?.complete(Unit)
                runCatching { g.close() }
                _status.value = Status.IDLE
                _message.value = if (statusCode == BluetoothGatt.GATT_SUCCESS) "Déconnecté"
                else "Connexion perdue (code $statusCode)"
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            val c = g.services.flatMap { it.characteristics }
                .firstOrNull { it.uuid == BjProtocol.WRITE_UUID }
            if (c == null) {
                _message.value = "Caractéristique EE01 introuvable : ce n'est peut-être pas un BJ_LED"
                disconnect()
                return
            }
            writeChar = c
            _status.value = Status.CONNECTED
            wake.trySend(Unit)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, statusCode: Int) {
            writeAck?.complete(Unit)
        }
    }

    // ---------- Envoi ----------

    /** Met une trame en file. Une nouvelle trame avec la même clé remplace l'ancienne. */
    fun send(key: String, data: ByteArray) {
        synchronized(lock) {
            pending.remove(key)
            pending[key] = data
        }
        wake.trySend(Unit)
    }

    private suspend fun writerLoop() {
        while (true) {
            wake.receive()
            while (true) {
                val g = gatt ?: break
                val c = writeChar ?: break
                val data = synchronized(lock) {
                    val k = pending.keys.firstOrNull()
                    if (k != null) pending.remove(k) else null
                } ?: break

                val ack = CompletableDeferred<Unit>()
                writeAck = ack
                val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

                if (write(g, c, data, type)) {
                    withTimeoutOrNull(500) { ack.await() }
                }
                delay(12)
            }
        }
    }

    private fun write(g: BluetoothGatt, c: BluetoothGattCharacteristic, data: ByteArray, type: Int): Boolean =
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, data, type) == BluetoothStatusCodes.SUCCESS
            } else {
                writeLegacy(g, c, data, type)
            }
        }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun writeLegacy(g: BluetoothGatt, c: BluetoothGattCharacteristic, data: ByteArray, type: Int): Boolean {
        c.writeType = type
        c.value = data
        return g.writeCharacteristic(c)
    }
}
