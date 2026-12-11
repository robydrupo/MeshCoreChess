package meshcorechess.android

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import java.util.Random
import meshcorechess.client.Client
import meshcorechess.client.Log
import meshcorechess.client.MoveInput
import meshcorechess.fake.FakeRadio
import meshcorechess.fake.MemoryGameStore
import meshcorechess.fake.SimulatedMesh
import meshcorechess.fake.VirtualScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Rocca's and Colle's game screens (MES-23), one above the other on a tall test screen, played only by tapping. The
 * clients run on fake radios in one simulated mesh; the fakes' clock moves on after each tap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h4000dp")
class GameScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val scheduler = VirtualScheduler(1_767_225_600_000L)
    private val refresh = mutableIntStateOf(0)
    private lateinit var rocca: Client
    private lateinit var colle: Client

    @Before
    fun screens() {
        val mesh = SimulatedMesh()
        rocca = client("Rocca", "Colle", mesh, 1)
        colle = client("Colle", "Rocca", mesh, 2)
        val roccaInput = MoveInput(rocca)
        val colleInput = MoveInput(colle)
        rule.setContent {
            refresh.intValue // as the app does: every refresh runs the screens again
            Column {
                GameScreen(rocca, roccaInput, "Rocca")
                GameScreen(colle, colleInput, "Colle")
            }
        }
        travel()
    }

    @Test
    fun aWholeGamePlayedByTappingEndsTheSameOnBothScreensAndCanBeClosed() {
        tap("Rocca/invite/Colle/white")
        tap("Colle/accept/Rocca")
        assertReads("Rocca", "Against Colle, you play White")
        assertReads("Colle", "Against Rocca, you play Black")
        for ((who, move) in listOf("Rocca" to "f2-f3", "Colle" to "e7-e5", "Rocca" to "g2-g4", "Colle" to "d8-h4")) {
            move(who, move)
        }
        assertReads("Rocca", "Checkmate, Black wins")
        assertReads("Colle", "Checkmate, Black wins")
        assertEquals(listOf("f2-f3", "e7-e5", "g2-g4", "d8-h4"), rocca.review("Colle"))
        tap("Rocca/action/CLOSE_GAME")
        assertReads("Rocca", "No game. Pick a contact and invite them.")
    }

    @Test
    fun anInvitationShowsBothAcceptAndDecline() {
        tap("Rocca/invite/Colle/black")
        rule.onNodeWithTag("Colle/accept/Rocca").assertIsDisplayed()
        rule.onNodeWithTag("Colle/decline/Rocca").assertIsDisplayed()
        tap("Colle/decline/Rocca")
        assertTrue(colle.invites().isEmpty())
        assertTrue(rocca.games().isEmpty())
    }

    @Test
    fun theBoardIsTurnedRoundForBlack() {
        tap("Rocca/invite/Colle/white")
        tap("Colle/accept/Rocca")
        assertTrue("White sees a1 below a8", top("Rocca", A1) > top("Rocca", A8))
        assertTrue("Black sees a1 above a8", top("Colle", A1) < top("Colle", A8))
        assertTrue("Black sees h1 left of a1", left("Colle", H1) < left("Colle", A1))
    }

    @Test
    fun aPromotionAsksWhichPiece() {
        tap("Rocca/invite/Colle/white")
        tap("Colle/accept/Rocca")
        val moves = listOf("a2-a4", "b7-b5", "a4-b5", "a7-a6", "b5-a6", "c8-b7", "a6-b7", "b8-c6")
        moves.forEachIndexed { i, m -> move(if (i % 2 == 0) "Rocca" else "Colle", m) }
        tap("Rocca/square/${square("b7")}")
        tap("Rocca/square/${square("a8")}")
        tap("Rocca/promote/n")
        assertEquals("b7-a8=n", rocca.lastMove("Colle"))
        assertEquals("a white knight on a8", 2, rocca.position("Colle").squares()[square("a8")])
    }

    private fun move(who: String, move: String) {
        tap("$who/square/${square(move.substring(0, 2))}")
        tap("$who/square/${square(move.substring(3, 5))}")
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        travel()
    }

    /** Messages travel on the fake mesh, then the screens are redrawn, as the app's timer does. */
    private fun travel() {
        scheduler.advance(10_000)
        refresh.intValue++
        rule.waitForIdle()
    }

    private fun assertReads(who: String, line: String) {
        rule.onNode(hasText(line) and hasAnyAncestor(hasTestTag("$who/summary"))).assertExists()
    }

    private fun square(name: String): Int = (name[1] - '1') * 8 + (name[0] - 'a')

    private fun node(who: String, sq: Int): SemanticsNodeInteraction = rule.onNodeWithTag("$who/square/$sq")

    private fun top(who: String, sq: Int) = node(who, sq).getUnclippedBoundsInRoot().top.value

    private fun left(who: String, sq: Int) = node(who, sq).getUnclippedBoundsInRoot().left.value

    private fun client(name: String, other: String, mesh: SimulatedMesh, seed: Long): Client {
        val radio = FakeRadio(name, scheduler, mesh)
        radio.addNeighbour(other)
        val c = Client(radio.link(), scheduler, Random(seed), MemoryGameStore(), Log.none())
        c.connect()
        return c
    }

    private companion object {
        const val A1 = 0
        const val H1 = 7
        const val A8 = 56
    }
}
