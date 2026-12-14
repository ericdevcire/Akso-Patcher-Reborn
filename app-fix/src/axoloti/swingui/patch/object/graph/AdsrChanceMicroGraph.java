package axoloti.swingui.patch.object.graph;

import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.preferences.Theme;
import axoloti.swingui.animation.UiAnimator;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;

/**
 * Interactive probabilistic transient envelope visualizer for REBORN/env/adsr_chance.
 * Drag horizontally to adjust attack/decay slant, vertically to adjust trigger chance.
 */
public final class AdsrChanceMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private double playPhase = 0.0;
    private boolean dragging = false;

    public AdsrChanceMicroGraph(IAxoObjectInstance obj) {
        super(obj, 160, 58);
        setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        setToolTipText("Drag X: rise/fall slant · Drag Y: trigger chance");

        MouseAdapter ma = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1) {
                    dragging = true;
                    updateFromMouse(e.getX(), e.getY());
                    e.consume();
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragging) {
                    updateFromMouse(e.getX(), e.getY());
                    e.consume();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                dragging = false;
            }
        };
        addMouseListener(ma);
        addMouseMotionListener(ma);
        UiAnimator.register(this);
    }

    private ParameterInstanceFrac32 pDelay()  { return findFracParam("delay"); }
    private ParameterInstanceFrac32 pTime()   { return findFracParam("time"); }
    private ParameterInstanceFrac32 pHold()   { return findFracParam("hold"); }
    private ParameterInstanceFrac32 pSlant()  { return findFracParam("slant"); }
    private ParameterInstanceFrac32 pEase()   { return findFracParam("ease"); }
    private ParameterInstanceFrac32 pChance() { return findFracParam("chance"); }

    private void updateFromMouse(int mx, int my) {
        double nx = Math.max(0.0, Math.min(1.0, (mx - 6.0) / Math.max(10.0, getWidth() - 12.0)));
        double ny = Math.max(0.0, Math.min(1.0, 1.0 - (my - 6.0) / Math.max(10.0, getHeight() - 12.0)));
        setNorm(pSlant(), nx);
        setNorm(pChance(), ny);
        repaint();
    }

    private static double applyEase(double t, double ease) {
        if (t <= 0.0) return 0.0;
        if (t >= 1.0) return 1.0;
        return Math.pow(t, Math.pow(2.5, -ease));
    }

    @Override
    public boolean tick(double dtSeconds) {
        boolean loop = getBoolParam("loop");
        if (!loop) {
            return false;
        }
        double timeNorm = getNorm(pTime(), 0.3);
        double dur = 0.25 + timeNorm * 2.0;
        playPhase = (playPhase + dtSeconds / dur) % 1.0;
        return true;
    }

    @Override
    public Component getComponent() {
        return this;
    }

    @Override
    public void dispose() {
        UiAnimator.unregister(this);
        super.dispose();
    }

    @Override
    protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
        double delayN = getNorm(pDelay(), 0.0);
        double timeN = Math.max(0.05, getNorm(pTime(), 0.35));
        double holdN = getNorm(pHold(), 0.0);
        double slant = getNorm(pSlant(), 0.5) * 2.0 - 1.0;
        double ease = getNorm(pEase(), 0.5) * 2.0 - 1.0;
        double chance = getNorm(pChance(), 1.0);
        boolean loop = getBoolParam("loop");

        double dW = delayN * 0.25;
        double hW = holdN * 0.25;
        double activeW = Math.max(0.15, 1.0 - dW - hW);
        double riseFrac = 0.5 + slant * 0.46;
        double rW = activeW * riseFrac;
        double fW = activeW * (1.0 - riseFrac);

        float topY = y + 12f;
        float botY = y + h - 6f;
        float spanH = Math.max(8f, botY - topY);

        // Baseline
        g2.setStroke(STROKE_GRID);
        g2.setColor(withAlpha(theme.getGraphGridColor(), 140));
        g2.draw(new Line2D.Float(x, botY, x + w, botY));

        // Build envelope curve + fill
        Path2D.Float curve = new Path2D.Float();
        Path2D.Float fill = new Path2D.Float();
        int steps = Math.max(48, (int) w);
        for (int i = 0; i <= steps; i++) {
            double u = (double) i / steps;
            double v;
            if (u < dW) {
                v = 0.0;
            } else if (u < dW + rW) {
                v = applyEase((u - dW) / Math.max(1e-4, rW), ease);
            } else if (u < dW + rW + hW) {
                v = 1.0;
            } else {
                v = 1.0 - applyEase((u - dW - rW - hW) / Math.max(1e-4, fW), -ease);
            }
            float px = x + (float) (u * w);
            float py = botY - (float) (v * spanH);
            if (i == 0) {
                curve.moveTo(px, py);
                fill.moveTo(px, botY);
                fill.lineTo(px, py);
            } else {
                curve.lineTo(px, py);
                fill.lineTo(px, py);
            }
        }
        fill.lineTo(x + w, botY);
        fill.closePath();

        Color acc = theme.Cable_Frac32;
        g2.setColor(withAlpha(acc, (int) (25 + chance * 45)));
        g2.fill(fill);
        g2.setStroke(STROKE_CURVE);
        g2.setColor(acc);
        g2.draw(curve);

        // Animated playhead dot when loop is enabled
        if (loop) {
            double u = playPhase;
            double v;
            if (u < dW) v = 0.0;
            else if (u < dW + rW) v = applyEase((u - dW) / Math.max(1e-4, rW), ease);
            else if (u < dW + rW + hW) v = 1.0;
            else v = 1.0 - applyEase((u - dW - rW - hW) / Math.max(1e-4, fW), -ease);
            float cx = x + (float) (u * w);
            float cy = botY - (float) (v * spanH);
            g2.setColor(new Color(0xD9, 0xA1, 0x36));
            g2.fill(new Ellipse2D.Float(cx - 2.7f, cy - 2.7f, 5.4f, 5.4f));
        }

        // Chance bar along bottom edge
        g2.setColor(withAlpha(new Color(0x3A, 0xA6, 0x6E), 185));
        g2.fill(new Rectangle2D.Float(x + 2f, y + h - 3.5f, (float) ((w - 4f) * chance), 2.2f));

        // Top labels
        g2.setFont(FONT_TINY);
        g2.setColor(withAlpha(theme.Object_Default_Foreground, 175));
        int pct = (int) Math.round(chance * 100.0);
        g2.drawString(String.format("CHANCE %d%%%s", pct, loop ? " · LOOP" : ""), x + 4f, y + 8.5f);
    }
}
