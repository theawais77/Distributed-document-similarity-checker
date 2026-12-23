package similarity;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * The coordinator's window. It holds no job state of its own: four times a second it asks the
 * coordinator for a snapshot and redraws what changed.
 */
class MainWindow {

    private final Coordinator coordinator;
    private final JFrame frame = new JFrame("Document Similarity Checker");
    private final JLabel folderLabel = Theme.label("", Theme.BODY, Theme.FADED_INK);
    private final JLabel status = Theme.label("", Theme.BOLD, Theme.INK);
    private final JLabel detail = Theme.label(" ", Theme.SMALL, Theme.FADED_INK);
    private final JProgressBar progress = new JProgressBar();
    private final JButton choose = new JButton("Choose folder");
    private final JButton start = new JButton("Start check");
    private final JPanel workerList = column();
    private final JPanel problemList = column();
    private final PairTable pairs = new PairTable();
    private final JTable table = new JTable(pairs);
    private final MatchView matchView = new MatchView();
    private final JTextArea log = new JTextArea();
    private final String address;
    private Path folder;
    private List<Snapshot.Worker> shownWorkers;
    private Report shownReport;

    MainWindow(Coordinator coordinator, Path folder, String address) {
        this.coordinator = coordinator;
        this.address = address;
        setFolder(folder);
    }

    void open() {
        build();
        Log.setListener(line -> SwingUtilities.invokeLater(() -> {
            log.append(line + "\n");
            log.setCaretPosition(log.getDocument().getLength());
        }));
        Log.info("Coordinator listening on " + address + ", process ID " + ProcessHandle.current().pid());
        refresh();
        new Timer(250, e -> refresh()).start();
        frame.setVisible(true);
    }

    private void build() {
        JPanel page = new JPanel(new BorderLayout(14, 12));
        page.setBackground(Theme.DESK);
        page.setBorder(Theme.space(14, 18, 14, 18));
        page.add(header(), BorderLayout.NORTH);
        page.add(sidebar(), BorderLayout.WEST);

        JPanel ranking = section("Ranked pairs", scroll(table));
        styleTable();
        JSplitPane results = split(ranking, matchView, 0.3);
        JSplitPane main = split(results, section("Event log", scroll(log)), 0.82);
        page.add(main, BorderLayout.CENTER);

        log.setEditable(false);
        log.setFont(Theme.CODE.deriveFont(12f));
        log.setForeground(Theme.FADED_INK);
        log.setBackground(Theme.PAPER);
        log.setBorder(Theme.space(6, 10, 6, 10));

        frame.setIconImage(Theme.icon());
        frame.setContentPane(page);
        frame.setSize(1240, 820);
        frame.setMinimumSize(new Dimension(960, 640));
        frame.setLocationRelativeTo(null);
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }
        });
    }

    private JComponent header() {
        JPanel titles = column();
        titles.add(Theme.label("Document Similarity Checker", Theme.TITLE, Theme.INK));
        titles.add(folderLabel);

        choose.addActionListener(e -> chooseFolder());
        start.addActionListener(e -> startJob());
        start.setBackground(Theme.INK);
        start.setForeground(Theme.PAPER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        buttons.setOpaque(false);
        buttons.add(choose);
        buttons.add(start);

        JPanel statusRow = new JPanel(new BorderLayout(16, 6));
        statusRow.setOpaque(false);
        statusRow.add(status, BorderLayout.WEST);
        statusRow.add(detail, BorderLayout.CENTER);
        progress.setPreferredSize(new Dimension(10, 4));
        statusRow.add(progress, BorderLayout.SOUTH);

        JPanel header = new JPanel(new BorderLayout(0, 10));
        header.setOpaque(false);
        header.add(titles, BorderLayout.CENTER);
        header.add(buttons, BorderLayout.EAST);
        header.add(statusRow, BorderLayout.SOUTH);
        return header;
    }

    private JComponent sidebar() {
        JSplitPane sidebar = split(section("Workers", scroll(top(workerList))),
                section("Not fully read", scroll(top(problemList))), 0.62);
        sidebar.setPreferredSize(new Dimension(270, 10));
        return sidebar;
    }

    private void styleTable() {
        table.setRowHeight(28);
        table.setShowHorizontalLines(true);
        table.setGridColor(Theme.LINE);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        ((JLabel) table.getTableHeader().getDefaultRenderer()).setHorizontalAlignment(JLabel.LEFT);
        table.getColumnModel().getColumn(0).setMinWidth(150);
        table.getColumnModel().getColumn(0).setMaxWidth(190);
        table.getColumnModel().getColumn(3).setMaxWidth(150);
        table.getColumnModel().getColumn(3).setPreferredWidth(140);
        table.getColumnModel().getColumn(0).setCellRenderer(new ScoreCell());
        table.getSelectionModel().addListSelectionListener(e -> {
            int row = table.getSelectedRow();
            if (!e.getValueIsAdjusting() && row >= 0) {
                matchView.show(pairs.get(row));
            }
        });
    }

    private void refresh() {
        Snapshot now = coordinator.snapshot();
        long connected = now.workers().stream().filter(w -> !w.lost()).count();
        boolean busy = now.state() == Snapshot.State.READING || now.state() == Snapshot.State.MATCHING;
        start.setEnabled(!busy && connected > 0);
        choose.setEnabled(!busy);
        progress.setMaximum(Math.max(1, now.total()));
        progress.setValue(now.done());

        status.setText(switch (now.state()) {
            case IDLE -> connected == 0 ? "Waiting for a worker to join" : "Ready with " + connected + " worker(s)";
            case READING -> "Reading files: " + now.done() + " of " + now.total();
            case MATCHING -> "Matching partitions: " + now.done() + " of " + now.total();
            case FINISHED -> "Finished in " + String.format("%.1f s", now.elapsedMillis() / 1000.0);
        });
        if (busy && connected == 0) {
            status.setText("No workers left. Start another worker to continue.");
        }
        String recovery = String.join("; ", now.recoveries());
        detail.setText(now.report() == null ? recovery + " " : String.format("%d of %d possible pairs examined%s",
                now.report().pairs().size(), now.report().possiblePairs(),
                recovery.isEmpty() ? "" : "  |  " + recovery));
        detail.setToolTipText(recovery.isEmpty() ? null : recovery);

        if (!now.workers().equals(shownWorkers)) {
            shownWorkers = now.workers();
            showWorkers();
        }
        if (now.report() != shownReport) {
            shownReport = now.report();
            showReport();
        }
    }

    private void showWorkers() {
        workerList.removeAll();
        if (shownWorkers.isEmpty()) {
            workerList.add(note("None yet. Run run-worker.bat to add one."));
        }
        for (Snapshot.Worker worker : shownWorkers) {
            Color ink = worker.lost() ? Theme.FADED_INK : Theme.INK;
            String activity = worker.lost() ? "Lost contact"
                    : worker.currentTask().isEmpty() ? "Waiting for work" : worker.currentTask();
            workerList.add(entry(worker.id() + (worker.lost() ? " (lost)" : ""), ink,
                    activity,
                    "Process " + worker.processId() + " on " + worker.computerName(),
                    "Tasks finished: " + worker.completedTasks()));
        }
        redraw(workerList);
    }

    private void showReport() {
        List<Report.RankedPair> ranked = shownReport == null ? List.of() : shownReport.pairs();
        pairs.set(ranked);
        problemList.removeAll();
        if (shownReport != null) {
            for (Report.Document document : shownReport.documents()) {
                ExtractedText extracted = document.extracted();
                if (extracted.status() != ExtractedText.Status.READ) {
                    problemList.add(entry(document.name(), Theme.INK,
                            extracted.status().toString(), extracted.note()));
                }
            }
            if (problemList.getComponentCount() == 0) {
                problemList.add(note("Every file was fully read."));
            }
        }
        redraw(problemList);
        if (!ranked.isEmpty()) {
            matchView.clear("Compare");
            table.setRowSelectionInterval(0, 0);
        } else {
            matchView.clear(shownReport == null ? "Results appear here when the check is finished"
                    : "No shared passages found");
        }
    }

    private void setFolder(Path newFolder) {
        folder = newFolder.toAbsolutePath().normalize();
        folderLabel.setText(folder.toString());
    }

    private void chooseFolder() {
        JFileChooser chooser = new JFileChooser(folder.toFile());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Choose a folder of submissions");
        if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
            setFolder(chooser.getSelectedFile().toPath());
        }
    }

    /** Listing a large folder can be slow, so it is done away from the window's own thread. */
    private void startJob() {
        start.setEnabled(false);
        Path chosen = folder;
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                coordinator.startJob(chosen);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                } catch (ExecutionException e) {
                    JOptionPane.showMessageDialog(frame, e.getCause().getMessage(),
                            "Could not start", JOptionPane.WARNING_MESSAGE);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    private void close() {
        frame.setVisible(false);
        new Thread(() -> {
            try {
                coordinator.stop(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            System.exit(0);
        }).start();
    }

    // ---- small building blocks ----

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    private static JPanel top(JPanel content) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(Theme.PAPER);
        panel.add(content, BorderLayout.NORTH);
        return panel;
    }

    private static JPanel section(String title, JComponent content) {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);
        panel.add(Theme.label(title, Theme.HEADING, Theme.INK), BorderLayout.NORTH);
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    private static JScrollPane scroll(JComponent content) {
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(Theme.sheet());
        scroll.getViewport().setBackground(Theme.PAPER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    private static JSplitPane split(JComponent first, JComponent second, double share) {
        JSplitPane pane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, first, second);
        first.setMinimumSize(new Dimension(10, 90));
        second.setMinimumSize(new Dimension(10, 90));
        first.setPreferredSize(new Dimension(10, (int) (640 * share)));
        second.setPreferredSize(new Dimension(10, (int) (640 * (1 - share))));
        pane.setResizeWeight(share);
        pane.setDividerSize(12);
        pane.setBorder(null);
        pane.setOpaque(false);
        return pane;
    }

    private static JComponent entry(String title, Color ink, String... lines) {
        JPanel entry = column();
        entry.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE), Theme.space(8, 12, 8, 12)));
        entry.add(entryLine(title, Theme.BOLD, ink));
        for (String line : lines) {
            entry.add(entryLine(line, Theme.SMALL, Theme.FADED_INK));
        }
        return entry;
    }

    /** Long names are shortened with "..." and shown in full as a tooltip. */
    private static JLabel entryLine(String text, java.awt.Font font, Color color) {
        JLabel label = Theme.label(text, font, color);
        label.setToolTipText(text);
        label.setMaximumSize(new Dimension(226, 22));
        label.setPreferredSize(new Dimension(226, 18));
        return label;
    }

    private static JComponent note(String text) {
        JLabel label = Theme.label("<html><body style='width:165px'>" + text + "</body></html>",
                Theme.SMALL, Theme.FADED_INK);
        label.setBorder(Theme.space(10, 12, 10, 12));
        return label;
    }

    private static void redraw(JComponent component) {
        component.add(Box.createVerticalStrut(1));
        component.revalidate();
        component.repaint();
    }

    private static class PairTable extends AbstractTableModel {
        private static final String[] COLUMNS = {"Score", "First file", "Second file", "Shared fingerprints"};
        private List<Report.RankedPair> rows = List.of();

        void set(List<Report.RankedPair> newRows) {
            rows = newRows;
            fireTableDataChanged();
        }

        Report.RankedPair get(int row) {
            return rows.get(row);
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int row, int column) {
            Report.RankedPair pair = rows.get(row);
            return switch (column) {
                case 0 -> pair.score();
                case 1 -> pair.first().name();
                case 2 -> pair.second().name();
                default -> pair.shared();
            };
        }
    }

    /** Shows the score as a number and a red bar. */
    private static class ScoreCell extends DefaultTableCellRenderer {
        private double score;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focused, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            score = (Double) value;
            setText(String.format("%.1f%%", score * 100));
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            int space = getWidth() - 70;
            g.setColor(Theme.LINE);
            g.fillRect(60, getHeight() / 2 - 3, space, 6);
            g.setColor(Theme.MATCH);
            g.fillRect(60, getHeight() / 2 - 3, (int) (space * score), 6);
        }
    }
}
