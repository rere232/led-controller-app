package fr.ledlibre.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import fr.ledlibre.protocol.Hex
import fr.ledlibre.protocol.drivers.ConnectionSpec
import fr.ledlibre.protocol.drivers.Drivers
import fr.ledlibre.protocol.drivers.LedDriver
import fr.ledlibre.protocol.drivers.WriteType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Gestion BLE : scan, connexions multiples (une par ruban), reconnexion automatique,
 * et une file d'écriture « conflatée » par ruban (si tu glisses un slider, seule la dernière
 * couleur part, pas 300 trames en retard).
 */
@SuppressLint("MissingPermission") // les permissions sont demandées dans MainActivity
class LedBle(private val ctx: Context, private val scope: CoroutineScope) : LedLink {

    private val _status = MutableStateFlow(LinkStatus.IDLE)
    override val status: StateFlow<LinkStatus> = _status
    private val _devices = MutableStateFlow<List<FoundDevice>>(emptyList())
    override val devices: StateFlow<List<FoundDevice>> = _devices
    private val _message = MutableStateFlow<LinkMessage?>(null)
    override val message: StateFlow<LinkMessage?> = _message
    private val _connections = MutableStateFlow<Map<String, ConnectionState>>(emptyMap())
    override val connections: StateFlow<Map<String, ConnectionState>> = _connections
    private val _sentLog = MutableStateFlow<List<SentFrame>>(emptyList())
    override val sentLog: StateFlow<List<SentFrame>> = _sentLog
    private val _services = MutableStateFlow<List<GattServiceInfo>>(emptyList())
    override val services: StateFlow<List<GattServiceInfo>> = _services
    private val _rssi = MutableStateFlow<Int?>(null)
    override val rssi: StateFlow<Int?> = _rssi

    private val adapter get() = ctx.getSystemService(BluetoothManager::class.java)?.adapter

    private val conns = ConcurrentHashMap<String, Conn>()
    @Volatile private var scanning = false
    private var scanTimeout: Job? = null

    /** Ruban le plus récemment connecté : sujet du Diagnostic (services, RSSI). */
    @Volatile private var primary: String? = null

    /** Pilote de chaque ruban, fourni par le contrôleur ; null = essayer les connexions de tous les pilotes. */
    @Volatile private var resolver: (String) -> LedDriver? = { null }

    override fun setDriverResolver(resolver: (address: String) -> LedDriver) {
        this.resolver = resolver
    }

    // ---------- Scan ----------

    /** Appareils pertinents vus pendant ce scan ; la liste affichée en est tirée par [ScanSelection]. */
    private val candidates = ConcurrentHashMap<String, ScanCandidate>()

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord
            val candidate = ScanCandidate(
                address = result.device.address,
                name = record?.deviceName ?: result.device.name,
                rssi = result.rssi,
                services = record?.serviceUuids?.map { it.uuid }?.toSet().orEmpty(),
                manufacturerData = record?.manufacturerSpecificData?.let { m ->
                    (0 until m.size()).associate { m.keyAt(it) to m.valueAt(it) }
                }.orEmpty()
            )
            if (!ScanSelection.isRelevant(candidate)) return
            candidates[candidate.address] = candidate
            _devices.value = ScanSelection.select(candidates.values)
        }

        override fun onScanFailed(errorCode: Int) {
            _message.value = LinkMessage.ScanFailed(errorCode)
            scanning = false
            refreshStatus()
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
        candidates.clear()
        scanning = true
        refreshStatus()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, scanCb)
        scanTimeout?.cancel()
        scanTimeout = scope.launch {
            delay(10_000)
            scanTimeout = null
            stopScan()
            if (_devices.value.isEmpty()) _message.value = LinkMessage.NoDeviceFound
        }
    }

    override fun stopScan() {
        scanTimeout?.cancel()
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCb) }
        scanning = false
        refreshStatus()
    }

    // ---------- Connexions ----------

    override fun connect(address: String) {
        stopScan()
        if (conns[address] != null) return
        val a = adapter
        if (a == null || !a.isEnabled) {
            _message.value = LinkMessage.BluetoothOff
            return
        }
        _message.value = null
        val c = Conn(address)
        conns[address] = c
        c.open()
    }

    override fun disconnect(address: String) {
        conns.remove(address)?.close()
        if (primary == address) {
            primary = null
            _rssi.value = null
        }
        setState(address, null)
    }

    override fun disconnect() {
        conns.keys.toList().forEach(::disconnect)
    }

    override fun send(key: String, data: ByteArray) {
        conns.values.filter { it.connected }.forEach { it.enqueue(key, data) }
    }

    override fun send(address: String, key: String, data: ByteArray) {
        conns[address]?.takeIf { it.connected }?.enqueue(key, data)
    }

    override fun readRssi() {
        primary?.let { conns[it] }?.readRssi()
    }

    override fun clearLog() {
        _sentLog.value = emptyList()
    }

    private fun setState(address: String, s: ConnectionState?) {
        _connections.update { if (s == null) it - address else it + (address to s) }
        refreshStatus()
    }

    private fun refreshStatus() {
        val states = _connections.value.values
        _status.value = when {
            scanning -> LinkStatus.SCANNING
            states.any { it.phase == ConnectionPhase.CONNECTED } -> LinkStatus.CONNECTED
            states.isNotEmpty() -> LinkStatus.CONNECTING
            else -> LinkStatus.IDLE
        }
    }

    private fun connectedCount(except: String) =
        _connections.value.count { (a, s) -> a != except && s.phase == ConnectionPhase.CONNECTED }

    /** Une connexion voulue vers un ruban : un seul BluetoothGatt, fermé à chaque déconnexion. */
    private inner class Conn(val address: String) {
        @Volatile private var gatt: BluetoothGatt? = null
        @Volatile private var writeChar: BluetoothGattCharacteristic? = null
        @Volatile private var writeAck: CompletableDeferred<Unit>? = null
        @Volatile private var wanted = true
        private var attempt = 0
        private var quickRetries = 0
        private var retryJob: Job? = null
        private val lock = Any()
        private val pending = LinkedHashMap<String, ByteArray>()
        private val wake = Channel<Unit>(Channel.CONFLATED)
        private val limiter = FrameRateLimiter()
        private val writer = scope.launch { writerLoop() }

        /** Connexion retenue pour ce ruban, d'après son pilote. */
        @Volatile private var spec: ConnectionSpec? = null

        /** Caractéristique d'écriture trouvée, utilisée une fois l'abonnement aux notifications fait. */
        @Volatile private var located: BluetoothGattCharacteristic? = null

        private var readyJob: Job? = null

        val connected get() = writeChar != null

        fun open() {
            if (!wanted) return
            val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull()
            if (device == null) {
                scheduleRetry(BluetoothGatt.GATT_FAILURE)
                return
            }
            val phase = if (attempt == 0 && quickRetries == 0) ConnectionPhase.CONNECTING else ConnectionPhase.RECONNECTING
            setState(address, ConnectionState(phase, attempt))
            gatt = device.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE)
        }

        fun close() {
            wanted = false
            retryJob?.cancel()
            writer.cancel()
            releaseGatt()
        }

        private fun releaseGatt() {
            val g = gatt
            gatt = null
            writeChar = null
            located = null
            readyJob?.cancel()
            writeAck?.complete(Unit)
            g?.let {
                runCatching { it.disconnect() }
                runCatching { it.close() }
            }
        }

        private fun scheduleRetry(statusCode: Int) {
            releaseGatt()
            if (!wanted) return
            val others = connectedCount(address)
            if (ReconnectPolicy.looksLikeConnectionLimit(statusCode, others)) {
                _message.value = LinkMessage.TooManyConnections(others)
            }
            val d = ReconnectPolicy.after(statusCode, quickRetries, attempt)
            quickRetries = d.nextQuickRetries
            attempt = d.nextAttempt
            if (!d.quick && ReconnectPolicy.looksUnreachable(attempt, others)) _message.value = LinkMessage.Unreachable
            setState(address, ConnectionState(ConnectionPhase.RECONNECTING, attempt, System.currentTimeMillis() + d.delayMs))
            retryJob?.cancel()
            retryJob = scope.launch {
                delay(d.delayMs)
                open()
            }
        }

        fun enqueue(key: String, data: ByteArray) {
            synchronized(lock) {
                pending.remove(key)
                pending[key] = data
            }
            wake.trySend(Unit)
        }

        fun readRssi() {
            runCatching { gatt?.readRemoteRssi() }
        }

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
                if (g != gatt) return
                if (newState == BluetoothProfile.STATE_CONNECTED && statusCode == BluetoothGatt.GATT_SUCCESS) {
                    g.discoverServices()
                    return
                }
                if (primary == address) _rssi.value = null
                if (!wanted) {
                    releaseGatt()
                    return
                }
                if (connected) {
                    _message.value = if (statusCode == BluetoothGatt.GATT_SUCCESS) LinkMessage.Disconnected
                    else LinkMessage.ConnectionLost(statusCode)
                }
                scheduleRetry(statusCode)
            }

            override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
                // Gardé même si ce n'est pas un BJ_LED : c'est justement utile au diagnostic.
                _services.value = g.services.map { s ->
                    GattServiceInfo(s.uuid.toString(), s.characteristics.map { GattCharInfo(it.uuid.toString(), it.propertySet()) })
                }
                // Connexion du pilote de ce ruban, sinon celle d'un autre pilote connu.
                val found = Drivers.locate(g.services.map { s -> s.uuid to s.characteristics.map { it.uuid } }, resolver(address))
                val c = found?.let { g.getService(it.service)?.getCharacteristic(it.spec.write) }
                if (found == null || c == null) {
                    // Aucun pilote ne sait parler à cet appareil : inutile d'insister.
                    _message.value = LinkMessage.NotABjLed
                    disconnect(address)
                    return
                }
                spec = found.spec
                located = c
                // Abonnement aux notifications d'abord : Android ne fait qu'une opération GATT à la fois.
                if (!subscribe(g, found.spec.notify)) {
                    ready()
                    return
                }
                readyJob?.cancel()
                readyJob = scope.launch {
                    delay(NOTIFY_SETUP_TIMEOUT_MS)
                    ready()
                }
            }

            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, statusCode: Int) {
                if (g != gatt || d.uuid != CCCD) return
                readyJob?.cancel()
                ready()
            }

            @Deprecated("Remplacé par la variante avec valeur sur Android 13+")
            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
                // Android 13+ appelle la variante ci-dessous : on évite les doublons.
                if (Build.VERSION.SDK_INT < 33) c.value?.let(::received)
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                received(value)
            }

            override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, statusCode: Int) {
                if (statusCode == BluetoothGatt.GATT_SUCCESS && address == primary) _rssi.value = rssi
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, statusCode: Int) {
                writeAck?.complete(Unit)
            }
        }

        /** Active les notifications de [notify] s'il existe ; true si l'écriture du descripteur est partie. */
        private fun subscribe(g: BluetoothGatt, notify: UUID?): Boolean {
            val c = notify?.let { n -> g.services.firstNotNullOfOrNull { it.getCharacteristic(n) } }
            val d = c?.getDescriptor(CCCD)
            if (c == null || d == null || !runCatching { g.setCharacteristicNotification(c, true) }.getOrDefault(false)) return false
            val value = if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            } else {
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            }
            return writeDescriptor(g, d, value)
        }

        /** Connexion utilisable : trames d'initialisation du pilote en tête de file, puis le reste. */
        @Synchronized
        private fun ready() {
            val c = located
            if (c == null || writeChar != null) return
            val init = spec?.initFrames.orEmpty()
            if (init.isNotEmpty()) {
                synchronized(lock) {
                    val rest = LinkedHashMap(pending)
                    pending.clear()
                    init.forEachIndexed { i, f -> pending["$KEY_INIT$i"] = f }
                    pending.putAll(rest)
                }
            }
            writeChar = c
            attempt = 0
            quickRetries = 0
            primary = address
            setState(address, ConnectionState(ConnectionPhase.CONNECTED))
            wake.trySend(Unit)
        }

        /** Notification du contrôleur : visible dans le journal du Diagnostic. */
        private fun received(value: ByteArray) {
            val f = SentFrame(System.currentTimeMillis(), KEY_NOTIFY, Hex.format(value), true, address, incoming = true)
            _sentLog.update { it.appendCapped(f) }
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
                    val type = writeTypeFor(c, spec?.writeType ?: WriteType.AUTO)

                    val written = write(g, c, data, type)
                    limiter.markSent()
                    if (written) withTimeoutOrNull(500) { ack.await() }
                    _sentLog.update {
                        it.appendCapped(SentFrame(System.currentTimeMillis(), key, Hex.format(data), written, address))
                    }
                }
            }
        }
    }

    private fun BluetoothGattCharacteristic.propertySet(): Set<GattProperty> = buildSet {
        if (properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) add(GattProperty.READ)
        if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add(GattProperty.WRITE)
        if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add(GattProperty.WRITE_NO_RESPONSE)
        if (properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add(GattProperty.NOTIFY)
        if (properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add(GattProperty.INDICATE)
    }

    private fun writeTypeFor(c: BluetoothGattCharacteristic, wanted: WriteType): Int = when (wanted) {
        WriteType.WITH_RESPONSE -> BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        WriteType.WITHOUT_RESPONSE -> BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        WriteType.AUTO -> if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
    }

    private fun writeDescriptor(g: BluetoothGatt, d: BluetoothGattDescriptor, value: ByteArray): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(d, value) == BluetoothStatusCodes.SUCCESS
        } else {
            writeDescriptorLegacy(g, d, value)
        }
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun writeDescriptorLegacy(g: BluetoothGatt, d: BluetoothGattDescriptor, value: ByteArray): Boolean {
        d.value = value
        return g.writeDescriptor(d)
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

    private companion object {
        /** Descripteur standard « Client Characteristic Configuration » (abonnement aux notifications). */
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        /** Sans réponse à l'abonnement, on utilise la connexion quand même. */
        const val NOTIFY_SETUP_TIMEOUT_MS = 1_500L
        const val KEY_INIT = "init"
        const val KEY_NOTIFY = "notify"
    }
}
