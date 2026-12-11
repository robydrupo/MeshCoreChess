package meshcorechess.android

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** How the app starts (MES-24): a build with the demo offers it or a real radio; the release goes to the radio. */
@RunWith(RobolectricTestRunner::class)
class AppStartTest {

    @get:Rule
    val rule = createComposeRule()

    private var demos = 0

    private fun start(demoAvailable: Boolean) {
        rule.setContent {
            App(null, demoAvailable, startDemo = { demos++ }, chooser = { Text("the radio chooser") })
        }
    }

    @Test
    fun withTheDemoThePlayerChoosesDemo() {
        start(true)
        rule.onNodeWithText("Demo").performClick()
        assertEquals(1, demos)
    }

    @Test
    fun withTheDemoThePlayerChoosesARealRadio() {
        start(true)
        rule.onNodeWithText("Real radio").performClick()
        rule.onNodeWithText("the radio chooser").assertIsDisplayed()
        assertEquals(0, demos)
    }

    @Test
    fun withoutTheDemoTheAppLooksForTheRadio() {
        start(false)
        rule.onNodeWithText("the radio chooser").assertIsDisplayed()
    }
}
