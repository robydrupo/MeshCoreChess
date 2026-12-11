package meshcorechess.rules;

/** How a game ended by the rules, as both clients see it with no message (docs/protocol.md §6). */
public enum Ending { NONE, CHECKMATE, STALEMATE, INSUFFICIENT_MATERIAL, FIFTY_MOVES, THREEFOLD_REPETITION }
