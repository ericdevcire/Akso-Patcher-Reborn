package axoloti.swingui.components.displays;

import axoloti.preferences.Theme;
import axoloti.swingui.animation.UiAnimator;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/**
 * Akso Patcher Reborn — Smooth 60fps vertical bar display.
 */
public class VBarComponent extends ADispComponent implements UiAnimator.Animated {

    private double targetValue;
    private double displayValue;
    private double max;
    private double min;
    private static final int HEIGHT = 64;
    private static final int WIDTH = 10;
    private static final Dimension DIM = new Dimension(WIDTH, HEIGHT + 2);

    public VBarComponent(double value, double min, double max) {
        this.max = max;
        this.min = min;
        this.targetValue = value;
        this.displayValue = value;
        setPreferredSize(DIM);
        setMaximumSize(DIM);
        setMinimumSize(DIM);
        setOpaque(false);
        UiAnimator.register(this);
    }

    private float valToY(double v) {
        if (max <= min) {
            return HEIGHT;
        }
        double norm = Math.max(0.0, Math.min(1.0, (v - min) / (max - min)));
        return (float) (1.0 + (1.0 - norm) * HEIGHT);
    }

    @Override
    public boolean tick(double dtSeconds) {
        double diff = targetValue - displayValue;
        if (Math.abs(diff) < 1e-4) {
            if (displayValue != targetValue) {
                displayValue = targetValue;
                return true;
            }
            return false;
        }
        double alpha = Math.min(1.0, dtSeconds * 22.0);
        displayValue += diff * alpha;
        return true;
    }

    @Override
    public Component getComponent() {
        return this;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Theme t = Theme.getCurrentTheme();
            RoundRectangle2D.Float bg = new RoundRectangle2D.Float(1f, 1f, WIDTH - 2f, HEIGHT, 3f, 3f);
            g2.setColor(t.getGraphBackground());
            g2.fill(bg);

            float yVal = valToY(displayValue);
            float yZero = valToY(0.0);
            float top = Math.min(yVal, yZero);
            float bh = Math.abs(yZero - yVal);
            if (bh > 0.5f) {
                g2.setColor(t.Cable_Frac32);
                g2.fill(new RoundRectangle2D.Float(2.5f, top, WIDTH - 5f, bh, 2f, 2f));
            }

            g2.setStroke(new BasicStroke(1.0f));
            g2.setColor(t.Object_Border_Unselected);
            g2.draw(bg);
        } finally {
            g2.dispose();
        }
    }

    @Override
    public void setValue(double value) {
        value = Math.max(min, Math.min(max, value));
        if (this.targetValue != value) {
            this.targetValue = value;
            repaint();
        }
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
}
