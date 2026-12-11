package meshcorechess.android

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import meshcorechess.client.MoveInput

/**
 * The app's screen (MES-22, MES-23): the game screen of the player picked by the switch at the top (the demo has
 * both sides). The client's state is plain Java, which Compose cannot watch, so a counter redraws it 5 times a second.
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
                    refresh.intValue // read here, so every refresh runs the screen again (it is never skipped)
                    App(session)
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
fun App(session: Session?) {
    Column(
        Modifier.safeDrawingPadding().padding(12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("MeshCore Chess", style = MaterialTheme.typography.headlineSmall)
        if (session == null) {
            Text("This build cannot reach a radio yet.")
            return@Column
        }
        Text(session.where, style = MaterialTheme.typography.bodySmall)
        var shown by remember { mutableIntStateOf(0) }
        val inputs = remember(session) { session.players.map { MoveInput(it.client) } }
        if (session.players.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                session.players.forEachIndexed { i, p ->
                    FilterChip(selected = i == shown, onClick = { shown = i }, label = { Text("Play as ${p.name}") })
                }
            }
        }
        GameScreen(session.players[shown].client, inputs[shown])
    }
}
