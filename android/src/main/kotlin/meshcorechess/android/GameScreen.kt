package meshcorechess.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import meshcorechess.client.Action
import meshcorechess.client.Client
import meshcorechess.client.MoveInput
import meshcorechess.game.GameMessage.Colour

private val LIGHT = Color(0xFFEEEED2)
private val DARK = Color(0xFF769656)
private val SELECTED = Color(0xFFF6F669)

/** Piece codes as the board carries them (1-6 white P N B R Q K, 9-14 black); ︎ keeps them text, not emoji. */
private const val PIECES = " ♙♘♗♖♕♔  ♟♞♝♜♛♚"

/**
 * One player's game screen (MES-23), in portrait: the board, then the summary, invitations, new game, actions,
 * chat and notices. Every word and every rule comes from core (summary, actions, MoveInput); this only draws and
 * passes taps on. It reads the client each time it runs, so the caller redraws it on a timer. Test tags start with
 * {@code tag}, so two screens can be told apart.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
@NonSkippableComposable
fun GameScreen(client: Client, input: MoveInput, tag: String = "") {
    val game = client.games().lastOrNull() // the most recent game, as on desktop
    val opponent = game?.opponent()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Board(client, input, opponent, game?.yourColour() == Colour.BLACK, tag)
        Text(client.status() + if (client.selfName().isEmpty()) "" else " as " + client.selfName(),
            style = MaterialTheme.typography.titleMedium)
        Column(Modifier.testTag("$tag/summary")) {
            client.summary(opponent).forEach { Text(it) }
        }

        for (invite in client.invites()) {
            val colour = if (invite.yourColour() == Colour.WHITE) "White" else "Black"
            Text("${invite.from()} invites you to play $colour")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ client.accept(invite.from()) }, Modifier.testTag("$tag/accept/${invite.from()}")) {
                    Text("Accept")
                }
                OutlinedButton({ client.decline(invite.from()) }, Modifier.testTag("$tag/decline/${invite.from()}")) {
                    Text("Decline")
                }
            }
        }

        val canInvite = client.canStartGame()
        for (contact in client.contacts()) {
            val name = contact.name()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                Text(name, Modifier.align(Alignment.CenterVertically).width(96.dp))
                OutlinedButton({ client.invite(name, Colour.WHITE) }, Modifier.testTag("$tag/invite/$name/white"),
                    enabled = canInvite) { Text("Invite as White") }
                OutlinedButton({ client.invite(name, Colour.BLACK) }, Modifier.testTag("$tag/invite/$name/black"),
                    enabled = canInvite) { Text("Invite as Black") }
            }
        }

        val actions = client.actions(opponent)
        if (actions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (a in Action.entries.filter { it in actions }) {
                    OutlinedButton({ client.act(opponent, a) }, Modifier.testTag("$tag/action/${a.name}")) {
                        Text(a.label())
                    }
                }
            }
        }

        if (opponent != null) {
            Chat(client, opponent, tag)
        }
        val notices = client.notices()
        if (notices.isNotEmpty()) {
            Text("Notices", style = MaterialTheme.typography.titleSmall)
            notices.takeLast(6).forEach { Text(it) }
        }
    }

    if (input.promotionPending() && opponent != null) {
        Promotion(tag) { piece -> input.promote(opponent, piece) }
    }
}

@Composable
private fun Board(client: Client, input: MoveInput, opponent: String?, black: Boolean, tag: String) {
    val squares = opponent?.let { client.position(it) }?.squares() ?: START
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val side = maxWidth / 8
        Column {
            for (row in 0 until 8) {
                Row {
                    for (col in 0 until 8) {
                        // White at the bottom unless the player is Black: the board turns round
                        val sq = if (black) row * 8 + (7 - col) else (7 - row) * 8 + col
                        val light = (sq / 8 + sq % 8) % 2 == 1
                        Box(
                            Modifier.size(side)
                                .background(if (input.selected() == sq) SELECTED else if (light) LIGHT else DARK)
                                .clickable { input.tap(opponent, sq) }
                                .testTag("$tag/square/$sq"),
                            contentAlignment = Alignment.Center,
                        ) {
                            val p = squares[sq]
                            if (p != 0) {
                                Text(PIECES[p] + "︎", color = Color.Black, textAlign = TextAlign.Center,
                                    fontSize = (side.value * 0.7f).sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Chat(client: Client, opponent: String, tag: String) {
    Text("Chat", style = MaterialTheme.typography.titleSmall)
    client.chat(opponent).takeLast(8).forEach { Text((if (it.mine()) "You: " else "$opponent: ") + it.text()) }
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(text, { text = it }, Modifier.weight(1f).testTag("$tag/chat/input"), singleLine = true)
        Spacer(Modifier.width(8.dp))
        Button({
            if (text.isNotBlank() && client.sendChat(opponent, text.trim())) {
                text = ""
            }
        }, Modifier.testTag("$tag/chat/send")) { Text("Send") }
    }
}

@Composable
private fun Promotion(tag: String, choose: (Char) -> Unit) {
    AlertDialog(
        onDismissRequest = { choose(0.toChar()) },
        title = { Text("Promote to") },
        text = {
            Column {
                for ((name, piece) in listOf("Queen" to 'q', "Rook" to 'r', "Bishop" to 'b', "Knight" to 'n')) {
                    TextButton({ choose(piece) }, Modifier.testTag("$tag/promote/$piece")) { Text(name) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton({ choose(0.toChar()) }) { Text("Cancel") } },
    )
}

/** The starting position, shown before any game (piece codes as above). */
private val START = IntArray(64).also {
    val back = intArrayOf(4, 2, 3, 5, 6, 3, 2, 4)
    for (c in 0 until 8) {
        it[c] = back[c]
        it[8 + c] = 1
        it[48 + c] = 9
        it[56 + c] = back[c] + 8
    }
}
