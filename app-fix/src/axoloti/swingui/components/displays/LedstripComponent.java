package axoloti.swingui.components.displays;

import axoloti.preferences.Theme;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;

/**
 * Akso Patcher Reborn — Clean glowing LED strip indicator.
 */
public class LedstripComponent extends ADispComponent {

    private double value;
    private final int n;
    private static final int BSIZE = 12;

    public LedstripComponent(int value, int n) {
        this.value = 0;
        this.n = n;
        Dimension d = new Dimension(BSIZE * n + 2, BSIZE + 2);
        setMinimumSize(d);
        setPreferredSize(d);
        setMaximumSize(d);
        setSize(d);
        setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Theme t = Theme.getCurrentTheme();
            Color onCol = t.Led_Strip_On;
            Color offCol = t.Led_Strip_Off;
            Color halo = new Color(onCol.getRed(), onCol.getGreen(), onCol.getBlue(), 65);
            int v = (int) value;
            for (int i = 0; i < n; i++) {
                float cx = i * BSIZE + BSIZE * 0.5f + 1f;
                float cy = BSIZE * 0.5f + 1f;
                if ((v & 1) != 0) {
                    g2.setColor(halo);
                    g2.fill(new Ellipse2D.Float(cx - 4.5f, cy - 4.5f, 9f, 9f));
                    g2.setColor(onCol);
                    g2.fill(new Ellipse2D.Float(cx - 2.8f, cy - 2.8f, 5.6f, 5.6f));
                } else {
                    g2.setColor(offCol);
                    g2.fill(new Ellipse2D.Float(cx - 2.6f, cy - 2.6f, 5.2f, 5.2f));
                }
                v >>= 1;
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
}
