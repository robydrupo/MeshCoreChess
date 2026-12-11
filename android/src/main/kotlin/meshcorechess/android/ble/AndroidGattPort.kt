package meshcorechess.android.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import java.util.UUID

/**
 * The real [GattPort]: Android's GATT client for one device (MES-24). Thin on purpose: every decision is in
 * [AndroidBlePeripheral], tested; this is checked on a phone with the owner's radio. The app asks for the Bluetooth
 * permissions before it gets here.
 */
@SuppressLint("MissingPermission")
class AndroidGattPort(private val context: Context, private val device: BluetoothDevice) : GattPort {

    @Volatile private var gatt: BluetoothGatt? = null

    override fun connect(events: GattEvents) {
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                val up = newState == BluetoothProfile.STATE_CONNECTED
                if (!up) {
                    g.close() // free Android's GATT client: it has only a few
                }
                events.connection(up, status)
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = events.servicesDiscovered(status)

            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = events.mtuChanged(mtu, status)

            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) =
                events.descriptorWritten(status)

            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) =
                events.characteristicWritten(status)

            // Android 13 and later
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) =
                events.characteristicChanged(c.uuid.toString(), value)

            // Android 12 and earlier
            @Deprecated("Android 13 calls the other one")
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    @Suppress("DEPRECATION")
                    events.characteristicChanged(c.uuid.toString(), c.value ?: ByteArray(0))
                }
            }
        }
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    override fun discoverServices(): Boolean = gatt?.discoverServices() ?: false

    override fun serviceUuids(): List<String> = gatt?.services?.map { it.uuid.toString() } ?: listOf()

    override fun requestMtu(mtu: Int): Boolean = gatt?.requestMtu(mtu) ?: false

    override fun enableNotifications(service: String, characteristic: String): Boolean {
        val g = gatt ?: return false
        val c = characteristic(g, service, characteristic) ?: return false
        if (!g.setCharacteristicNotification(c, true)) {
            return false
        }
        val cccd = c.getDescriptor(CCCD) ?: return false
        val on = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(cccd, on) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            cccd.value = on
            @Suppress("DEPRECATION")
            g.writeDescriptor(cccd)
        }
    }

    override fun write(service: String, characteristic: String, data: ByteArray): Boolean {
        val g = gatt ?: return false
        val c = characteristic(g, service, characteristic) ?: return false
        // with response: the radio's RX accepts only that (SerialBLEInterface.cpp:49)
        val type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(c, data, type) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            c.writeType = type
            @Suppress("DEPRECATION")
            c.value = data
            @Suppress("DEPRECATION")
            g.writeCharacteristic(c)
        }
    }

    override fun disconnect() {
        gatt?.disconnect()
        gatt?.close()
        gatt = null
    }

    private fun characteristic(g: BluetoothGatt, service: String, characteristic: String) =
        g.getService(UUID.fromString(service))?.getCharacteristic(UUID.fromString(characteristic))

    private companion object {
        /** The Client Characteristic Configuration descriptor, which switches notifications on (Bluetooth spec). */
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
