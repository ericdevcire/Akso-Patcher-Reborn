package axoloti.swingui.patch.object.outlet;

import axoloti.preferences.Theme;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;
import javax.swing.JComponent;

/**
 * Akso Patcher Reborn — Clean minimalist circular outlet port with widened
 * 14x14 hit zone and crisp hover/snap highlight ring.
 */
class JackOutputComponent extends JComponent {

    private static final int SZ = 14;
    private static final Dimension DIM = new Dimension(SZ, SZ);
    private static final Stroke STROKE = new BasicStroke(1.4f);
    private static final Stroke STROKE_HOVER = new BasicStroke(2.0f);

    private boolean connected = false;
    private boolean highlighted = false;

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
            Color fg = getForeground();
            if (highlighted && fg != null) {
                g2.setColor(new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 64));
                g2.fill(new Ellipse2D.Float(1.0f, 1.0f, SZ - 2.0f, SZ - 2.0f));
            }
            Ellipse2D.Float circle = new Ellipse2D.Float(3.5f, 3.5f, SZ - 7.0f, SZ - 7.0f);
            g2.setColor(connected ? fg : Theme.getCurrentTheme().Object_Default_Background);
            g2.fill(circle);
            g2.setStroke(highlighted ? STROKE_HOVER : STROKE);
            g2.setColor(fg);
            g2.draw(circle);
            if (!connected) {
                // Subtle center dot to distinguish outlets from inlets cleanly
                g2.fill(new Ellipse2D.Float(6.0f, 6.0f, 2.0f, 2.0f));
            }
        } finally {
            g2.dispose();
        }
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
        repaint();
    }

    public void setHighlighted(boolean highlighted) {
        if (this.highlighted != highlighted) {
            this.highlighted = highlighted;
            repaint();
        }
    }
}
