package meshcorechess.android.ble

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The radio's Bluetooth on Android (MES-24): each step starts one operation and waits for its answer, which comes
 * on another thread, with a time limit; a refused or failed step, or a drop, fails it at once; a drop after
 * connecting is reported once. Against a scripted fake of Android's GATT client.
 */
class AndroidBlePeripheralTest {

    private val nus = "6e400001-b5a3-f393-e0a9-e50e24dcca9e"
    private val rx = "6e400002-b5a3-f393-e0a9-e50e24dcca9e"
    private val tx = "6e400003-b5a3-f393-e0a9-e50e24dcca9e"

    private val port = ScriptedPort()
    private val peripheral = AndroidBlePeripheral(port, "MeshCore-Rocca", timeoutMillis = 300)

    @After
    fun stop() {
        port.answers.shutdownNow()
    }

    @Test
    fun connectingConnectsDiscoversAndAsksForLargerPackets() {
        peripheral.connect()
        assertEquals(listOf("connect", "discover", "mtu 185"), port.ops)
        assertEquals(listOf(nus), peripheral.serviceUuids())
        assertEquals("MeshCore-Rocca", peripheral.name())
    }

    @Test
    fun aStepWithNoAnswerFailsAfterTheTimeLimit() {
        port.silent += "discover"
        val started = System.nanoTime()
        assertThrows(RuntimeException::class.java) { peripheral.connect() }
        val millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertTrue("waited $millis ms", millis in 250..2000)
    }

    @Test
    fun aStepThatFailsFailsAtOnce() {
        port.failing += "discover"
        assertThrows(RuntimeException::class.java) { peripheral.connect() }
    }

    @Test
    fun aStepAndroidRefusesToStartFails() {
        port.refused += "mtu 185"
        assertThrows(RuntimeException::class.java) { peripheral.connect() }
    }

    @Test
    fun aDropDuringAStepFailsItAtOnce() {
        port.dropInsteadOf += "discover"
        val started = System.nanoTime()
        assertThrows(RuntimeException::class.java) { peripheral.connect() }
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 250)
    }

    @Test
    fun aDropBetweenStepsFailsTheNextStepAtOnce() {
        peripheral.connect()
        port.drop()
        val started = System.nanoTime()
        assertThrows(RuntimeException::class.java) { peripheral.write(nus, rx, byteArrayOf(1)) }
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 250)
    }

    @Test
    fun subscribingSwitchesNotificationsOnAndDeliversTheRadiosFrames() {
        peripheral.connect()
        val got = CopyOnWriteArrayList<ByteArray>()
        peripheral.subscribe(nus, tx) { got += it }
        assertEquals("notify $tx", port.ops.last())
        port.notify(tx, byteArrayOf(5, 1, 2))
        assertEquals(1, got.size)
        assertArrayEquals(byteArrayOf(5, 1, 2), got[0])
    }

    @Test
    fun aWriteReturnsOnlyOnceTheRadioHasAnswered() {
        peripheral.connect()
        port.answerDelayMillis = 100
        val started = System.nanoTime()
        peripheral.write(nus, rx, byteArrayOf(1, 2, 3))
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) >= 90)
        assertEquals("write $rx 3", port.ops.last())
    }

    @Test
    fun aFailedWriteFails() {
        peripheral.connect()
        port.failing += "write $rx 1"
        assertThrows(RuntimeException::class.java) { peripheral.write(nus, rx, byteArrayOf(9)) }
    }

    @Test
    fun aDropAfterConnectingIsReportedOnce() {
        val drops = CopyOnWriteArrayList<String>()
        peripheral.onDisconnected { drops += "dropped" }
        peripheral.connect()
        port.drop()
        port.drop()
        assertEquals(listOf("dropped"), drops)
    }

    @Test
    fun disconnectingIsNotADrop() {
        val drops = CopyOnWriteArrayList<String>()
        peripheral.onDisconnected { drops += "dropped" }
        peripheral.connect()
        peripheral.disconnect()
        port.drop()
        assertEquals(listOf<String>(), drops)
        assertEquals("disconnect", port.ops.last())
    }

    /** Answers every operation on another thread, as Android does, unless told otherwise. */
    private inner class ScriptedPort : GattPort {
        val ops = CopyOnWriteArrayList<String>()
        val silent = mutableSetOf<String>()
        val failing = mutableSetOf<String>()
        val refused = mutableSetOf<String>()
        val dropInsteadOf = mutableSetOf<String>()
        val answers = Executors.newSingleThreadScheduledExecutor()
        var answerDelayMillis = 0L
        private lateinit var events: GattEvents

        private fun op(name: String, answer: (Int) -> Unit): Boolean {
            ops += name
            if (name in refused) return false
            if (name in silent) return true
            answers.schedule({
                if (name in dropInsteadOf) events.connection(false, 8) else answer(if (name in failing) 133 else 0)
            }, answerDelayMillis, TimeUnit.MILLISECONDS)
            return true
        }

        override fun connect(events: GattEvents) {
            this.events = events
            op("connect") { events.connection(it == 0, it) }
        }

        override fun discoverServices() = op("discover") { events.servicesDiscovered(it) }
        override fun serviceUuids() = listOf(nus)
        override fun requestMtu(mtu: Int) = op("mtu $mtu") { events.mtuChanged(mtu, it) }
        override fun enableNotifications(service: String, characteristic: String) =
            op("notify $characteristic") { events.descriptorWritten(it) }
        override fun write(service: String, characteristic: String, data: ByteArray) =
            op("write $characteristic ${data.size}") { events.characteristicWritten(it) }

        override fun disconnect() {
            ops += "disconnect"
        }

        fun notify(characteristic: String, value: ByteArray) {
            answers.submit { events.characteristicChanged(characteristic, value) }.get()
        }

        fun drop() {
            answers.submit { events.connection(false, 8) }.get()
        }
    }
}
