package meshcorechess.rules;

import com.github.bhlangonijr.chesslib.CastleRight;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.PieceType;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;

import meshcorechess.game.Board;

/**
 * The chess rules of one game: the only class that uses the chess engine (chesslib). Squares are 0 (a1) to 63 (h8);
 * {@code promotion} is 'q', 'r', 'b', 'n' or 0.
 */
public final class Rules {

    private final com.github.bhlangonijr.chesslib.Board board;

    private Rules(com.github.bhlangonijr.chesslib.Board board) {
        this.board = board;
    }

    /** The standard start position. */
    public static Rules start() {
        return new Rules(new com.github.bhlangonijr.chesslib.Board());
    }

    /** A game resumed from a full board (docs/protocol.md §7.6). */
    public static Rules from(Board board) {
        com.github.bhlangonijr.chesslib.Board engine = new com.github.bhlangonijr.chesslib.Board();
        engine.loadFromFen(fen(board));
        return new Rules(engine);
    }

    public boolean isLegal(int from, int to, char promotion) {
        return find(from, to, promotion) != null;
    }

    /** Plays a legal move; refuses an illegal one without changing anything. */
    public void play(int from, int to, char promotion) {
        Move move = find(from, to, promotion);
        if (move == null) {
            throw new IllegalMoveException("illegal move " + from + "-" + to + (promotion == 0 ? "" : "=" + promotion));
        }
        board.doMove(move);
    }

    public boolean whiteToMove() {
        return board.getSideToMove() == Side.WHITE;
    }

    /** Checked in this order: a mate on the move that also reaches a draw rule still wins. */
    public Ending ending() {
        if (board.isMated()) {
            return Ending.CHECKMATE;
        }
        if (board.isStaleMate()) {
            return Ending.STALEMATE;
        }
        if (board.isInsufficientMaterial()) {
            return Ending.INSUFFICIENT_MATERIAL;
        }
        if (board.getHalfMoveCounter() >= 100) {
            return Ending.FIFTY_MOVES;
        }
        if (board.isRepetition()) {
            return Ending.THREEFOLD_REPETITION;
        }
        return Ending.NONE;
    }

    /** The position as the full-board message carries it (docs/protocol.md §3.5). */
    public Board board() {
        int[] squares = new int[64];
        for (int i = 0; i < 64; i++) {
            Piece p = board.getPiece(Square.squareAt(i));
            if (p != Piece.NONE) {
                squares[i] = PIECES.indexOf(p.getFenSymbol().charAt(0));
            }
        }
        int castling = rights(board.getCastleRight(Side.WHITE), 8, 4) | rights(board.getCastleRight(Side.BLACK), 2, 1);
        Square ep = board.getEnPassant();
        int epFile = ep == null || ep == Square.NONE ? 0 : ep.getFile().ordinal() + 1;
        return new Board(squares, !whiteToMove(), castling, epFile, board.getHalfMoveCounter());
    }

    /** Square values of §3.5 by FEN letter: index = value. */
    private static final String PIECES = ".PNBRQK..pnbrqk";

    private static int rights(CastleRight r, int kingSide, int queenSide) {
        return switch (r) {
            case KING_AND_QUEEN_SIDE -> kingSide | queenSide;
            case KING_SIDE -> kingSide;
            case QUEEN_SIDE -> queenSide;
            default -> 0;
        };
    }

    /** The board of a FEN (as {@link #fen(Board)} writes it). */
    public static Board board(String fen) {
        com.github.bhlangonijr.chesslib.Board engine = new com.github.bhlangonijr.chesslib.Board();
        engine.loadFromFen(fen);
        return new Rules(engine).board();
    }

    /** FEN of a board; the en passant square is behind the pawn that just moved; move number 1 (unused). */
    public static String fen(Board b) {
        int[] sq = b.squares();
        StringBuilder s = new StringBuilder();
        for (int rank = 7; rank >= 0; rank--) {
            int empty = 0;
            for (int file = 0; file < 8; file++) {
                int v = sq[rank * 8 + file];
                if (v == 0) {
                    empty++;
                    continue;
                }
                if (empty > 0) {
                    s.append(empty);
                    empty = 0;
                }
                s.append(PIECES.charAt(v));
            }
            if (empty > 0) {
                s.append(empty);
            }
            if (rank > 0) {
                s.append('/');
            }
        }
        StringBuilder castling = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if ((b.castling() & (8 >> i)) != 0) {
                castling.append("KQkq".charAt(i));
            }
        }
        String ep = b.epFile() == 0 ? "-" : "" + "abcdefgh".charAt(b.epFile() - 1) + (b.blackToMove() ? '3' : '6');
        return s + " " + (b.blackToMove() ? 'b' : 'w') + " " + (castling.length() == 0 ? "-" : castling) + " " + ep + " "
                + b.halfmoveClock() + " 1";
    }

    /** The engine's legal move matching these squares and promotion, or null. */
    private Move find(int from, int to, char promotion) {
        if (from < 0 || from > 63 || to < 0 || to > 63) {
            return null;
        }
        Piece pro = Piece.NONE;
        if (promotion != 0) {
            PieceType type = switch (promotion) {
                case 'q' -> PieceType.QUEEN;
                case 'r' -> PieceType.ROOK;
                case 'b' -> PieceType.BISHOP;
                case 'n' -> PieceType.KNIGHT;
                default -> null;
            };
            if (type == null) {
                return null;
            }
            pro = Piece.make(board.getSideToMove(), type);
        }
        Move wanted = new Move(Square.squareAt(from), Square.squareAt(to), pro);
        for (Move m : board.legalMoves()) {
            if (m.getFrom() == wanted.getFrom() && m.getTo() == wanted.getTo()
                    && m.getPromotion() == wanted.getPromotion()) {
                return m;
            }
        }
        return null;
    }
}
