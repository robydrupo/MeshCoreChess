package meshcorechess.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import meshcorechess.ble.Radios

/** What a scan found, strongest first, or why it could not run. */
sealed interface Scan<out T> {
    data class Found<T>(val radios: List<T>) : Scan<T>
    data class Problem(val message: String) : Scan<Nothing>
}

/**
 * Finding the radio (MES-24), as the desktop's chooser does: scans for 5 s (listening only), connects at once when
 * the first scan finds exactly one radio, otherwise lists them; "all devices" shows the rest. Asks for Bluetooth
 * first, saying why. [scan] may answer on any thread.
 */
@Composable
fun <T> RadioChooser(
    permitted: Boolean,
    askPermission: () -> Unit,
    scan: (all: Boolean, done: (Scan<T>) -> Unit) -> Unit,
    name: (T) -> String,
    pick: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!permitted) {
            Text(
                "MeshCore Chess needs Bluetooth to find your companion radio and play through it. " +
                    "It only listens while looking; it does not use your location.",
            )
            Button(onClick = askPermission) { Text("Allow Bluetooth") }
            return@Column
        }
        var all by remember { mutableStateOf(false) }
        var round by remember { mutableIntStateOf(0) } // one scan per round
        var scanning by remember { mutableStateOf(true) }
        var result by remember { mutableStateOf<Scan<T>?>(null) }
        LaunchedEffect(round) {
            scanning = true
            val first = round == 0
            val showAll = all
            scan(showAll) { r ->
                result = r
                scanning = false
                if (r is Scan.Found && Radios.connectAtOnce(r.radios.size, first, showAll)) {
                    pick(r.radios[0])
                }
            }
        }
        val r = result
        Text(
            when {
                scanning -> "Looking for radios (5 seconds)... The phone app must be disconnected from the radio."
                r is Scan.Problem -> r.message
                r is Scan.Found && r.radios.isEmpty() -> "No radio found. Is it on and near? Scan again, or show all devices."
                else -> "Pick your radio."
            },
        )
        if (!scanning && r is Scan.Found) {
            r.radios.forEach { radio ->
                OutlinedButton(onClick = { pick(radio) }, Modifier.fillMaxWidth()) { Text(name(radio)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { round++ }, enabled = !scanning) { Text("Scan again") }
            Switch(
                checked = all,
                onCheckedChange = { all = it; round++ },
                enabled = !scanning,
                modifier = Modifier.testTag("chooser/all"),
            )
            Text("All devices")
        }
    }
}
