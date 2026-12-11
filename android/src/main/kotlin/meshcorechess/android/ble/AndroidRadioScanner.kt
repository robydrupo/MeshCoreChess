package meshcorechess.android.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import meshcorechess.android.Scan
import meshcorechess.ble.Radios

/** A device heard by a scan: its advertised name (kept in memory only, never logged) and the device to connect. */
class FoundRadio(val name: String, val device: BluetoothDevice)

/**
 * Scans with Android's Bluetooth for [millis] (listening only) and answers on the main thread with what
 * [Radios.shown] lists. Checked on a phone with the owner's radio; the decisions are in [Radios], tested.
 */
@SuppressLint("MissingPermission")
class AndroidRadioScanner(private val context: Context, private val millis: Long = 5_000) {

    private val main = Handler(Looper.getMainLooper())

    fun scan(all: Boolean, done: (Scan<FoundRadio>) -> Unit) {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            done(Scan.Problem("This phone has no Bluetooth."))
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (!adapter.isEnabled || scanner == null) {
            done(Scan.Problem("Bluetooth is off. Switch it on and scan again."))
            return
        }
        val heard = LinkedHashMap<String, Radios.Heard<FoundRadio>>() // by address: a device advertises often
        var failed = false
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: return
                val radio = FoundRadio(name, result.device)
                main.post { heard[result.device.address] = Radios.Heard(radio, name, result.rssi, result.isConnectable) }
            }

            override fun onScanFailed(errorCode: Int) {
                main.post { failed = true }
            }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, callback)
        main.postDelayed({
            runCatching { scanner.stopScan(callback) }
            done(
                if (failed) Scan.Problem("Scanning failed. Is Bluetooth allowed for this app?")
                else Scan.Found(Radios.shown(heard.values.toList(), all)),
            )
        }, millis)
    }
}
