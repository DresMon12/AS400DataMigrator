package ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.border.TitledBorder;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

public final class UiTheme {
    public static final Color BG_COLOR = new Color(0xF4, 0xF6, 0xF9);
    public static final Color CARD_BG = Color.WHITE;
    public static final Color HEADER_BG = new Color(0x16, 0x2A, 0x45);
    public static final Color HEADER_SUB = new Color(0xCB, 0xD5, 0xE1);
    public static final Color BORDER_COLOR = new Color(0xD5, 0xDC, 0xE6);
    public static final Color TEXT_COLOR = new Color(0x1E, 0x29, 0x3B);
    public static final Color TITLE_COLOR = new Color(0x0F, 0x17, 0x2A);
    public static final Color MUTED_TEXT = new Color(0x5B, 0x66, 0x78);

    public static final Color PRIMARY = new Color(0x1D, 0x6F, 0xDB);
    public static final Color PRIMARY_HOVER = new Color(0x15, 0x57, 0xB0);
    public static final Color DANGER = new Color(0xDC, 0x26, 0x26);
    public static final Color DANGER_HOVER = new Color(0xB9, 0x1C, 0x1C);
    public static final Color DISABLED_BG = new Color(0xCB, 0xD5, 0xE1);
    public static final Color DISABLED_FG = new Color(0x64, 0x74, 0x8B);

    public static final Color SUCCESS = new Color(0x1E, 0x7F, 0x4F);
    public static final Color ERROR = new Color(0xB4, 0x23, 0x18);
    public static final Color WARN = new Color(0x9A, 0x67, 0x00);

    public static final Color LOG_BG = new Color(0x0F, 0x17, 0x2A);
    public static final Color LOG_INFO = new Color(0xCB, 0xD5, 0xE1);
    public static final Color LOG_OK = new Color(0x4A, 0xDE, 0x80);
    public static final Color LOG_WARN = new Color(0xFB, 0xBF, 0x24);
    public static final Color LOG_ERR = new Color(0xF8, 0x71, 0x71);

    public static final Font FONT_REGULAR = resolveFont(new String[] { "Segoe UI", "Ubuntu", "SansSerif" }, Font.PLAIN, 12);
    public static final Font FONT_BOLD = resolveFont(new String[] { "Segoe UI", "Ubuntu", "SansSerif" }, Font.BOLD, 12);
    public static final Font FONT_SMALL = resolveFont(new String[] { "Segoe UI", "Ubuntu", "SansSerif" }, Font.PLAIN, 11);
    public static final Font FONT_HEADER = resolveFont(new String[] { "Segoe UI", "Ubuntu", "SansSerif" }, Font.BOLD, 18);
    public static final Font FONT_MONO = resolveFont(new String[] { "Consolas", "JetBrains Mono", "Monospaced" }, Font.PLAIN, 12);

    private UiTheme() {
    }

    public static void installLookAndFeel() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Mantiene el Look & Feel por defecto
        }
        UIManager.put("Label.font", FONT_REGULAR);
        UIManager.put("Button.font", FONT_REGULAR);
        UIManager.put("CheckBox.font", FONT_REGULAR);
        UIManager.put("ComboBox.font", FONT_REGULAR);
        UIManager.put("TextField.font", FONT_REGULAR);
        UIManager.put("PasswordField.font", FONT_REGULAR);
        UIManager.put("TabbedPane.font", FONT_BOLD);
        UIManager.put("Table.font", FONT_MONO);
        UIManager.put("TableHeader.font", FONT_BOLD);
    }

    public static Border createCardBorder(String title) {
        Border line = BorderFactory.createLineBorder(BORDER_COLOR, 1);
        TitledBorder titled = BorderFactory.createTitledBorder(
                line, " " + title + " ", TitledBorder.LEFT, TitledBorder.TOP, FONT_BOLD, TITLE_COLOR
        );
        Border inner = BorderFactory.createEmptyBorder(3, 8, 5, 8);
        return BorderFactory.createCompoundBorder(titled, inner);
    }

    public static JButton createActionButton(String text, Color bg, Color hoverBg) {
        return new ActionButton(text, bg, hoverBg);
    }

    public static List<Image> createAppIcons() {
        List<Image> icons = new ArrayList<Image>();
        icons.add(drawIcon(16));
        icons.add(drawIcon(32));
        icons.add(drawIcon(64));
        return icons;
    }

    private static Image drawIcon(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        g2.setColor(HEADER_BG);
        int arc = Math.max(4, size / 4);
        g2.fillRoundRect(0, 0, size, size, arc, arc);

        float stroke = Math.max(1.4f, size / 12.0f);
        g2.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        int pad = Math.max(3, size / 5);
        int y1 = size * 38 / 100;
        int y2 = size * 64 / 100;
        int arrow = Math.max(2, size / 8);

        // Flecha superior (->)
        g2.setColor(new Color(0x60, 0xA5, 0xFA));
        g2.drawLine(pad, y1, size - pad, y1);
        g2.drawLine(size - pad - arrow, y1 - arrow, size - pad, y1);
        g2.drawLine(size - pad - arrow, y1 + arrow, size - pad, y1);

        // Flecha inferior (<-)
        g2.setColor(new Color(0x4A, 0xDE, 0x80));
        g2.drawLine(pad, y2, size - pad, y2);
        g2.drawLine(pad + arrow, y2 - arrow, pad, y2);
        g2.drawLine(pad + arrow, y2 + arrow, pad, y2);

        g2.dispose();
        return img;
    }

    private static Font resolveFont(String[] candidates, int style, int size) {
        String[] available = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        for (String candidate : candidates) {
            for (String family : available) {
                if (family.equalsIgnoreCase(candidate)) {
                    return new Font(family, style, size);
                }
            }
        }
        return new Font(Font.SANS_SERIF, style, size);
    }

    public static void styleAsCard(JComponent comp) {
        comp.setBackground(CARD_BG);
        comp.setOpaque(true);
    }

    private static class ActionButton extends JButton {
        private final Color normalBg;
        private final Color hoverBg;
        private boolean hovering = false;

        ActionButton(String text, Color normalBg, Color hoverBg) {
            super(text);
            this.normalBg = normalBg;
            this.hoverBg = hoverBg;
            setFont(FONT_BOLD);
            setForeground(Color.WHITE);
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(7, 14, 7, 14));

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hovering = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovering = false;
                    repaint();
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            int w = fm.stringWidth(getText()) + 30;
            int h = Math.max(30, fm.getHeight() + 14);
            return new Dimension(w, h);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            Color bg;
            Color fg;
            if (!isEnabled()) {
                bg = DISABLED_BG;
                fg = DISABLED_FG;
            } else if (getModel().isPressed()) {
                bg = hoverBg.darker();
                fg = Color.WHITE;
            } else if (hovering) {
                bg = hoverBg;
                fg = Color.WHITE;
            } else {
                bg = normalBg;
                fg = Color.WHITE;
            }

            g2.setColor(bg);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);

            FontMetrics fm = g2.getFontMetrics(getFont());
            int textX = (getWidth() - fm.stringWidth(getText())) / 2;
            int textY = ((getHeight() - fm.getHeight()) / 2) + fm.getAscent();
            g2.setFont(getFont());
            g2.setColor(fg);
            g2.drawString(getText(), textX, textY);
            g2.dispose();
        }
    }
}
