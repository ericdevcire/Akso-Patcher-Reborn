package axoloti.swingui.patch;

import axoloti.preferences.Theme;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JPanel;

/**
 * Akso Patcher Reborn — Translucent architectural marquee selection box.
 */
public class SelectionRectangle extends JPanel {

    public SelectionRectangle() {
        setLayout(null);
        setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color accent = Theme.getCurrentTheme().Object_Border_Selected;
            RoundRectangle2D.Float rect = new RoundRectangle2D.Float(
                    0.5f, 0.5f, Math.max(1f, getWidth() - 1f), Math.max(1f, getHeight() - 1f), 4f, 4f);
            g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 28));
            g2.fill(rect);
            g2.setStroke(new BasicStroke(1.0f));
            g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 180));
            g2.draw(rect);
        } finally {
            g2.dispose();
        }
    }
}
