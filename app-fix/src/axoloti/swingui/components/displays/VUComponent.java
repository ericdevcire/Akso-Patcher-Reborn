package axoloti.swingui.components.displays;

import axoloti.preferences.Theme;
import axoloti.swingui.animation.UiAnimator;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/**
 * Akso Patcher Reborn — Smooth 60fps animated VU meter with peak-hold tick.
 * Runs 100% on the host JVM (zero STM32H7 overhead).
 */
public class VUComponent extends ADispComponent implements UiAnimator.Animated {

    private double targetPos = 0.0;
    private double displayPos = 0.0;
    private double peakPos = 0.0;
    private double peakHoldTime = 0.0;

    private static final int W = 8;
    private static final int H = 26;
    private static final Dimension DIM = new Dimension(W, H);

    public VUComponent() {
        setMinimumSize(DIM);
        setPreferredSize(DIM);
        setMaximumSize(DIM);
        setSize(DIM);
        setOpaque(false);
        UiAnimator.register(this);
    }

    @Override
    public void setValue(double value) {
        // Akso frac32.vu: DisplayInstanceViewFrac32 divides Q27 by 2^21, so 0 dBFS = 64.0
        double norm = Math.abs(value) / 64.0;
        double dB = 20.0 * Math.log10(norm + 1e-6); // ~ -120 .. 0 dB
        double pos = Math.max(0.0, Math.min(1.0, (dB + 54.0) / 54.0));
        this.targetPos = pos;
        if (pos > displayPos) {
            displayPos = pos;
        }
        if (pos >= peakPos) {
            peakPos = pos;
            peakHoldTime = 0.45; // hold peak for 450ms
        }
        repaint();
    }

    @Override
    public boolean tick(double dtSeconds) {
        boolean dirty = false;
        if (displayPos > targetPos) {
            displayPos = Math.max(targetPos, displayPos - dtSeconds * 2.2);
            dirty = true;
        }
        if (peakHoldTime > 0.0) {
            peakHoldTime -= dtSeconds;
        } else if (peakPos > displayPos) {
            peakPos = Math.max(displayPos, peakPos - dtSeconds * 0.9);
            dirty = true;
        }
        return dirty;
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
            float x = 1f;
            float w = W - 2f;
            float h = H - 2f;

            // Recessed track
            RoundRectangle2D.Float track = new RoundRectangle2D.Float(x, 1f, w, h, 2.5f, 2.5f);
            g2.setColor(t.getGraphGridColor());
            g2.fill(track);

            // Active segmented levels (green -> yellow -> coral red)
            float fillH = (float) (displayPos * h);
            if (fillH > 0.5f) {
                java.awt.Shape oldClip = g2.getClip();
                g2.clip(track);
                float greenH = h * 0.65f;
                float yellowH = h * 0.22f;
                float yBot = 1f + h;

                // Green band
                float gPart = Math.min(fillH, greenH);
                g2.setColor(t.VU_Bright_Green);
                g2.fillRect((int) x, Math.round(yBot - gPart), (int) w, Math.round(gPart) + 1);

                // Yellow band
                if (fillH > greenH) {
                    float yPart = Math.min(fillH - greenH, yellowH);
                    g2.setColor(t.VU_Bright_Yellow);
                    g2.fillRect((int) x, Math.round(yBot - greenH - yPart), (int) w, Math.round(yPart) + 1);
                }

                // Red band
                if (fillH > greenH + yellowH) {
                    float rPart = fillH - greenH - yellowH;
                    g2.setColor(t.VU_Bright_Red);
                    g2.fillRect((int) x, Math.round(yBot - fillH), (int) w, Math.round(rPart) + 1);
                }
                g2.setClip(oldClip);
            }

            // Peak hold tick
            if (peakPos > 0.03) {
                float py = 1f + h - (float) (peakPos * h);
                if (peakPos > 0.87) {
                    g2.setColor(t.VU_Bright_Red);
                } else if (peakPos > 0.65) {
                    g2.setColor(t.VU_Bright_Yellow);
                } else {
                    g2.setColor(t.VU_Bright_Green);
                }
                g2.fillRect((int) x, Math.round(py), (int) w, 2);
            }
        } finally {
            g2.dispose();
        }
    }
}
