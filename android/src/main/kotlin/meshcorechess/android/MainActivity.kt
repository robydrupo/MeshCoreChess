package meshcorechess.android

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import meshcorechess.game.GameMessage.Colour

/**
 * The app's one screen for now (MES-22): what the client says, in plain text, and inviting a contact. The touch
 * board comes with story 22. The screen only reads the client's public interface, 5 times a second.
 */
class MainActivity : ComponentActivity() {

    private val main = Handler(Looper.getMainLooper())
    private val refresh = mutableIntStateOf(0)
    private var session: Session? = null
    private var ticks = 0

    private val loop = object : Runnable {
        override fun run() {
            session?.tick?.invoke()
            if (++ticks % 10 == 0) {
                refresh.intValue++ // redraw every 200 ms
            }
            main.postDelayed(this, 20)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        session = openSession()
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    // The client's state is plain Java, which Compose cannot watch: reading the counter here
                    // makes every refresh run Screen again (it is never skipped).
                    refresh.intValue
                    Screen(session)
                }
            }
        }
        main.post(loop)
    }

    override fun onDestroy() {
        main.removeCallbacks(loop)
        super.onDestroy()
    }
}

@Composable
@NonSkippableComposable
private fun Screen(session: Session?) {
    Column(
        Modifier.safeDrawingPadding().padding(16.dp).verticalScroll(rememberScrollState())
    ) {
        Text("MeshCore Chess", style = MaterialTheme.typography.headlineSmall)
        if (session == null) {
            Text("This build cannot reach a radio yet.")
            return@Column
        }
        val c = session.client
        Text(session.where, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        Text(c.status() + if (c.selfName().isEmpty()) "" else " as " + c.selfName())
        Spacer(Modifier.height(12.dp))
        val games = c.games()
        if (games.isEmpty()) {
            val sent = c.invitesSent()
            Text(if (sent.isEmpty()) "No game. Invite a contact." else "Waiting for ${sent.joinToString()} to answer.")
            for (contact in c.contacts()) {
                Button(onClick = { c.invite(contact.name(), Colour.WHITE) }, enabled = c.canStartGame()) {
                    Text("Invite ${contact.name()} (you play White)")
                }
            }
        }
        for (g in games) {
            val o = g.opponent()
            Text("Against $o, you play " + if (g.yourColour() == Colour.WHITE) "White" else "Black")
            Text(c.result(o) ?: if (g.yourTurn()) "Your move" else "$o to move")
            val moves = c.review(o)
            Text("Moves: " + if (moves.isEmpty()) "none yet" else moves.joinToString(" "))
        }
        val notices = c.notices()
        if (notices.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Notices", style = MaterialTheme.typography.titleSmall)
            notices.takeLast(6).forEach { Text(it) }
        }
    }
}
