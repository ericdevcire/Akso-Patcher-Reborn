package axoloti.swingui.components.displays;

import axoloti.preferences.Theme;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Akso Patcher Reborn — Modernized vector ScopeComponent with hairline grid
 * and translucent area fill (zero DSP overhead on the STM32H7).
 */
public class ScopeComponent extends ADispComponent {

    private final int length = 64;
    private final int vsize = 48;
    private final float[] value = new float[length];
    private int index = 0;
    private final double max;
    private final double min;

    public ScopeComponent(double min, double max) {
        this.max = max;
        this.min = min;
        float mid = vsize * 0.5f;
        for (int i = 0; i < length; i++) {
            value[i] = mid;
        }
        initComponent();
    }

    private void initComponent() {
        Dimension d = new Dimension(length + 4, vsize + 4);
        setMinimumSize(d);
        setMaximumSize(d);
        setPreferredSize(d);
        setOpaque(false);
    }

    private static final Stroke STROKE_BORDER = new BasicStroke(1.0f);
    private static final Stroke STROKE_TRACE = new BasicStroke(1.25f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke STROKE_OLD = new BasicStroke(1.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            Theme theme = Theme.getCurrentTheme();
            int w = getWidth() - 1;
            int h = getHeight() - 1;
            RoundRectangle2D.Float bg = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, 4f, 4f);
            g2.setColor(theme.getGraphBackground());
            g2.fill(bg);

            // Subtle hairline grid
            g2.setColor(theme.getGraphGridColor());
            g2.setStroke(STROKE_BORDER);
            float midY = h * 0.5f;
            g2.drawLine(2, (int) midY, w - 2, (int) midY);
            g2.drawLine(w / 2, 2, w / 2, h - 2);

            Color accent = theme.Cable_Frac32;
            Color fill = new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 28);

            // Recent segment with subtle area fill
            if (index > 1) {
                Path2D.Float trace = new Path2D.Float();
                Path2D.Float area = new Path2D.Float();
                trace.moveTo(2f, value[0]);
                area.moveTo(2f, midY);
                area.lineTo(2f, value[0]);
                for (int i = 1; i < index; i++) {
                    float x = 2f + i;
                    trace.lineTo(x, value[i]);
                    area.lineTo(x, value[i]);
                }
                area.lineTo(2f + (index - 1), midY);
                area.closePath();
                g2.setColor(fill);
                g2.fill(area);
                g2.setStroke(STROKE_TRACE);
                g2.setColor(accent);
                g2.draw(trace);
            }

            // Older trailing segment
            if (index < length - 2) {
                Path2D.Float old = new Path2D.Float();
                old.moveTo(2f + index, value[index]);
                for (int i = index + 1; i < length; i++) {
                    old.lineTo(2f + i, value[i]);
                }
                g2.setStroke(STROKE_OLD);
                g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 95));
                g2.draw(old);
            }

            g2.setStroke(STROKE_BORDER);
            g2.setColor(theme.Object_Border_Unselected);
            g2.draw(bg);
        } finally {
            g2.dispose();
        }
    }

    @Override
    public void setValue(double value) {
        if (value < min) {
            value = min;
        }
        if (value > max) {
            value = max;
        }
        this.value[index++] = (float) (2.0 + vsize - ((value - min) * vsize / (max - min)));
        if (index >= length) {
            index = 0;
        }
        repaint();
    }

    public double getMinimum() {
        return min;
    }

    public double getMaximum() {
        return max;
    }
}
