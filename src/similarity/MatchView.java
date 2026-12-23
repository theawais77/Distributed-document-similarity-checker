package similarity;

import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter.DefaultHighlightPainter;

/** Shows two extracted texts side by side, with their shared passages highlighted. */
class MatchView extends JPanel {

    /** One highlighted stretch of text, and a matching position in the other document. */
    private record Passage(int start, int end, int otherStart) {
    }

    private final JLabel heading = Theme.label("Compare", Theme.HEADING, Theme.INK);
    private final JButton next = new JButton("Next passage");
    private final JLabel leftName = Theme.label(" ", Theme.BOLD, Theme.INK);
    private final JLabel rightName = Theme.label(" ", Theme.BOLD, Theme.INK);
    private final JTextArea left = textArea("text of the first file");
    private final JTextArea right = textArea("text of the second file");
    private List<Passage> passages = List.of();
    private int current;

    MatchView() {
        super(new BorderLayout(0, 6));
        setOpaque(false);
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(heading, BorderLayout.CENTER);
        top.add(next, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        JPanel sheets = new JPanel(new GridLayout(1, 2, 10, 0));
        sheets.setOpaque(false);
        sheets.add(sheet(leftName, left));
        sheets.add(sheet(rightName, right));
        add(sheets, BorderLayout.CENTER);

        next.addActionListener(e -> goTo((current + 1) % passages.size()));
        clear("Select a pair to compare the two files");
    }

    void clear(String message) {
        heading.setText(message);
        leftName.setText(" ");
        rightName.setText(" ");
        left.setText("");
        right.setText("");
        passages = List.of();
        next.setEnabled(false);
    }

    void show(Report.RankedPair pair) {
        passages = findPassages(pair.first(), pair.second());
        fill(leftName, left, pair.first(), passages);
        fill(rightName, right, pair.second(), findPassages(pair.second(), pair.first()));
        next.setEnabled(passages.size() > 1);
        SwingUtilities.invokeLater(() -> goTo(0)); // after the text has been laid out
    }

    /** Joins overlapping shared fingerprints into passages. */
    private static List<Passage> findPassages(Report.Document document, Report.Document other) {
        Map<Long, Integer> otherStarts = new HashMap<>();
        other.fingerprints().forEach(f -> otherStarts.put(f.hash(), f.start()));
        List<Fingerprint> shared = document.fingerprints().stream()
                .filter(f -> otherStarts.containsKey(f.hash()))
                .sorted(Comparator.comparingInt(Fingerprint::start))
                .toList();

        List<Passage> passages = new ArrayList<>();
        for (Fingerprint f : shared) {
            Passage last = passages.isEmpty() ? null : passages.get(passages.size() - 1);
            if (last != null && f.start() <= last.end()) {
                passages.set(passages.size() - 1,
                        new Passage(last.start(), Math.max(last.end(), f.end()), last.otherStart()));
            } else {
                passages.add(new Passage(f.start(), f.end(), otherStarts.get(f.hash())));
            }
        }
        return passages;
    }

    private static void fill(JLabel name, JTextArea area, Report.Document document, List<Passage> passages) {
        name.setText(document.name());
        name.setToolTipText(document.name());
        boolean code = document.name().toLowerCase().endsWith(".java");
        area.setFont(code ? Theme.CODE : Theme.READING);
        // Same length as the original text, so highlight positions stay correct.
        area.setText(document.extracted().text().replace('\r', ' '));
        area.getHighlighter().removeAllHighlights();
        for (Passage passage : passages) {
            try {
                area.getHighlighter().addHighlight(passage.start(), passage.end(),
                        new DefaultHighlightPainter(Theme.MATCH_WASH));
            } catch (BadLocationException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private void goTo(int index) {
        if (index >= passages.size()) {
            return;
        }
        current = index;
        heading.setText("Shared passage " + (index + 1) + " of " + passages.size());
        scrollTo(left, passages.get(index).start());
        scrollTo(right, passages.get(index).otherStart());
    }

    private static void scrollTo(JTextArea area, int position) {
        try {
            area.setCaretPosition(position);
            Rectangle2D place = area.modelToView2D(position);
            if (place != null) {
                int height = area.getVisibleRect().height;
                area.scrollRectToVisible(new Rectangle(0, Math.max(0, (int) place.getY() - 30), 1, height));
            }
        } catch (BadLocationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JTextArea textArea(String description) {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBackground(Theme.PAPER);
        area.setForeground(Theme.INK);
        area.setBorder(Theme.space(10, 14, 10, 14));
        area.getAccessibleContext().setAccessibleName(description);
        return area;
    }

    private static JPanel sheet(JLabel name, JTextArea area) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(Theme.PAPER);
        panel.setBorder(Theme.sheet());
        name.setBorder(Theme.space(8, 14, 4, 14));
        panel.add(name, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(null);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }
}
