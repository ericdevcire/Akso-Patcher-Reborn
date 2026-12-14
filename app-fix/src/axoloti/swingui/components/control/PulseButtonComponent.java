package axoloti.swingui.components.control;

import axoloti.preferences.Theme;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;

/**
 * Akso Patcher Reborn — Tactile minimalist circular trigger button.
 */
public class PulseButtonComponent extends ACtrlComponent {

    private double value;
    private static final int BSIZE = 15;
    private static final Dimension DIM = new Dimension(BSIZE, BSIZE);

    public PulseButtonComponent() {
        super();
        this.value = 0;
        setMinimumSize(DIM);
        setMaximumSize(DIM);
        setPreferredSize(DIM);
        setSize(DIM);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    @Override
    protected void mouseDragged(MouseEvent e) {
    }

    @Override
    protected void mousePressed(MouseEvent e) {
        grabFocus();
        if (e.getButton() == 1) {
            fireValue(1.0);
        }
    }

    @Override
    protected void mouseReleased(MouseEvent e) {
        if (e.getButton() == 1 && !e.isShiftDown()) {
            fireValue(0.0);
        }
    }

    @Override
    public void keyPressed(KeyEvent ke) {
        if (ke.getKeyCode() == KeyEvent.VK_SPACE) {
            fireValue(1.0);
            ke.consume();
        }
    }

    @Override
    void keyReleased(KeyEvent ke) {
        if (ke.getKeyCode() == KeyEvent.VK_SPACE) {
            fireValue(0.0);
            ke.consume();
        }
    }

    private static final Stroke STROKE = new BasicStroke(1.25f);

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Theme t = Theme.getCurrentTheme();
            boolean on = value > 0.0;
            Ellipse2D.Float circle = new Ellipse2D.Float(2.5f, 2.5f, BSIZE - 5f, BSIZE - 5f);
            if (on) {
                Color c = t.Cable_Bool32;
                g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 60));
                g2.fill(new Ellipse2D.Float(0.5f, 0.5f, BSIZE - 1f, BSIZE - 1f));
                g2.setColor(c);
                g2.fill(circle);
            } else {
                g2.setColor(t.getGraphBackground());
                g2.fill(circle);
                g2.setStroke(STROKE);
                g2.setColor(isFocusOwner() ? t.Component_Illuminated : t.Component_Mid_Dark);
                g2.draw(circle);
            }
        } finally {
            g2.dispose();
        }
    }

    @Override
    public void setValue(double value) {
        if (this.value != value) {
            this.value = value;
        }
        repaint();
    }

    public void fireValue(double value) {
        setValue(value);
        fireEvent();
    }

    @Override
    public double getValue() {
        return value;
    }
}
