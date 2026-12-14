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
import java.awt.geom.RoundRectangle2D;

/**
 * Akso Patcher Reborn — Minimalist rounded toggle / bit-bank control.
 */
public class CheckboxComponent extends ACtrlComponent {

    private double value;
    private final int n;
    private final int bsize = 13;
    private int selIndex = -1;
    private boolean dragAction = false;
    private boolean dragValue = false;

    public CheckboxComponent(int value, int n) {
        super();
        this.value = 0;
        this.n = n;
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private void setFieldValue(int position, boolean val) {
        if (position < 0 || position >= n) {
            return;
        }
        int mask = 1 << position;
        int v = (int) value;
        if (val) {
            v |= mask;
        } else {
            v &= ~mask;
        }
        fireValue((double) v);
    }

    private boolean getFieldValue(int position) {
        return (((int) value) & (1 << position)) != 0;
    }

    @Override
    protected void mouseDragged(MouseEvent e) {
        if (dragAction) {
            int i = e.getX() / bsize;
            if (i >= 0 && i < n) {
                setFieldValue(i, dragValue);
            }
        }
    }

    @Override
    protected void mousePressed(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            grabFocus();
            if (e.getButton() == 1) {
                int i = e.getX() / bsize;
                if (i >= 0 && i < n) {
                    fireEventAdjustmentBegin();
                    dragAction = true;
                    dragValue = !getFieldValue(i);
                    setFieldValue(i, dragValue);
                    selIndex = i;
                }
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
                selIndex = Math.max(0, selIndex - 1);
                repaint();
                ke.consume();
                break;
            case KeyEvent.VK_RIGHT:
                selIndex = Math.min(n - 1, selIndex + 1);
                repaint();
                ke.consume();
                break;
            case KeyEvent.VK_SPACE:
                if (selIndex < 0) {
                    selIndex = 0;
                }
                fireEventAdjustmentBegin();
                setFieldValue(selIndex, !getFieldValue(selIndex));
                fireEventAdjustmentFinished();
                ke.consume();
                break;
            case KeyEvent.VK_UP:
                if (selIndex < 0) {
                    selIndex = 0;
                }
                fireEventAdjustmentBegin();
                setFieldValue(selIndex, true);
                fireEventAdjustmentFinished();
                ke.consume();
                break;
            case KeyEvent.VK_DOWN:
                if (selIndex < 0) {
                    selIndex = 0;
                }
                fireEventAdjustmentBegin();
                setFieldValue(selIndex, false);
                fireEventAdjustmentFinished();
                ke.consume();
                break;
            default:
        }
    }

    @Override
    void keyReleased(KeyEvent ke) {
    }

    private static final Stroke STROKE_THIN = new BasicStroke(1.0f);
    private static final Stroke STROKE_FOCUS = new BasicStroke(1.5f);

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Theme t = Theme.getCurrentTheme();
            int v = (int) value;
            for (int i = 0; i < n; i++) {
                float x = i * bsize + 1f;
                float y = 1f;
                float s = bsize - 2f;
                boolean on = isEnabled() && ((v & (1 << i)) != 0);
                RoundRectangle2D.Float box = new RoundRectangle2D.Float(x, y, s, s, 3.5f, 3.5f);
                if (on) {
                    g2.setColor(t.Component_Illuminated);
                    g2.fill(box);
                } else {
                    g2.setColor(isEnabled() ? t.getGraphBackground() : t.Object_Default_Background);
                    g2.fill(box);
                    g2.setStroke((isFocusOwner() && i == selIndex) ? STROKE_FOCUS : STROKE_THIN);
                    g2.setColor((isFocusOwner() && i == selIndex) ? t.Component_Illuminated : t.Object_Border_Unselected);
                    g2.draw(box);
                }
            }
        } finally {
            g2.dispose();
        }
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
}
