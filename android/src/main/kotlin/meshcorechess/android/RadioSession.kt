package meshcorechess.android

import android.content.Context
import java.security.SecureRandom
import meshcorechess.android.ble.AndroidBlePeripheral
import meshcorechess.android.ble.AndroidGattPort
import meshcorechess.android.ble.FoundRadio
import meshcorechess.ble.BleRadioLink
import meshcorechess.client.Client
import meshcorechess.client.Log
import meshcorechess.store.FileGameStore

/**
 * Playing through the radio the player picked (MES-24), as the desktop app does: the shared Bluetooth link, the
 * phone's main thread as the scheduler, games saved in the app's private storage, the log to Android's log (moves
 * may appear, never names, keys or chat: MES-19).
 */
fun radioSession(context: Context, radio: FoundRadio): Session {
    val peripheral = AndroidBlePeripheral(AndroidGattPort(context.applicationContext, radio.device), radio.name)
    val games = context.filesDir.toPath().resolve("games")
    val log = Log { android.util.Log.i("MeshCoreChess", it) }
    val client = Client(BleRadioLink(peripheral), AndroidScheduler(), SecureRandom(), FileGameStore(games), log)
    client.connect()
    return Session(listOf(Player("You", client)), "Radio: ${radio.name}")
}
