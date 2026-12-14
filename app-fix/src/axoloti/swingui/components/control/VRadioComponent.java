package axoloti.swingui.components.control;

import axoloti.preferences.Theme;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;

/**
 * Akso Patcher Reborn — Minimalist circular dot vertical radio control
 * (faithful to Akso's original dot radios, with crisp anti-aliased rendering).
 */
public class VRadioComponent extends HRadioComponent {

    private static final int BSIZE = 13;
    private static final Stroke STROKE = new BasicStroke(1.15f);

    public VRadioComponent(int value, int n) {
        super(value, n);
    }

    @Override
    int mousePosToVal(int x, int y) {
        int i = y / BSIZE;
        return Math.max(0, Math.min(getMax() - 1, i));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Theme t = Theme.getCurrentTheme();
            int count = getMax();
            int sel = (int) Math.round(getValue());
            float rOuter = 4.6f;
            float rInner = 2.4f;
            float cx = getWidth() * 0.5f;
            for (int i = 0; i < count; i++) {
                float cy = i * BSIZE + BSIZE * 0.5f + 1f;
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
    public Dimension getMinimumSize() {
        return new Dimension(BSIZE + 2, BSIZE * getMax() + 2);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(BSIZE + 2, BSIZE * getMax() + 2);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(BSIZE + 2, BSIZE * getMax() + 2);
    }
}
