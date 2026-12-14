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
 * Interactive multi-playhead tape region visualizer for REBORN/fx/tape_heads.
 * Drag horizontally to scrub region start, vertically to resize region length.
 */
public final class TapeHeadsMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private static final Color[] HEAD_COLORS = {
        new Color(0x3B, 0x82, 0xD6),
        new Color(0xD9, 0x4E, 0x4E),
        new Color(0x3A, 0xA6, 0x6E),
        new Color(0xD9, 0xA1, 0x36)
    };
    private static final double[] HEAD_SEMI = { 0.0, 7.0, -5.0, 12.0 };

    private final double[] headPhase = { 0.0, 0.25, 0.5, 0.75 };
    private boolean dragging = false;

    public TapeHeadsMicroGraph(IAxoObjectInstance obj) {
        super(obj, 172, 66);
        setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        setToolTipText("Drag X: region start · Drag Y: region length");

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

    private ParameterInstanceFrac32 pStart()  { return findFracParam("start"); }
    private ParameterInstanceFrac32 pLength() { return findFracParam("length"); }
    private ParameterInstanceFrac32 pSpeed()  { return findFracParam("speed"); }
    private ParameterInstanceFrac32 pSpread() { return findFracParam("spread"); }
    private ParameterInstanceFrac32 pFade()   { return findFracParam("fade"); }
    private ParameterInstanceFrac32 pSlant()  { return findFracParam("slant"); }

    private void updateFromMouse(int mx, int my) {
        double nx = Math.max(0.0, Math.min(0.98, (mx - 6.0) / Math.max(10.0, getWidth() - 12.0)));
        double ny = Math.max(0.04, Math.min(1.0, 1.0 - (my - 6.0) / Math.max(10.0, getHeight() - 12.0)));
        setNorm(pStart(), nx);
        setNorm(pLength(), ny);
        repaint();
    }

    @Override
    public boolean tick(double dtSeconds) {
        double speedSemi = (getNorm(pSpeed(), 0.5) * 2.0 - 1.0) * 24.0;
        double spread = getNorm(pSpread(), 0.25);
        double len = Math.max(0.05, getNorm(pLength(), 0.5));
        for (int h = 0; h < 4; h++) {
            double ratio = Math.pow(2.0, (speedSemi + HEAD_SEMI[h] * spread) / 12.0);
            headPhase[h] = (headPhase[h] + dtSeconds * 0.35 * ratio / len) % 1.0;
        }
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
        double start = getNorm(pStart(), 0.0);
        double len = Math.max(0.04, getNorm(pLength(), 0.5));
        double fade = getNorm(pFade(), 0.15);
        double slant = getNorm(pSlant(), 0.5) * 2.0 - 1.0;
        boolean rec = getBoolParam("rec");
        boolean rev = getBoolParam("reverse");

        float midY = y + h * 0.52f;

        // Subtle buffer waveform backdrop
        g2.setStroke(STROKE_CURVE_THIN);
        g2.setColor(withAlpha(theme.getGraphGridColor(), 160));
        int bars = Math.max(24, (int) (w / 3));
        for (int i = 0; i < bars; i++) {
            double u = (double) i / bars;
            double amp = 0.25 + 0.55 * Math.abs(Math.sin(u * 17.0) * Math.cos(u * 7.3 + 0.6));
            float bx = x + (float) (u * w);
            float bh = (float) (amp * h * 0.28);
            g2.draw(new Line2D.Float(bx, midY - bh, bx, midY + bh));
        }

        // Highlighted playback region (wrapping if start + len > 1)
        float rx = x + (float) (start * w);
        float rw = (float) (Math.min(1.0 - start, len) * w);
        Color regFill = withAlpha(theme.Component_Primary, 38);
        g2.setColor(regFill);
        g2.fill(new Rectangle2D.Float(rx, y + 10f, rw, h - 12f));
        if (start + len > 1.0) {
            float wrapW = (float) ((start + len - 1.0) * w);
            g2.fill(new Rectangle2D.Float(x, y + 10f, wrapW, h - 12f));
        }

        // Window fade/slant outline over region
        if (fade > 0.01) {
            Path2D.Float env = new Path2D.Float();
            double peak = Math.max(0.05, Math.min(0.95, 0.5 + slant * 0.42));
            double att = peak * fade;
            double rel = (1.0 - peak) * fade;
            int nPts = 36;
            for (int i = 0; i <= nPts; i++) {
                double u = (double) i / nPts;
                double e = 1.0;
                if (u < att && att > 1e-4) e = 0.5 * (1.0 - Math.cos(Math.PI * (u / att)));
                else if (u > 1.0 - rel && rel > 1e-4) e = 0.5 * (1.0 - Math.cos(Math.PI * ((1.0 - u) / rel)));
                double gx = (start + u * len) % 1.0;
                float px = x + (float) (gx * w);
                float py = (y + h - 4f) - (float) (e * (h - 18f));
                if (i == 0 || (i > 0 && gx < ((start + ((double) (i - 1) / nPts) * len) % 1.0))) {
                    env.moveTo(px, py);
                } else {
                    env.lineTo(px, py);
                }
            }
            g2.setStroke(STROKE_DASHED);
            g2.setColor(withAlpha(theme.Component_Primary, 160));
            g2.draw(env);
        }

        // 4 animated playhead cursors
        g2.setStroke(STROKE_CURVE);
        for (int hIdx = 0; hIdx < 4; hIdx++) {
            double u = rev ? (1.0 - headPhase[hIdx]) : headPhase[hIdx];
            double pos = (start + u * len) % 1.0;
            float hx = x + (float) (pos * w);
            Color hc = HEAD_COLORS[hIdx];
            g2.setColor(withAlpha(hc, 210));
            g2.draw(new Line2D.Float(hx, y + 11f, hx, y + h - 3f));
            float dotY = y + 16f + hIdx * ((h - 26f) / 3f);
            g2.fill(new Ellipse2D.Float(hx - 2.5f, dotY - 2.5f, 5f, 5f));
        }

        // Status badges
        g2.setFont(FONT_TINY);
        g2.setColor(rec ? new Color(0xE0, 0x45, 0x45) : withAlpha(theme.Object_Default_Foreground, 175));
        String badge = (rec ? "● REC" : "PLAY") + (rev ? " · REV" : "");
        g2.drawString(badge, x + 4f, y + 8.5f);
    }
}
