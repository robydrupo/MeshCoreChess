package meshcorechess.app;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;

import meshcorechess.ble.BlePeripheral;
import meshcorechess.ble.RadioScanner;
import meshcorechess.ble.Radios;

/**
 * Finds the radio: scans for 5 s (listening only) and connects at once when exactly one "MeshCore-..." radio is
 * found; otherwise the player picks. Nothing about the radio is written to disk.
 */
final class RadioChooser {

    private static final int SCAN_MILLIS = 5_000;

    private final Consumer<BlePeripheral> chosen;
    private final JFrame frame = new JFrame("MeshCore Chess: choose your radio");
    private final JLabel status = new JLabel(" ");
    private final DefaultListModel<String> names = new DefaultListModel<>();
    private final JList<String> list = new JList<>(names);
    private final JCheckBox all = new JCheckBox("Show all Bluetooth devices (for a radio with its own Bluetooth name)");
    private final JButton scan = new JButton("Scan again");
    private final JButton connect = new JButton("Connect");
    private List<BlePeripheral> found = List.of();
    private boolean first = true;

    RadioChooser(Consumer<BlePeripheral> chosen) {
        this.chosen = chosen;
        JPanel p = new JPanel(new BorderLayout(8, 8));
        p.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        p.add(status, BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(8);
        p.add(new JScrollPane(list), BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout());
        south.add(all, BorderLayout.NORTH);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(scan);
        buttons.add(connect);
        south.add(buttons, BorderLayout.SOUTH);
        p.add(south, BorderLayout.SOUTH);
        frame.setContentPane(p);
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setSize(520, 340);
        scan.addActionListener(e -> scan());
        all.addActionListener(e -> scan());
        connect.addActionListener(e -> pick(list.getSelectedIndex()));
        list.addListSelectionListener(e -> connect.setEnabled(list.getSelectedIndex() >= 0));
    }

    void show() {
        AppIcon.applyTo(frame);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        scan();
    }

    private void scan() {
        boolean showAll = all.isSelected();
        scan.setEnabled(false);
        connect.setEnabled(false);
        names.clear();
        status.setText("Looking for radios (5 seconds)... The phone app must be disconnected from the radio.");
        new SwingWorker<List<BlePeripheral>, Void>() {
            @Override
            protected List<BlePeripheral> doInBackground() throws Exception {
                if (!RadioScanner.bluetoothOn()) {
                    throw new IllegalStateException("Bluetooth is off or there is no Bluetooth adapter.");
                }
                return RadioScanner.scan(SCAN_MILLIS, showAll);
            }

            @Override
            protected void done() {
                scan.setEnabled(true);
                try {
                    found = get();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setText(cause instanceof IllegalStateException ? cause.getMessage()
                            : "Scanning failed. Is Bluetooth allowed for this app?");
                    found = List.of();
                    return;
                }
                found.forEach(p -> names.addElement(p.name()));
                if (found.isEmpty()) {
                    status.setText("No radio found. Is it on and near? Scan again, or show all devices.");
                } else if (Radios.connectAtOnce(found.size(), first, showAll)) {
                    pick(0);
                } else {
                    status.setText("Pick your radio and press Connect.");
                }
                first = false;
            }
        }.execute();
    }

    private void pick(int i) {
        if (i < 0 || i >= found.size()) {
            return;
        }
        frame.dispose();
        chosen.accept(found.get(i));
    }
}
