package meshcorechess.android

import meshcorechess.client.Client

/** One player on this phone: a name for the switch, and the player's client. */
class Player(val name: String, val client: Client)

/**
 * What the screen plays through: the players on this phone (the demo has both sides of a game), a line saying where
 * they play, and work to do 50 times a second (the demo moves its fake clock on). The debug build's
 * {@code demoSession()} gives the demo; {@code radioSession} plays through a real radio.
 */
class Session(val players: List<Player>, val where: String, val tick: () -> Unit = {})
