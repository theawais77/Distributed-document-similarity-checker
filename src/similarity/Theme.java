package similarity;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.UIManager;
import javax.swing.border.Border;

/** The "evidence desk" look: warm paper, dark ink, and red used only for matching text. */
final class Theme {

    static final Color DESK = new Color(0xEFE8DA);
    static final Color PAPER = new Color(0xFBF8F1);
    static final Color INK = new Color(0x2B2925);
    static final Color FADED_INK = new Color(0x6A6256);
    static final Color LINE = new Color(0xD6CCB8);
    static final Color MATCH = new Color(0xB3261E);
    static final Color MATCH_WASH = new Color(0xF5CFC7);

    static final Font BODY = new Font("Segoe UI", Font.PLAIN, 13);
    static final Font BOLD = new Font("Segoe UI Semibold", Font.PLAIN, 13);
    static final Font SMALL = new Font("Segoe UI", Font.PLAIN, 12);
    static final Font TITLE = new Font("Georgia", Font.BOLD, 22);
    static final Font HEADING = new Font("Georgia", Font.BOLD, 15);
    static final Font READING = new Font("Georgia", Font.PLAIN, 14);
    static final Font CODE = new Font("Consolas", Font.PLAIN, 13);

    private Theme() {
    }

    static void install() {
        FlatLaf.setGlobalExtraDefaults(Map.of(
                "@background", "#EFE8DA",
                "@foreground", "#2B2925",
                "@accentColor", "#6B5E4B",
                "@componentBackground", "#FBF8F1"));
        UIManager.put("defaultFont", BODY);
        UIManager.put("Button.arc", 6);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Table.selectionBackground", new Color(0xE4D9C2));
        UIManager.put("Table.selectionForeground", INK);
        UIManager.put("Table.selectionInactiveBackground", new Color(0xE4D9C2));
        UIManager.put("Table.selectionInactiveForeground", INK);
        UIManager.put("ProgressBar.foreground", INK);
        UIManager.put("ProgressBar.background", LINE);
        UIManager.put("SplitPaneDivider.style", "plain");
        FlatLightLaf.setup();
    }

    static JLabel label(String text, Font font, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    static Border sheet() {
        return BorderFactory.createLineBorder(LINE);
    }

    static Border space(int top, int left, int bottom, int right) {
        return BorderFactory.createEmptyBorder(top, left, bottom, right);
    }

    /** Two sheets of paper with one matching line. */
    static Image icon() {
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        for (int x : new int[] {2, 17}) {
            g.setColor(PAPER);
            g.fillRect(x, 4, 13, 24);
            g.setColor(INK);
            g.drawRect(x, 4, 12, 23);
            g.fillRect(x + 3, 9, 7, 2);
            g.fillRect(x + 3, 21, 7, 2);
            g.setColor(MATCH);
            g.fillRect(x + 3, 14, 7, 4);
        }
        g.dispose();
        return image;
    }
}
