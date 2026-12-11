package meshcorechess.android.ble

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.function.Consumer
import meshcorechess.ble.BlePeripheral

/**
 * A companion radio over Android's Bluetooth (MES-24), for the shared [meshcorechess.ble.BleRadioLink]. Android runs
 * one GATT operation at a time and answers each later on a Bluetooth thread; the link calls these methods one at a
 * time on its own thread, so each starts one operation and waits for its answer, up to [timeoutMillis]. A refusal,
 * a failure, a timeout or a drop throws, which the link reports as "not found". A drop after connecting is reported
 * once to [onDisconnected]; [disconnect] is not a drop.
 */
class AndroidBlePeripheral(
    private val port: GattPort,
    private val name: String,
    private val timeoutMillis: Long = 10_000,
) : BlePeripheral {

    /** One answer from Android: which operation, and whether it worked. */
    private data class Answer(val op: String, val ok: Boolean)

    private val answers = LinkedBlockingQueue<Answer>()
    @Volatile private var connected = false
    @Volatile private var dropListener: Runnable? = null
    @Volatile private var onData: Consumer<ByteArray>? = null
    @Volatile private var dataCharacteristic: String? = null

    private val events = object : GattEvents {
        override fun connection(connected: Boolean, status: Int) {
            if (connected && status == 0) {
                answers += Answer(CONNECT, true)
            } else {
                answers += Answer(DROP, false)
                if (this@AndroidBlePeripheral.connected) {
                    this@AndroidBlePeripheral.connected = false
                    dropListener?.run()
                }
            }
        }

        override fun servicesDiscovered(status: Int) {
            answers += Answer(DISCOVER, status == 0)
        }

        override fun mtuChanged(mtu: Int, status: Int) {
            answers += Answer(MTU, status == 0)
        }

        override fun descriptorWritten(status: Int) {
            answers += Answer(NOTIFY, status == 0)
        }

        override fun characteristicWritten(status: Int) {
            answers += Answer(WRITE, status == 0)
        }

        override fun characteristicChanged(characteristic: String, value: ByteArray) {
            if (characteristic.equals(dataCharacteristic, ignoreCase = true)) {
                onData?.accept(value.clone())
            }
        }
    }

    override fun name(): String = name

    override fun connect() {
        connected = false
        answers.clear()
        port.connect(events)
        await(CONNECT)
        connected = true
        step(DISCOVER) { port.discoverServices() }
        // the radio's frames are up to 176 bytes; Android starts at 23 (ESP32 offers 176, nRF52 more)
        step(MTU) { port.requestMtu(MTU_WANTED) }
    }

    override fun disconnect() {
        connected = false // ours: not a drop
        port.disconnect()
    }

    override fun serviceUuids(): List<String> = port.serviceUuids()

    override fun subscribe(service: String, characteristic: String, onData: Consumer<ByteArray>) {
        dataCharacteristic = characteristic
        this.onData = onData
        step(NOTIFY) { port.enableNotifications(service, characteristic) }
    }

    override fun write(service: String, characteristic: String, data: ByteArray) {
        step(WRITE) { port.write(service, characteristic, data) }
    }

    override fun onDisconnected(listener: Runnable) {
        dropListener = listener
    }

    private fun step(op: String, start: () -> Boolean) {
        if (!connected) {
            throw IllegalStateException("not connected: $op") // dropped (reported already) or disconnected
        }
        answers.clear()
        if (!start()) {
            throw IllegalStateException("Android refused to start: $op")
        }
        await(op)
    }

    private fun await(op: String) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        while (true) {
            val left = deadline - System.nanoTime()
            val a = answers.poll(maxOf(0, left), TimeUnit.NANOSECONDS)
                ?: throw IllegalStateException("no answer in $timeoutMillis ms: $op")
            when {
                a.op == DROP -> throw IllegalStateException("the radio went away during: $op")
                a.op != op -> continue // a late answer to an earlier step
                !a.ok -> throw IllegalStateException("failed: $op")
                else -> return
            }
        }
    }

    private companion object {
        const val CONNECT = "connect"
        const val DISCOVER = "discover"
        const val MTU = "mtu"
        const val NOTIFY = "notify"
        const val WRITE = "write"
        const val DROP = "drop"
        const val MTU_WANTED = 185
    }
}
