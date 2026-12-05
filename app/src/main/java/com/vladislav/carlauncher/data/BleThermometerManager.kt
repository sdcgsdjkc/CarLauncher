package com.vladislav.carlauncher.data

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.UUID

@SuppressLint("MissingPermission")
class BleThermometerManager(private val context: Context) {

    companion object {
        private val TEMP_HUM_CHAR = UUID.fromString("ebe0ccc1-7a0a-4b0c-8a1a-6ff2997da3a6")
        private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val BATTERY_CHAR = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

        private val KNOWN_PREFIXES = listOf("LYWSD", "MJ_HT", "MHO-C", "CGG", "CGDK")
    }

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private var scanner: BluetoothLeScanner? = null
    private val gatts = java.util.concurrent.ConcurrentHashMap<String, BluetoothGatt>()
    private val handler = Handler(Looper.getMainLooper())
    private val activeMacs = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    var onDeviceFound: ((mac: String, name: String) -> Unit)? = null
    var onDataReceived: ((mac: String, temp: Float, humidity: Int) -> Unit)? = null
    var onBatteryReceived: ((mac: String, battery: Int) -> Unit)? = null
    var onConnectionChanged: ((mac: String, connected: Boolean) -> Unit)? = null

    val isScanning: Boolean get() = scanner != null

    fun startScan(timeoutMs: Long = 12000) {
        val leScanner = adapter?.bluetoothLeScanner ?: return
        scanner = leScanner
        try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            leScanner.startScan(null, settings, scanCallback)
            handler.postDelayed({ stopScan() }, timeoutMs)
        } catch (_: Exception) {
            scanner = null
        }
    }

    fun stopScan() {
        try { scanner?.stopScan(scanCallback) } catch (_: Exception) {}
        scanner = null
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = device.name ?: return
            if (KNOWN_PREFIXES.any { name.contains(it, ignoreCase = true) }) {
                onDeviceFound?.invoke(device.address, name)
            }
        }
    }

    fun connect(mac: String) {
        activeMacs.add(mac)
        if (gatts.containsKey(mac)) return
        val device = try { adapter?.getRemoteDevice(mac) } catch (_: Exception) { null } ?: return
        val gatt = device.connectGatt(context, true, gattCallback) ?: return
        gatts[mac] = gatt
    }

    fun disconnect(mac: String) {
        activeMacs.remove(mac)
        gatts.remove(mac)?.let { gatt ->
            try { gatt.disconnect(); gatt.close() } catch (_: Exception) {}
        }
        onConnectionChanged?.invoke(mac, false)
    }

    fun disconnectAll() {
        activeMacs.clear()
        gatts.values.forEach { gatt ->
            try { gatt.disconnect(); gatt.close() } catch (_: Exception) {}
        }
        gatts.clear()
    }

    @Suppress("DEPRECATION")
    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val mac = gatt.device.address
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                gatts[mac] = gatt
                onConnectionChanged?.invoke(mac, true)
                gatt.discoverServices()
            } else {
                gatts.remove(mac)
                try { gatt.close() } catch (_: Exception) {}
                onConnectionChanged?.invoke(mac, false)
                if (mac in activeMacs) {
                    handler.postDelayed({ if (mac in activeMacs) connect(mac) }, 5000)
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) return
            for (service in gatt.services) {
                val tempChar = service.getCharacteristic(TEMP_HUM_CHAR)
                if (tempChar != null) {
                    gatt.setCharacteristicNotification(tempChar, true)
                    val desc = tempChar.getDescriptor(CCCD)
                    if (desc != null) {
                        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        gatt.writeDescriptor(desc)
                    }
                }
                val battChar = service.getCharacteristic(BATTERY_CHAR)
                if (battChar != null) {
                    handler.postDelayed({
                        try { gatt.readCharacteristic(battChar) } catch (_: Exception) {}
                    }, 1500)
                }
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (characteristic.uuid == TEMP_HUM_CHAR) {
                val value = characteristic.value ?: return
                if (value.size >= 3) {
                    val raw = (value[0].toInt() and 0xFF) or ((value[1].toInt() and 0xFF) shl 8)
                    val temp = (if (raw > 32767) raw - 65536 else raw) / 100f
                    val hum = value[2].toInt() and 0xFF
                    onDataReceived?.invoke(gatt.device.address, temp, hum)
                }
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == BATTERY_CHAR) {
                val raw = characteristic.value?.firstOrNull() ?: return
                val bat = raw.toInt() and 0xFF
                onBatteryReceived?.invoke(gatt.device.address, bat)
            }
        }
    }
}
