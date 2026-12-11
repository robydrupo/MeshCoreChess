package meshcorechess.android.ble

/**
 * What [AndroidBlePeripheral] needs from Android's Bluetooth GATT client, so its logic can be tested without a
 * phone. Each call only starts an operation (false: Android refused to start it); the answer comes later through
 * [GattEvents], on a Bluetooth thread. [AndroidGattPort] is the real one.
 */
interface GattPort {
    fun connect(events: GattEvents)
    fun discoverServices(): Boolean
    fun serviceUuids(): List<String>
    fun requestMtu(mtu: Int): Boolean
    /** Switches notifications on locally and writes the characteristic's notification descriptor (CCCD). */
    fun enableNotifications(service: String, characteristic: String): Boolean
    /** A write with response. */
    fun write(service: String, characteristic: String, data: ByteArray): Boolean
    fun disconnect()
}

/** Android's answers, as [android.bluetooth.BluetoothGattCallback] gives them; status 0 is success. */
interface GattEvents {
    fun connection(connected: Boolean, status: Int)
    fun servicesDiscovered(status: Int)
    fun mtuChanged(mtu: Int, status: Int)
    fun descriptorWritten(status: Int)
    fun characteristicWritten(status: Int)
    fun characteristicChanged(characteristic: String, value: ByteArray)
}
