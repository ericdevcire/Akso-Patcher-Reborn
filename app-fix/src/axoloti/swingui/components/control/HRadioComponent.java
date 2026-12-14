package axoloti.swingui.components.control;

import axoloti.preferences.Theme;
import axoloti.utils.KeyUtils;
import java.awt.BasicStroke;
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
 * Akso Patcher Reborn — Minimalist circular dot horizontal radio control
 * (faithful to Akso's original dot radios, with crisp anti-aliased rendering).
 */
public class HRadioComponent extends ACtrlComponent {

    private double value;
    private int n;
    private final int bsize = 13;
    private boolean dragAction = false;

    public HRadioComponent(int value, int n) {
        super();
        this.value = 0;
        this.n = n;
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(bsize * n + 2, bsize + 2);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(bsize * n + 2, bsize + 2);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(bsize * n + 2, bsize + 2);
    }

    int mousePosToVal(int x, int y) {
        int i = x / bsize;
        return Math.max(0, Math.min(n - 1, i));
    }

    @Override
    protected void mouseDragged(MouseEvent e) {
        if (dragAction) {
            fireValue(mousePosToVal(e.getX(), e.getY()));
        }
    }

    @Override
    protected void mousePressed(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            grabFocus();
            if (e.getButton() == 1) {
                fireEventAdjustmentBegin();
                fireValue(mousePosToVal(e.getX(), e.getY()));
                dragAction = true;
            }
        }
    }

    @Override
    protected void mouseReleased(MouseEvent e) {
        if (dragAction) {
            fireEventAdjustmentFinished();
            dragAction = false;
        }
    }

    @Override
    public void keyPressed(KeyEvent ke) {
        if (KeyUtils.isIgnoreModifierDown(ke)) {
            return;
        }
        switch (ke.getKeyCode()) {
            case KeyEvent.VK_LEFT:
            case KeyEvent.VK_DOWN:
                fireEventAdjustmentBegin();
                fireValue(Math.max(0, value - 1));
                fireEventAdjustmentFinished();
                ke.consume();
                break;
            case KeyEvent.VK_RIGHT:
            case KeyEvent.VK_UP:
                fireEventAdjustmentBegin();
                fireValue(Math.min(n - 1, value + 1));
                fireEventAdjustmentFinished();
                ke.consume();
                break;
            default:
        }
    }

    @Override
    void keyReleased(KeyEvent ke) {
    }

    private static final Stroke STROKE = new BasicStroke(1.15f);

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Theme t = Theme.getCurrentTheme();
            int sel = (int) Math.round(value);
            float rOuter = 4.6f;
            float rInner = 2.4f;
            float cy = getHeight() * 0.5f;
            for (int i = 0; i < n; i++) {
                float cx = i * bsize + bsize * 0.5f + 1f;
                Ellipse2D.Float outer = new Ellipse2D.Float(cx - rOuter, cy - rOuter, rOuter * 2f, rOuter * 2f);
                g2.setColor(t.getGraphBackground());
                g2.fill(outer);
                boolean active = isEnabled() && (i == sel);
                g2.setStroke(STROKE);
                g2.setColor(active
                        ? t.Component_Illuminated
                        : (isFocusOwner() ? t.Component_Mid_Dark : t.Object_Border_Unselected));
                g2.draw(outer);
                if (active) {
                    g2.setColor(t.Component_Illuminated);
                    g2.fill(new Ellipse2D.Float(cx - rInner, cy - rInner, rInner * 2f, rInner * 2f));
                }
            }
        } finally {
            g2.dispose();
        }
    }

    @Override
    public void setValue(double value) {
        if (this.value != value) {
            this.value = value;
            repaint();
        }
    }

    public void fireValue(double value) {
        setValue(value);
        fireEvent();
    }

    @Override
    public double getValue() {
        return value;
    }

    public void setMax(int n) {
        this.n = n;
        revalidate();
        repaint();
    }

    public int getMax() {
        return n;
    }
}
