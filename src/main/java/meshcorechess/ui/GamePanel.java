package meshcorechess.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Objects;
import java.util.function.IntFunction;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;

import meshcorechess.client.ChatLine;
import meshcorechess.client.Client;
import meshcorechess.client.Contact;
import meshcorechess.client.GameView;
import meshcorechess.client.InviteView;
import meshcorechess.client.MoveState;
import meshcorechess.game.Board;
import meshcorechess.game.GameMessage.Colour;

/**
 * One player's game, as a panel: board, status, contacts and invites, game buttons, chat and notices. It talks only
 * to the {@link Client}'s public interface (the one the scenarios use) and reads its state in {@link #refresh()}.
 * Runs on the Swing thread, like the client.
 */
public final class GamePanel extends JPanel {

    private static final String PIECES = " ♙♘♗♖♕♔  ♟♞♝♜♛♚";
    private static final Color LIGHT = new Color(0xEEEED2);
    private static final Color DARK = new Color(0x769656);
    private static final Color SELECTED = new Color(0xF6F669);

    private final Client client;
    private final BoardView board = new BoardView();
    private final JLabel status = new JLabel(" ");
    private final JTextArea gameText = area(3);
    private final JComboBox<String> contactPicker = new JComboBox<>();
    private final JButton inviteAsWhite = new JButton("Invite as White");
    private final JButton inviteAsBlack = new JButton("Invite as Black");
    private final JPanel invitesPanel = new JPanel();
    private final JButton resign = new JButton("Resign");
    private final JButton offerDraw = new JButton("Offer draw");
    private final JButton acceptDraw = new JButton("Accept draw");
    private final JButton declineDraw = new JButton("Decline draw");
    private final JButton nudge = new JButton("Nudge");
    private final JButton retry = new JButton("Retry");
    private final JButton askBoard = new JButton("Ask for their board");
    private final JButton closeGame = new JButton("Close game");
    private final JTextArea chat = area(6);
    private final JTextField chatInput = new JTextField();
    private final JButton chatSend = new JButton("Send");
    private final JTextArea notices = area(4);
    private final java.util.Map<String, JButton> acceptButtons = new java.util.HashMap<>();

    /** Asks which piece a pawn becomes: 'q', 'r', 'b' or 'n'; 0 cancels. */
    private IntFunction<Character> promotion = square -> askPromotion();
    private Integer selected;
    private List<String> shownInvites = List.of();

    public GamePanel(Client client) {
        super(new BorderLayout(8, 8));
        this.client = client;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        add(board, BorderLayout.CENTER);

        JPanel side = new JPanel();
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(330, 480));
        status.setFont(status.getFont().deriveFont(Font.BOLD));
        side.add(titled("Radio", status));
        side.add(titled("Game", gameText));
        JPanel invite = new JPanel(new GridLayout(0, 1, 4, 4));
        invite.add(contactPicker);
        JPanel inviteButtons = new JPanel(new GridLayout(1, 2, 4, 4));
        inviteButtons.add(inviteAsWhite);
        inviteButtons.add(inviteAsBlack);
        invite.add(inviteButtons);
        invitesPanel.setLayout(new GridLayout(0, 1, 4, 4));
        invite.add(invitesPanel);
        side.add(titled("New game", invite));
        JPanel buttons = new JPanel(new GridLayout(0, 2, 4, 4));
        for (JButton b : List.of(resign, offerDraw, acceptDraw, declineDraw, nudge, retry, askBoard, closeGame)) {
            buttons.add(b);
        }
        side.add(titled("Actions", buttons));
        JPanel chatPanel = new JPanel(new BorderLayout(4, 4));
        chatPanel.add(new JScrollPane(chat), BorderLayout.CENTER);
        JPanel chatLine = new JPanel(new BorderLayout(4, 4));
        chatLine.add(chatInput, BorderLayout.CENTER);
        chatLine.add(chatSend, BorderLayout.EAST);
        chatPanel.add(chatLine, BorderLayout.SOUTH);
        side.add(titled("Chat", chatPanel));
        side.add(titled("Notices", new JScrollPane(notices)));
        add(side, BorderLayout.EAST);

        inviteAsWhite.addActionListener(e -> invite(Colour.WHITE));
        inviteAsBlack.addActionListener(e -> invite(Colour.BLACK));
        resign.addActionListener(e -> act(o -> client.resign(o)));
        closeGame.addActionListener(e -> act(o -> client.closeGame(o)));
        offerDraw.addActionListener(e -> act(o -> client.offerDraw(o)));
        acceptDraw.addActionListener(e -> act(o -> client.acceptDraw(o)));
        declineDraw.addActionListener(e -> act(o -> client.declineDraw(o)));
        nudge.addActionListener(e -> act(o -> client.nudge(o)));
        retry.addActionListener(e -> act(o -> client.retry(o)));
        askBoard.addActionListener(e -> act(o -> client.askForBoard(o)));
        chatSend.addActionListener(e -> sendChat());
        chatInput.addActionListener(e -> sendChat());
        refresh();
    }

    public Client client() {
        return client;
    }

    /** Reads the client's state into the panel; the window calls it 5 times a second. */
    public void refresh() {
        status.setText(client.status() + (client.selfName().isEmpty() ? "" : " as " + client.selfName()));
        List<String> names = client.contacts().stream().map(Contact::name).toList();
        if (!names.equals(items(contactPicker))) {
            Object picked = contactPicker.getSelectedItem();
            contactPicker.removeAllItems();
            names.forEach(contactPicker::addItem);
            if (picked != null && names.contains(picked)) {
                contactPicker.setSelectedItem(picked);
            }
        }
        boolean canInvite = client.canStartGame() && !names.isEmpty();
        inviteAsWhite.setEnabled(canInvite);
        inviteAsBlack.setEnabled(canInvite);
        refreshInvites();

        String o = opponent();
        GameView g = game();
        boolean running = g != null && client.result(o) == null;
        boolean frozen = running && client.boardFrozen(o);
        resign.setEnabled(running);
        closeGame.setEnabled(g != null && !running); // a finished game, kept to review until closed (MES-20)
        offerDraw.setEnabled(running && !frozen && !client.drawOfferOpen(o));
        acceptDraw.setEnabled(running && client.drawOffered(o));
        declineDraw.setEnabled(running && client.drawOffered(o));
        nudge.setEnabled(running && client.canNudge(o));
        retry.setEnabled(g != null && client.canRetry(o));
        askBoard.setEnabled(frozen);
        chatInput.setEnabled(o != null);
        chatSend.setEnabled(o != null);
        gameText.setText(describe(g, o));
        String chatText = o == null ? "" : String.join("\n", client.chat(o).stream()
                .map(l -> (l.mine() ? "You: " : o + ": ") + l.text()).toList());
        if (!chatText.equals(chat.getText())) {
            chat.setText(chatText);
        }
        List<String> all = client.notices();
        String noticeText = String.join("\n", all.subList(Math.max(0, all.size() - 6), all.size()));
        if (!noticeText.equals(notices.getText())) {
            notices.setText(noticeText);
        }
        board.repaint();
    }

    /** A click on a square, 0 (a1) to 63 (h8): pick a piece, then where it goes. */
    void clickSquare(int square) {
        String o = opponent();
        Board b = position();
        if (o == null || b == null || client.result(o) != null) {
            selected = null;
            return;
        }
        boolean mine = isMine(b.squares()[square]);
        if (selected == null || selected == square) {
            selected = mine && selected == null ? square : null;
            return;
        }
        int from = selected;
        selected = null;
        char pro = 0;
        int piece = b.squares()[from];
        if ((piece == 1 || piece == 9) && (square / 8 == 7 || square / 8 == 0)) {
            pro = promotion.apply(square);
            if (pro == 0) {
                return;
            }
        }
        if (!client.play(o, from, square, pro) && mine) {
            selected = square; // not a legal move: pick this piece instead
        }
    }

    private boolean isMine(int piece) {
        GameView g = game();
        if (g == null || piece == 0) {
            return false;
        }
        return g.yourColour() == Colour.WHITE ? piece < 8 : piece > 8;
    }

    // what tests and the window reach

    JComboBox<String> contactPicker() {
        return contactPicker;
    }

    JButton inviteAsWhiteButton() {
        return inviteAsWhite;
    }

    JButton acceptButton(String from) {
        return Objects.requireNonNull(acceptButtons.get(from), "no invite from " + from);
    }

    JButton resignButton() {
        return resign;
    }

    JButton closeGameButton() {
        return closeGame;
    }

    JButton retryButton() {
        return retry;
    }

    String statusText() {
        return status.getText();
    }

    String gameText() {
        return gameText.getText();
    }

    void setPromotionChooser(IntFunction<Character> chooser) {
        promotion = chooser;
    }

    // inner workings

    private String describe(GameView g, String o) {
        if (g == null) {
            List<String> sent = client.invitesSent();
            return sent.isEmpty() ? "No game. Pick a contact and invite them."
                    : "Waiting for " + String.join(", ", sent) + " to answer.";
        }
        StringBuilder s = new StringBuilder("Against " + o + ", you play "
                + (g.yourColour() == Colour.WHITE ? "White" : "Black") + "\n");
        String result = client.result(o);
        if (result != null) {
            s.append(result);
        } else if (client.boardFrozen(o)) {
            s.append("Your board differs from " + o + "'s: ask for theirs, or resign.");
        } else {
            s.append(g.yourTurn() ? "Your move" : o + " to move");
        }
        MoveState last = client.myMoveState(o);
        if (last != null) {
            s.append("\nYour last move: ").append(last.label());
        }
        String notCounted = client.notCounted(o);
        if (notCounted != null) {
            s.append("\nNot counted: ").append(notCounted);
        }
        return s.toString();
    }

    private void refreshInvites() {
        List<InviteView> invites = client.invites();
        List<String> key = invites.stream().map(i -> i.from() + "/" + i.yourColour()).toList();
        if (key.equals(shownInvites)) {
            return;
        }
        shownInvites = key;
        invitesPanel.removeAll();
        acceptButtons.clear();
        for (InviteView i : invites) {
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
            row.add(new JLabel(i.from() + " invites you to play "
                    + (i.yourColour() == Colour.WHITE ? "White" : "Black")));
            JButton accept = new JButton("Accept");
            JButton decline = new JButton("Decline");
            accept.addActionListener(e -> {
                client.accept(i.from());
                refresh();
            });
            decline.addActionListener(e -> {
                client.decline(i.from());
                refresh();
            });
            acceptButtons.put(i.from(), accept);
            row.add(accept);
            row.add(decline);
            invitesPanel.add(row);
        }
        invitesPanel.revalidate();
    }

    private void invite(Colour colour) {
        Object to = contactPicker.getSelectedItem();
        if (to != null) {
            client.invite(to.toString(), colour);
            refresh();
        }
    }

    private void act(java.util.function.Consumer<String> action) {
        String o = opponent();
        if (o != null) {
            action.accept(o);
            refresh();
        }
    }

    private void sendChat() {
        String o = opponent();
        String text = chatInput.getText().trim();
        if (o != null && !text.isEmpty() && client.sendChat(o, text)) {
            chatInput.setText("");
            refresh();
        }
    }

    private GameView game() {
        List<GameView> games = client.games();
        return games.isEmpty() ? null : games.get(games.size() - 1);
    }

    private String opponent() {
        GameView g = game();
        return g == null ? null : g.opponent();
    }

    private Board position() {
        String o = opponent();
        return o == null ? null : client.position(o);
    }

    private char askPromotion() {
        String[] options = {"Queen", "Rook", "Bishop", "Knight"};
        int i = JOptionPane.showOptionDialog(this, "Promote to", "Promotion", JOptionPane.DEFAULT_OPTION,
                JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
        return i < 0 ? 0 : "qrbn".charAt(i);
    }

    private static List<String> items(JComboBox<String> box) {
        List<String> items = new java.util.ArrayList<>();
        for (int i = 0; i < box.getItemCount(); i++) {
            items.add(box.getItemAt(i));
        }
        return items;
    }

    private static JTextArea area(int rows) {
        JTextArea a = new JTextArea(rows, 24);
        a.setEditable(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        return a;
    }

    private static JComponent titled(String title, JComponent c) {
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(BorderFactory.createTitledBorder(title));
        p.add(c, BorderLayout.CENTER);
        return p;
    }

    /** The board, seen from the player's side. */
    private final class BoardView extends JComponent {

        BoardView() {
            setPreferredSize(new Dimension(480, 480));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    int size = cell();
                    int col = e.getX() / size;
                    int row = e.getY() / size;
                    if (col < 8 && row < 8) {
                        clickSquare(squareAt(col, row));
                        refresh();
                    }
                }
            });
        }

        private int cell() {
            return Math.max(1, Math.min(getWidth(), getHeight()) / 8);
        }

        private boolean blackBelow() {
            GameView g = game();
            return g != null && g.yourColour() == Colour.BLACK;
        }

        private int squareAt(int col, int row) {
            return blackBelow() ? row * 8 + (7 - col) : (7 - row) * 8 + col;
        }

        @Override
        protected void paintComponent(Graphics g) {
            int size = cell();
            Board b = position();
            int[] squares = b == null ? meshcorechess.rules.Rules.start().board().squares() : b.squares();
            g.setFont(new Font(Font.SERIF, Font.PLAIN, (int) (size * 0.8)));
            for (int row = 0; row < 8; row++) {
                for (int col = 0; col < 8; col++) {
                    int sq = squareAt(col, row);
                    boolean light = (sq / 8 + sq % 8) % 2 == 1;
                    g.setColor(Objects.equals(selected, sq) ? SELECTED : light ? LIGHT : DARK);
                    g.fillRect(col * size, row * size, size, size);
                    int v = squares[sq];
                    if (v != 0) {
                        String piece = String.valueOf(PIECES.charAt(v));
                        g.setColor(Color.BLACK);
                        int w = g.getFontMetrics().stringWidth(piece);
                        g.drawString(piece, col * size + (size - w) / 2, row * size + (int) (size * 0.8));
                    }
                }
            }
        }
    }
}
