package axoloti.swingui.patch.object.outlet;

import axoloti.preferences.Theme;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;
import javax.swing.JComponent;

/**
 * Akso Patcher Reborn — Clean minimalist circular outlet port.
 */
class JackOutputComponent extends JComponent {

    private static final int SZ = 10;
    private static final Dimension DIM = new Dimension(SZ, SZ);
    private static final Stroke STROKE = new BasicStroke(1.4f);

    private boolean connected = false;

    JackOutputComponent() {
        setMinimumSize(DIM);
        setMaximumSize(DIM);
        setPreferredSize(DIM);
        setSize(DIM);
        setAlignmentY(CENTER_ALIGNMENT);
        setAlignmentX(RIGHT_ALIGNMENT);
        setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Ellipse2D.Float circle = new Ellipse2D.Float(2.0f, 2.0f, SZ - 4.0f, SZ - 4.0f);
            g2.setColor(connected ? getForeground() : Theme.getCurrentTheme().Object_Default_Background);
            g2.fill(circle);
            g2.setStroke(STROKE);
            g2.setColor(getForeground());
            g2.draw(circle);
            if (!connected) {
                // Subtle center dot to distinguish outlets from inlets cleanly
                g2.fill(new Ellipse2D.Float(4.1f, 4.1f, 1.8f, 1.8f));
            }
        } finally {
            g2.dispose();
        }
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
        repaint();
    }
}
