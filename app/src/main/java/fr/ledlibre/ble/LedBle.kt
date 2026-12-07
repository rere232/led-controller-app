package fr.ledlibre.ble

import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.Hex
import kotlinx.coroutines.flow.update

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
class LedBle(private val ctx: Context, private val scope: CoroutineScope) : LedLink {

    private val _status = MutableStateFlow(LinkStatus.IDLE)
    override val status: StateFlow<LinkStatus> = _status
    private val _devices = MutableStateFlow<List<FoundDevice>>(emptyList())
    override val devices: StateFlow<List<FoundDevice>> = _devices
    private val _message = MutableStateFlow<LinkMessage?>(null)
    override val message: StateFlow<LinkMessage?> = _message
    private val _sentLog = MutableStateFlow<List<SentFrame>>(emptyList())
    override val sentLog: StateFlow<List<SentFrame>> = _sentLog
    private val _services = MutableStateFlow<List<GattServiceInfo>>(emptyList())
    override val services: StateFlow<List<GattServiceInfo>> = _services
    private val _rssi = MutableStateFlow<Int?>(null)
    override val rssi: StateFlow<Int?> = _rssi

    private val adapter get() = ctx.getSystemService(BluetoothManager::class.java)?.adapter

    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var writeChar: BluetoothGattCharacteristic? = null
    @Volatile private var writeAck: CompletableDeferred<Unit>? = null

    private val lock = Any()
    private val pending = LinkedHashMap<String, ByteArray>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var scanTimeout: Job? = null
    private val limiter = FrameRateLimiter()

    init {
        scope.launch { writerLoop() }
    }

    // ---------- Scan ----------

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name
            val addr = result.device.address
            if (name == BjProtocol.DEVICE_NAME || addr.startsWith("FF:FF")) {
                val list = _devices.value.filter { it.address != addr } + FoundDevice(addr, name, result.rssi)
                _devices.value = list.sortedByDescending { it.rssi }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _message.value = LinkMessage.ScanFailed(errorCode)
            _status.value = LinkStatus.IDLE
        }
    }

    override fun startScan() {
        val a = adapter
        if (a == null || !a.isEnabled) {
            _message.value = LinkMessage.BluetoothOff
            return
        }
        val scanner = a.bluetoothLeScanner ?: return
        _message.value = null
        _devices.value = emptyList()
        _status.value = LinkStatus.SCANNING
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, scanCb)
        scanTimeout?.cancel()
        scanTimeout = scope.launch {
            delay(10_000)
            scanTimeout = null
            stopScan()
            if (_devices.value.isEmpty()) {
                _message.value = LinkMessage.NoDeviceFound
            }
        }
    }

    override fun stopScan() {
        scanTimeout?.cancel()
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCb) }
        if (_status.value == LinkStatus.SCANNING) _status.value = LinkStatus.IDLE
    }

    // ---------- Connexion ----------

    override fun connect(address: String) {
        stopScan()
        disconnect()
        val a = adapter
        if (a == null || !a.isEnabled) {
            _message.value = LinkMessage.BluetoothOff
            return
        }
        val device = runCatching { a.getRemoteDevice(address) }.getOrNull() ?: return
        _message.value = null
        _services.value = emptyList()
        _status.value = LinkStatus.CONNECTING
        gatt = device.connectGatt(ctx, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    override fun disconnect() {
        val g = gatt
        gatt = null
        writeChar = null
        writeAck?.complete(Unit)
        _rssi.value = null
        g?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        if (_status.value != LinkStatus.SCANNING) _status.value = LinkStatus.IDLE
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
                _rssi.value = null
                runCatching { g.close() }
                _status.value = LinkStatus.IDLE
                _message.value = if (statusCode == BluetoothGatt.GATT_SUCCESS) LinkMessage.Disconnected
                else LinkMessage.ConnectionLost(statusCode)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            // Gardé même si ce n'est pas un BJ_LED : c'est justement utile au diagnostic.
            _services.value = g.services.map { s ->
                GattServiceInfo(s.uuid.toString(), s.characteristics.map { GattCharInfo(it.uuid.toString(), it.propertySet()) })
            }
            val c = g.services.flatMap { it.characteristics }
                .firstOrNull { it.uuid == BjProtocol.WRITE_UUID }
            if (c == null) {
                _message.value = LinkMessage.NotABjLed
                disconnect()
                return
            }
            writeChar = c
            _status.value = LinkStatus.CONNECTED
            wake.trySend(Unit)
        }

        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, statusCode: Int) {
            if (statusCode == BluetoothGatt.GATT_SUCCESS) _rssi.value = rssi
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, statusCode: Int) {
            writeAck?.complete(Unit)
        }
    }

    // ---------- Envoi ----------

    override fun send(key: String, data: ByteArray) {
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
                // Attente avant de dépiler : si la couleur change entre-temps, c'est la plus récente qui part.
                limiter.awaitSlot()
                val (key, data) = synchronized(lock) {
                    val k = pending.keys.firstOrNull()
                    if (k != null) k to pending.remove(k)!! else null
                } ?: break

                val ack = CompletableDeferred<Unit>()
                writeAck = ack
                val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

                val written = write(g, c, data, type)
                limiter.markSent()
                if (written) {
                    withTimeoutOrNull(500) { ack.await() }
                }
                _sentLog.update { it.appendCapped(SentFrame(System.currentTimeMillis(), key, Hex.format(data), written)) }
            }
        }
    }

    override fun readRssi() {
        runCatching { gatt?.readRemoteRssi() }
    }

    override fun clearLog() {
        _sentLog.value = emptyList()
    }

    private fun BluetoothGattCharacteristic.propertySet(): Set<GattProperty> = buildSet {
        if (properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) add(GattProperty.READ)
        if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add(GattProperty.WRITE)
        if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add(GattProperty.WRITE_NO_RESPONSE)
        if (properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add(GattProperty.NOTIFY)
        if (properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add(GattProperty.INDICATE)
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
