package meshcorechess.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Finding the radio on a phone (MES-24): asking for Bluetooth first, with a reason; then as on desktop, a single
 * radio connects at once, several are listed, "all devices" lists the rest. The scan is scripted here.
 */
@RunWith(RobolectricTestRunner::class)
class RadioChooserTest {

    @get:Rule
    val rule = createComposeRule()

    private val scans = mutableListOf<Boolean>() // the "all devices" flag of each scan
    private val picked = mutableListOf<String>()
    private var asked = 0

    private fun show(permitted: Boolean, vararg results: Scan<String>) {
        val queue = ArrayDeque(results.toList())
        rule.setContent {
            RadioChooser(
                permitted = permitted,
                askPermission = { asked++ },
                scan = { all, done ->
                    scans += all
                    done(queue.removeFirstOrNull() ?: Scan.Found(listOf()))
                },
                name = { it },
                pick = { picked += it },
            )
        }
        rule.waitForIdle()
    }

    @Test
    fun withoutPermissionItExplainsAndAsksBeforeScanning() {
        show(permitted = false)
        rule.onNodeWithText("needs Bluetooth", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Allow Bluetooth").performClick()
        assertEquals(1, asked)
        assertEquals(listOf<Boolean>(), scans)
    }

    @Test
    fun aSingleRadioConnectsAtOnce() {
        show(true, Scan.Found(listOf("MeshCore-Rocca")))
        assertEquals(listOf(false), scans)
        assertEquals(listOf("MeshCore-Rocca"), picked)
    }

    @Test
    fun severalRadiosAreListedForThePlayerToPick() {
        show(true, Scan.Found(listOf("MeshCore-Rocca", "MeshCore-Colle")))
        assertEquals(listOf<String>(), picked)
        rule.onNodeWithText("Pick your radio", substring = true).assertIsDisplayed()
        rule.onNodeWithText("MeshCore-Colle").performClick()
        assertEquals(listOf("MeshCore-Colle"), picked)
    }

    @Test
    fun noRadioSaysSoAndScansAgainOnRequest() {
        show(true, Scan.Found(listOf()), Scan.Found(listOf("MeshCore-Rocca")))
        rule.onNodeWithText("No radio found", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Scan again").performClick()
        rule.waitForIdle()
        assertEquals(listOf(false, false), scans)
        assertEquals(listOf<String>(), picked) // only the first scan connects without asking
        rule.onNodeWithText("MeshCore-Rocca").assertIsDisplayed()
    }

    @Test
    fun allDevicesScansAgainAndLetsThePlayerPick() {
        show(true, Scan.Found(listOf()), Scan.Found(listOf("Headphones")))
        rule.onNodeWithTag("chooser/all").performClick()
        rule.waitForIdle()
        assertEquals(listOf(false, true), scans)
        assertEquals(listOf<String>(), picked)
        rule.onNodeWithText("Headphones").assertIsDisplayed()
    }

    @Test
    fun aProblemIsShown() {
        show(true, Scan.Problem("Bluetooth is off."))
        rule.onNodeWithText("Bluetooth is off.").assertIsDisplayed()
    }
}
