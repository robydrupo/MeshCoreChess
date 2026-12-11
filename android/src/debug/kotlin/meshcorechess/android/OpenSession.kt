package meshcorechess.android

import java.util.Random
import meshcorechess.client.Client
import meshcorechess.client.Log
import meshcorechess.fake.FakeRadio
import meshcorechess.fake.MemoryGameStore
import meshcorechess.fake.SimulatedMesh
import meshcorechess.fake.VirtualScheduler

/**
 * The debug build's demo, as {@code ./gradlew demo} on desktop: you are Rocca, and Colle plays from inside the
 * app. Both clients run on fake radios in one simulated mesh, so nothing is transmitted. The fakes' clock follows
 * real time. Colle accepts every invitation.
 */
fun openSession(): Session? {
    val scheduler = VirtualScheduler(System.currentTimeMillis())
    val mesh = SimulatedMesh()
    val rocca = client("Rocca", "Colle", scheduler, mesh, 1)
    val colle = client("Colle", "Rocca", scheduler, mesh, 2)
    return Session(rocca, "Demo: simulated radios, nothing is transmitted") {
        val now = System.currentTimeMillis()
        if (now > scheduler.nowMillis()) {
            scheduler.advance(now - scheduler.nowMillis())
        }
        colle.invites().firstOrNull()?.let { colle.accept(it.from()) }
    }
}

private fun client(name: String, other: String, scheduler: VirtualScheduler, mesh: SimulatedMesh, seed: Long): Client {
    val radio = FakeRadio(name, scheduler, mesh)
    radio.addNeighbour(other)
    val c = Client(radio.link(), scheduler, Random(seed), MemoryGameStore(), Log.none())
    c.connect()
    return c
}
