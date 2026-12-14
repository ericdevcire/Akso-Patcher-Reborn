package axoloti.swingui.components.displays;

import axoloti.preferences.Theme;
import axoloti.utils.Constants;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Arc2D;
import java.awt.geom.Line2D;

/**
 * Akso Patcher Reborn — Minimalist thin-arc dial readout display.
 */
public class DispComponent extends ADispComponent {

    private double value;
    private final double max;
    private final double min;
    private boolean overflow = false;
    private static final Dimension DIM = new Dimension(28, 32);

    public DispComponent(double value, double min, double max) {
        this.value = value;
        this.max = max;
        this.min = min;
        setPreferredSize(DIM);
        setMaximumSize(DIM);
        setMinimumSize(DIM);
        setOpaque(false);
    }

    private static final Stroke STROKE_TRACK = new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke STROKE_ARC = new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            Theme t = Theme.getCurrentTheme();
            int w = getWidth();
            int h = getHeight();
            float r = Math.min(w - 6, h - 12) * 0.5f;
            float cx = w * 0.5f;
            float cy = r + 2.5f;

            g2.setStroke(STROKE_TRACK);
            g2.setColor(t.Component_Mid_Light);
            g2.draw(new Arc2D.Float(cx - r, cy - r, r * 2f, r * 2f, 225f, -270f, Arc2D.OPEN));

            double norm = (max > min) ? Math.max(0.0, Math.min(1.0, (value - min) / (max - min))) : 0.0;
            Color accent = overflow ? t.Error_Text : t.Cable_Frac32;
            g2.setStroke(STROKE_ARC);
            g2.setColor(accent);
            g2.draw(new Arc2D.Float(cx - r, cy - r, r * 2f, r * 2f, 225f, (float) (-norm * 270.0), Arc2D.OPEN));

            double th = 0.75 * Math.PI + norm * (1.5 * Math.PI);
            g2.draw(new Line2D.Float(cx, cy, cx + (float) (Math.cos(th) * (r - 1.5f)), cy + (float) (Math.sin(th) * (r - 1.5f))));

            String s = String.format("%.1f", value);
            g2.setFont(Constants.FONT_MONO);
            g2.setColor(overflow ? t.Error_Text : t.getMutedTextColor());
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(s, Math.max(0, (w - fm.stringWidth(s)) / 2), h - 1);
        } finally {
            g2.dispose();
        }
    }

    @Override
    public void setValue(double value) {
        overflow = false;
        if (value < min) {
            value = min;
            overflow = true;
        }
        if (value > max) {
            value = max;
            overflow = true;
        }
        if (this.value != value) {
            this.value = value;
            repaint();
        }
    }

    public double getMinimum() {
        return min;
    }

    public double getMaximum() {
        return max;
    }
}
