package meshcorechess.android

import android.Manifest
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import meshcorechess.android.ble.AndroidBlePeripheral
import meshcorechess.android.ble.AndroidGattPort
import meshcorechess.android.ble.AndroidRadioScanner
import meshcorechess.android.ble.FoundRadio
import meshcorechess.ble.BleRadioLink
import meshcorechess.companion.Command
import meshcorechess.companion.CompanionCodec
import meshcorechess.companion.Response
import meshcorechess.link.RadioLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The owner's radio through the phone's Bluetooth (MES-24), as desktop's RealRadioTest does: scan (listening only),
 * connect, DEVICE_QUERY, APP_START, GET_CONTACTS. Nothing goes on air. Run by the owner only, on a phone connected
 * by USB, with the radio on and free of the phone's MeshCore app:
 *
 *     ./gradlew :android:connectedDebugAndroidTest \
 *         -Pandroid.testInstrumentationRunnerArguments.radio="MeshCore-..."
 *
 * Without the radio argument it is skipped. Output (logcat, tag MeshCoreChess): codes, sizes, timings only.
 */
@RunWith(AndroidJUnit4::class)
class RealRadioTest {

    @get:Rule
    val permissions: GrantPermissionRule = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GrantPermissionRule.grant(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        GrantPermissionRule.grant(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private val responses = LinkedBlockingQueue<Response>()

    @Test
    fun connectsAndReadsTheContactsWithoutTransmitting() {
        val name = InstrumentationRegistry.getArguments().getString("radio")
        assumeTrue("needs -Pandroid.testInstrumentationRunnerArguments.radio=...", !name.isNullOrBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        val started = System.nanoTime()
        val radio = find(context, name!!)
        assertNotNull("radio not found: is it on, near, and free of the phone's MeshCore app?", radio)

        val peripheral = AndroidBlePeripheral(AndroidGattPort(context, radio!!.device), radio.name)
        val link = BleRadioLink(peripheral)
        val state = LinkedBlockingQueue<String>()
        link.open(object : RadioLink.Events {
            override fun opened() { state += "opened" }
            override fun failed(reason: RadioLink.Failure) { state += "failed $reason" }
            override fun closed() { state += "closed" }
            override fun frame(frame: ByteArray) {
                runCatching { CompanionCodec.decode(frame) }.onSuccess { responses += it }
            }
        })
        try {
            assertEquals("opened", state.poll(30, TimeUnit.SECONDS))
            val connectedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)

            link.send(CompanionCodec.encode(Command.DeviceQuery(3)))
            val info = next<Response.DeviceInfo>(5_000)
            assertNotNull("no answer to DEVICE_QUERY", info)
            link.send(CompanionCodec.encode(Command.AppStart("MeshCoreChess")))
            assertNotNull("no answer to APP_START", next<Response.SelfInfo>(5_000))
            link.send(CompanionCodec.encode(Command.GetContacts()))
            var contacts = 0
            while (true) {
                val r = responses.poll(10, TimeUnit.SECONDS) ?: break
                if (r is Response.ContactInfo) contacts++
                if (r is Response.EndOfContacts) break
            }
            Log.i("MeshCoreChess", "radio test: connected in $connectedMs ms, firmware version code " +
                "${info!!.firmwareVersion()}, contacts $contacts, Android ${Build.VERSION.SDK_INT}")
            assertTrue("the client needs firmware version code 8 or later", info.firmwareVersion() >= 8)
        } finally {
            peripheral.disconnect()
        }
    }

    private fun find(context: android.content.Context, name: String): FoundRadio? {
        val found = LinkedBlockingQueue<List<FoundRadio>>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            AndroidRadioScanner(context).scan(all = true) { s -> found += (s as? Scan.Found)?.radios ?: listOf() }
        }
        return found.poll(20, TimeUnit.SECONDS)?.firstOrNull { it.name == name }
    }

    private inline fun <reified T : Response> next(millis: Long): T? {
        val end = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < end) {
            val r = responses.poll(maxOf(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS)
            if (r is T) return r
        }
        return null
    }
}
