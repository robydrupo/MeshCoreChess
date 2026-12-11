package meshcorechess.android

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import meshcorechess.android.ble.AndroidRadioScanner
import meshcorechess.client.MoveInput

/**
 * The app's screen (MES-22, MES-23, MES-24). The release build finds the radio, then plays through it; the debug
 * build first offers its demo. The client's state is plain Java, which Compose cannot watch, so a counter redraws
 * the screen 5 times a second.
 */
class MainActivity : ComponentActivity() {

    private val main = Handler(Looper.getMainLooper())
    private val refresh = mutableIntStateOf(0)
    private val session = mutableStateOf<Session?>(null)
    private val permitted = mutableStateOf(false)
    private var ticks = 0

    private val loop = object : Runnable {
        override fun run() {
            session.value?.tick?.invoke()
            if (++ticks % 10 == 0) {
                refresh.intValue++ // redraw every 200 ms
            }
            main.postDelayed(this, 20)
        }
    }

    private val bluetooth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permitted.value = granted()
    }

    private fun granted() = bluetooth.all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        permitted.value = granted()
        val scanner = AndroidRadioScanner(this)
        val demo = demoSession()
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    refresh.intValue // read here, so every refresh runs the screen again (it is never skipped)
                    App(
                        session = session.value,
                        demoAvailable = demo != null,
                        startDemo = { session.value = demo },
                        chooser = {
                            RadioChooser(
                                permitted = permitted.value,
                                askPermission = { ask.launch(bluetooth) },
                                scan = scanner::scan,
                                name = { it.name },
                                pick = { session.value = radioSession(this, it) },
                            )
                        },
                    )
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
fun App(session: Session?, demoAvailable: Boolean, startDemo: () -> Unit, chooser: @Composable () -> Unit) {
    Column(
        Modifier.safeDrawingPadding().padding(12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("MeshCore Chess", style = MaterialTheme.typography.headlineSmall)
        if (session == null) {
            var radio by remember { mutableStateOf(!demoAvailable) }
            if (!radio) {
                Text("This build has a demo on simulated radios.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = startDemo) { Text("Demo") }
                    OutlinedButton(onClick = { radio = true }) { Text("Real radio") }
                }
            } else {
                chooser()
            }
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
