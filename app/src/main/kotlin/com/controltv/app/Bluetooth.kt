package com.controltv.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.controltv.core.HidTv
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** Un aparato que apareció al buscar. [likely]: se anuncia como televisor. */
data class BtDevice(val address: String, val name: String, val likely: Boolean)

/** El celular no deja que una app se presente como control Bluetooth. */
class NoHid : Exception("Este celular no permite usarse como control Bluetooth")
/** El televisor o el celular rechazaron el emparejamiento, o nadie lo aceptó a tiempo. */
class NotBonded : Exception("No se completó el emparejamiento")

/** El celular como control Bluetooth. Android solo lo permite con la app a la vista: al salir se suelta con [release]. */
interface Bluetooth {
    val present: Boolean
    /** Android 11 y anteriores solo muestran aparatos cercanos si la Ubicación está encendida. */
    val needsLocation get() = Build.VERSION.SDK_INT <= Build.VERSION_CODES.R
    val on: Boolean
    fun allowed(): Boolean
    /** Aparatos cercanos, según van apareciendo. Termina solo a los pocos segundos. */
    fun search(): Flow<BtDevice>
    /** Se presenta como control. Lanza [NoHid] si el celular no lo permite. */
    suspend fun register()
    /** Conecta con [address]; con [pairing], lo empareja antes si hace falta. */
    suspend fun connect(address: String, pairing: Boolean = false, onLost: (Exception) -> Unit = {}): HidTv
    /** Espera a que un televisor encuentre a este celular y se conecte. */
    suspend fun incoming(): BtDevice
    fun release()

    companion object {
        val permissions: Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

        fun of(app: Application): Bluetooth {
            // Solo en la versión de desarrollo y en el emulador, que no tiene televisores cerca.
            val pretend = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 && Build.HARDWARE == "ranchu"
            return if (pretend) PretendBluetooth() else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PhoneBluetooth(app) else NoBluetooth
        }
    }
}

private object NoBluetooth : Bluetooth {
    override val present = false
    override val on = false
    override fun allowed() = false
    override fun search() = flow<BtDevice> {}
    override suspend fun register() = throw NoHid()
    override suspend fun connect(address: String, pairing: Boolean, onLost: (Exception) -> Unit) = throw NoHid()
    override suspend fun incoming() = throw NoHid()
    override fun release() {}
}

@SuppressLint("MissingPermission")   // se piden antes de entrar; si se quitan después, falla como cualquier desconexión
@RequiresApi(Build.VERSION_CODES.P)
private class PhoneBluetooth(private val app: Application) : Bluetooth {
    private val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
    private val order = Mutex()
    @Volatile private var session: Session? = null
    @Volatile private var turn = 0

    override val present get() = adapter != null
    override val on get() = adapter?.isEnabled == true
    override fun allowed() = Bluetooth.permissions.all { app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** El registro del celular como control, y qué aparatos están conectados a él. */
    private inner class Session(val hid: BluetoothHidDevice) : BluetoothHidDevice.Callback() {
        val registered = CompletableDeferred<Boolean>()
        val linked = MutableStateFlow<BluetoothDevice?>(null)
        @Volatile var onLost: ((Exception) -> Unit)? = null

        override fun onAppStatusChanged(device: BluetoothDevice?, isRegistered: Boolean) {
            if (isRegistered) { registered.complete(true); return }
            // También llega si se apaga el Bluetooth u otra app toma el lugar.
            registered.complete(false)
            if (session === this) session = null
            drop()
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) linked.value = device
            else if (state == BluetoothProfile.STATE_DISCONNECTED && linked.value == device) drop()
        }

        fun drop() {
            linked.value = null
            val tell = onLost
            onLost = null
            tell?.invoke(IOException("se cortó el Bluetooth"))
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val size = when (id.toInt()) { HidTv.KEYBOARD -> 8; HidTv.MEDIA -> 2; HidTv.MOUSE -> 4; else -> null }
            if (type == BluetoothHidDevice.REPORT_TYPE_INPUT && size != null) hid.replyReport(device, type, id, ByteArray(size))
            else hid.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) { hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS) }
    }

    private suspend fun open(): Session = order.withLock {
        session?.let { return it }
        val adapter = adapter ?: throw NoHid()
        if (!on) throw IOException("Bluetooth apagado")
        val proxy = CompletableDeferred<BluetoothHidDevice>()
        val asked = adapter.getProfileProxy(app, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, service: BluetoothProfile) {
                // Si ya nadie lo espera, se devuelve.
                if (!proxy.complete(service as BluetoothHidDevice)) adapter.closeProfileProxy(profile, service)
            }
            override fun onServiceDisconnected(profile: Int) { session?.let { session = null; it.drop() } }
        }, BluetoothProfile.HID_DEVICE)
        if (!asked) throw NoHid()
        val hid = withTimeoutOrNull(5000) { proxy.await() } ?: run { proxy.cancel(); throw NoHid() }
        val sdp = BluetoothHidDeviceAppSdpSettings("Control TV", "Control remoto", "Control TV", BluetoothHidDevice.SUBCLASS1_COMBO, HidTv.descriptor)
        // Justo después de volver a la app puede negarse: todavía no la ve en pantalla, o no terminó de soltar el registro anterior.
        repeat(4) { attempt ->
            val made = Session(hid)
            var ready = false
            try {
                val accepted = hid.registerApp(sdp, null, null, app.mainExecutor, made)
                ready = accepted && withTimeoutOrNull(3000) { made.registered.await() } == true
                if (ready) { session = made; return made }
            } finally {
                if (!ready) runCatching { hid.unregisterApp() }   // también si se canceló a la mitad
            }
            delay(400L * (attempt + 1))
        }
        adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid)
        throw NoHid()
    }

    override suspend fun register() { open() }

    override fun search(): Flow<BtDevice> = callbackFlow {
        val adapter = adapter ?: run { close(); return@callbackFlow }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED) { close(); return }
                intent.device()?.let { it.shown(intent.getStringExtra(BluetoothDevice.EXTRA_NAME)) }?.let { trySend(it) }
            }
        }
        listen(receiver, BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED, android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        // Los ya emparejados no siempre aparecen al buscar.
        adapter.bondedDevices.orEmpty().mapNotNull { it.shown(null) }.filter { it.likely }.forEach { trySend(it) }
        if (!adapter.startDiscovery()) close()
        awaitClose { app.unregisterReceiver(receiver); adapter.cancelDiscovery() }
    }

    /** Los teléfonos, relojes y audífonos no se muestran. Sin nombre no se podría saber qué es. */
    private fun BluetoothDevice.shown(announced: String?): BtDevice? {
        val label = (announced ?: name)?.trim()?.ifEmpty { null } ?: return null
        val kind = bluetoothClass
        val screen = kind?.deviceClass in screens
        val named = Regex("\\btv\\b|televi|chromecast", RegexOption.IGNORE_CASE).containsMatchIn(label)
        if (!screen && !named && kind?.majorDeviceClass in others) return null
        return BtDevice(address, label, screen || named)
    }

    override suspend fun connect(address: String, pairing: Boolean, onLost: (Exception) -> Unit): HidTv {
        val mine = ++turn
        val now = open()
        val device = adapter!!.getRemoteDevice(address)
        adapter.cancelDiscovery()
        val fresh = pairing && device.bondState != BluetoothDevice.BOND_BONDED
        if (fresh) bond(device)
        if (now.linked.value != device) {
            // Recién emparejado, el televisor tarda unos segundos en averiguar que esto es un control.
            val done = withTimeoutOrNull(if (pairing) 25_000L else 10_000L) {
                while (now.linked.value != device) {
                    if (session !== now) throw IOException("se cortó el Bluetooth")
                    if (now.hid.getConnectionState(device) == BluetoothProfile.STATE_DISCONNECTED) now.hid.connect(device)
                    withTimeoutOrNull(4000) { now.linked.first { it == device } }
                }
            }
            if (done == null) {
                now.hid.disconnect(device)
                throw IOException("el televisor no contestó")
            }
        }
        now.onLost = onLost
        // Pudo cortarse justo antes de quedar escuchando.
        if (now.linked.value != device) throw IOException("se cortó el Bluetooth")
        return HidTv(address, { id, data -> now.hid.sendReport(device, id, data) }, {
            // Si ya hay otra conexión en marcha, cortar aquí la tumbaría.
            if (mine == turn && session === now) { now.onLost = null; runCatching { now.hid.disconnect(device) } }
        })
    }

    private suspend fun bond(device: BluetoothDevice) {
        val result = CompletableDeferred<Boolean>()
        var started = false
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.device() != device) return
                when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, 0)) {
                    BluetoothDevice.BOND_BONDING -> started = true
                    BluetoothDevice.BOND_BONDED -> result.complete(true)
                    BluetoothDevice.BOND_NONE -> if (started) result.complete(false)
                }
            }
        }
        listen(receiver, BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        try {
            if (!device.createBond() && device.bondState == BluetoothDevice.BOND_NONE) throw NotBonded()
            if (device.bondState == BluetoothDevice.BOND_BONDED) return
            if (withTimeoutOrNull(60_000) { result.await() } != true) throw NotBonded()
        } finally {
            app.unregisterReceiver(receiver)
        }
    }

    override suspend fun incoming(): BtDevice {
        val device = open().linked.filterNotNull().first()
        return BtDevice(device.address, device.name?.trim()?.ifEmpty { null } ?: "Televisor", true)
    }

    override fun release() {
        turn++
        val now = session ?: return
        session = null
        now.onLost = null
        runCatching {
            now.linked.value?.let(now.hid::disconnect)
            now.hid.unregisterApp()
            adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, now.hid)
        }
    }

    // Los avisos los envía el sistema; por eso el receptor tiene que admitir los que vienen de fuera de la app.
    private fun listen(receiver: BroadcastReceiver, vararg actions: String) {
        ContextCompat.registerReceiver(app, receiver, IntentFilter().apply { actions.forEach(::addAction) }, ContextCompat.RECEIVER_EXPORTED)
    }

    @Suppress("DEPRECATION") private fun Intent.device(): BluetoothDevice? = getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)

    private companion object {
        val screens = setOf(BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER, BluetoothClass.Device.AUDIO_VIDEO_VIDEO_MONITOR, BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX)
        val others = setOf(BluetoothClass.Device.Major.PHONE, BluetoothClass.Device.Major.COMPUTER, BluetoothClass.Device.Major.WEARABLE, BluetoothClass.Device.Major.PERIPHERAL, BluetoothClass.Device.Major.HEALTH, BluetoothClass.Device.Major.TOY)
    }
}

/** Televisor de mentira para recorrer las pantallas en el emulador. Lo que se envía queda en el registro. */
private class PretendBluetooth : Bluetooth {
    private var granted = false
    private var fails = 1
    override val present = true
    override val on = true
    override fun allowed() = granted.also { granted = true }   // la primera vez se ve la explicación
    override fun search() = flow {
        delay(800); emit(BtDevice("AA:AA:AA:AA:AA:01", "Parlante cocina", false))
        delay(800); emit(BtDevice("AA:AA:AA:AA:AA:02", "TV DE PRUEBA", true))
        delay(3000)
    }
    override suspend fun register() = delay(200)
    override suspend fun connect(address: String, pairing: Boolean, onLost: (Exception) -> Unit): HidTv {
        delay(1500)
        if (pairing && fails-- > 0) throw NotBonded()
        return HidTv(address, { id, data -> Log.i("ControlTvBt", "$id ${data.joinToString(" ")}"); true }, {})
    }
    override suspend fun incoming(): BtDevice { delay(4000); return BtDevice("AA:AA:AA:AA:AA:02", "TV DE PRUEBA", true) }
    override fun release() {}
}
