package meshcorechess.android

import meshcorechess.client.Client

/**
 * What the screen plays through: the player's client, a line saying where it plays, and work to do 50 times a
 * second (the demo moves its fake clock on). Each build type supplies {@code openSession()}.
 */
class Session(val client: Client, val where: String, val tick: () -> Unit = {})
