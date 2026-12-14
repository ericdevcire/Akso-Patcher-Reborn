package axoloti.swingui.components.control;

import axoloti.preferences.Theme;
import axoloti.utils.KeyUtils;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * Akso Patcher Reborn — Minimalist vertical fader with hairline track and pill thumb.
 */
public class VSliderComponent extends ACtrlComponent {

    private double value;
    private final double initialValue;
    private double max;
    private double min;
    private double tick;
    private int dragStartY;
    private double dragStartValue;

    private static final int HEIGHT = 112;
    private static final int WIDTH = 14;
    private static final Dimension DIM = new Dimension(WIDTH, HEIGHT);
    final int margin = 2;

    public VSliderComponent(double value, double min, double max, double tick) {
        super();
        this.max = max;
        this.min = min;
        this.value = value;
        this.initialValue = Math.max(min, Math.min(max, value));
        this.tick = tick;
        setSize(DIM);
        setPreferredSize(DIM);
        setMaximumSize(DIM);
        setMinimumSize(DIM);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR));
        addFocusListener(new FocusListener() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
        setupTransferHandler();
    }

    @Override
    protected void mouseDragged(MouseEvent e) {
        if (!isEnabled()) {
            return;
        }
        double scale = (max - min) / (HEIGHT - 12.0);
        if (e.isShiftDown() || KeyUtils.isControlOrCommandDown(e)) {
            scale *= 0.1;
        }
        double v = dragStartValue + (dragStartY - e.getYOnScreen()) * scale;
        if (!e.isShiftDown() && tick > 0) {
            v = Math.round(v / tick) * tick;
        }
        fireValue(v);
    }

    @Override
    protected void mousePressed(MouseEvent e) {
        if (!e.isPopupTrigger() && isEnabled()) {
            grabFocus();
            if (e.getButton() == 1) {
                if (e.getClickCount() == 2) {
                    fireEventAdjustmentBegin();
                    fireValue(initialValue);
                    fireEventAdjustmentFinished();
                    return;
                }
                fireEventAdjustmentBegin();
                dragStartY = e.getYOnScreen();
                dragStartValue = value;
            }
        }
    }

    @Override
    protected void mouseReleased(MouseEvent e) {
        if (!e.isPopupTrigger() && isEnabled()) {
            fireEventAdjustmentFinished();
        }
    }

    @Override
    public void keyPressed(KeyEvent ke) {
        if (!isEnabled() || KeyUtils.isIgnoreModifierDown(ke)) {
            return;
        }
        double steps = ke.isShiftDown() ? 0.1 : 1.0;
        switch (ke.getKeyCode()) {
            case KeyEvent.VK_UP:
            case KeyEvent.VK_RIGHT:
                fireEventAdjustmentBegin();
                fireValue(value + steps * tick);
                ke.consume();
                break;
            case KeyEvent.VK_DOWN:
            case KeyEvent.VK_LEFT:
                fireEventAdjustmentBegin();
                fireValue(value - steps * tick);
                ke.consume();
                break;
            case KeyEvent.VK_HOME:
                fireEventAdjustmentBegin();
                fireValue(max);
                fireEventAdjustmentFinished();
                ke.consume();
                break;
            case KeyEvent.VK_END:
                fireEventAdjustmentBegin();
                fireValue(min);
                fireEventAdjustmentFinished();
                ke.consume();
                break;
            default:
        }
    }

    @Override
    void keyReleased(KeyEvent ke) {
        if (isEnabled()) {
            switch (ke.getKeyCode()) {
                case KeyEvent.VK_UP:
                case KeyEvent.VK_RIGHT:
                case KeyEvent.VK_DOWN:
                case KeyEvent.VK_LEFT:
                    fireEventAdjustmentFinished();
                    ke.consume();
                    break;
                default:
            }
        }
    }

    int valToPos(double v) {
        if (max <= min) {
            return HEIGHT - 6;
        }
        double norm = Math.max(0.0, Math.min(1.0, (v - min) / (max - min)));
        return (int) Math.round(6.0 + (1.0 - norm) * (HEIGHT - 12.0));
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Theme t = Theme.getCurrentTheme();
            float cx = WIDTH * 0.5f;

            // Slim vertical track
            RoundRectangle2D.Float track = new RoundRectangle2D.Float(cx - 1.5f, 4f, 3f, HEIGHT - 8f, 3f, 3f);
            g2.setColor(t.Component_Mid_Light);
            g2.fill(track);

            int py = valToPos(value);
            int p0 = (min < 0 && max > 0) ? valToPos(0.0) : (HEIGHT - 6);
            float top = Math.min(py, p0);
            float fh = Math.abs(p0 - py);
            if (isEnabled() && fh > 0.5f) {
                g2.setColor(isFocusOwner() ? t.Component_Illuminated : t.Component_Primary);
                g2.fill(new RoundRectangle2D.Float(cx - 1.5f, top, 3f, fh, 3f, 3f));
            }

            // Crisp pill fader cap
            RoundRectangle2D.Float thumb = new RoundRectangle2D.Float(1.5f, py - 3.5f, WIDTH - 3f, 7f, 3.5f, 3.5f);
            g2.setColor(t.Object_Default_Background);
            g2.fill(thumb);
            g2.setStroke(new BasicStroke(1.25f));
            g2.setColor(isFocusOwner() ? t.Component_Illuminated : t.Component_Primary);
            g2.draw(thumb);

            // Live automation overlay (green animated bar/dot = playing, red = armed/rec)
            Object autoState = getClientProperty("akso.auto.state");
            if (autoState != null) {
                boolean isRec = "REC".equals(autoState) || "ARM".equals(autoState);
                java.awt.Color col = isRec ? t.Cable_Frac32Buffer : t.Cable_Int32;
                Object modObj = getClientProperty("akso.auto.modNorm");
                if (!isRec && modObj instanceof Number) {
                    double modNorm = Math.max(0.0, Math.min(1.0, ((Number) modObj).doubleValue()));
                    int my = (int) Math.round(6.0 + (1.0 - modNorm) * (HEIGHT - 12.0));
                    float mTop = Math.min(py, my);
                    float mH = Math.abs(my - py);
                    g2.setColor(new java.awt.Color(col.getRed(), col.getGreen(), col.getBlue(), 220));
                    if (mH > 0.5f) {
                        g2.fill(new RoundRectangle2D.Float(cx - 2.0f, mTop, 4f, mH, 2f, 2f));
                    }
                    g2.fill(new java.awt.geom.Ellipse2D.Float(cx - 3.0f, my - 3.0f, 6f, 6f));
                } else {
                    g2.setStroke(new BasicStroke(1.5f));
                    g2.setColor(new java.awt.Color(col.getRed(), col.getGreen(), col.getBlue(),
                            "ARM".equals(autoState) ? 130 : 220));
                    g2.draw(new RoundRectangle2D.Float(1f, 2f, WIDTH - 2f, HEIGHT - 4f, 4f, 4f));
                }
            }
        } finally {
            g2.dispose();
        }
    }

    @Override
    public void setValue(double value) {
        value = Math.max(min, Math.min(max, value));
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

    public void setMinimum(double min) {
        this.min = min;
    }

    public double getMinimum() {
        return min;
    }

    public void setMaximum(double max) {
        this.max = max;
    }

    public double getMaximum() {
        return max;
    }

    @Override
    public void robotMoveToCenter() {
    }
}
