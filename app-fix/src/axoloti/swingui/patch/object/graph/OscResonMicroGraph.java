package axoloti.swingui.patch.object.graph;

import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.patch.object.parameter.ParameterInstanceInt32;
import axoloti.preferences.Theme;
import axoloti.swingui.animation.UiAnimator;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Interactive comb resonator bank spectrum visualizer for REBORN/osc/osc_reson.
 * Drag horizontally to adjust interval spread, vertically to adjust resonance decay.
 */
public final class OscResonMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private static final String[] CHORD_NAMES = { "HARM", "5THS", "MIN9", "INHM" };
    private static final double[][] CHORD_RATIOS = {
        { 1.0, 2.0, 3.0, 4.0, 5.0, 6.0 },
        { 1.0, 1.5, 2.0, 3.0, 4.5, 6.0 },
        { 1.0, 1.1892, 1.4983, 1.7818, 2.2449, 2.9966 },
        { 1.0, 1.4142, 1.7321, 2.317, 2.871, 3.618 }
    };
    private static final Color[] RES_COLORS = {
        new Color(0x3B, 0x82, 0xD6),
        new Color(0x2F, 0x9E, 0xA8),
        new Color(0x3A, 0xA6, 0x6E),
        new Color(0xD9, 0xA1, 0x36),
        new Color(0xD9, 0x4E, 0x4E),
        new Color(0x8E, 0x5E, 0xC4)
    };

    private double shimmer = 0.0;
    private boolean dragging = false;

    public OscResonMicroGraph(IAxoObjectInstance obj) {
        super(obj, 160, 58);
        setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        setToolTipText("Drag X: interval spread · Drag Y: resonance decay");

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

    private ParameterInstanceFrac32 pSpread() { return findFracParam("spread"); }
    private ParameterInstanceFrac32 pDecay()  { return findFracParam("decay"); }
    private ParameterInstanceFrac32 pDamp()   { return findFracParam("damp"); }
    private ParameterInstanceFrac32 pExcite() { return findFracParam("excite"); }
    private int getChordIndex() {
        for (ParameterInstanceInt32 p : getAllIntParams()) {
            String n = p.getName() != null ? p.getName().toLowerCase() : "";
            if (n.equals("chord") || n.contains("chord")) {
                Integer v = p.getValue();
                return v != null ? Math.max(0, Math.min(3, v)) : 0;
            }
        }
        return 0;
    }

    private void updateFromMouse(int mx, int my) {
        double nx = Math.max(0.0, Math.min(1.0, (mx - 6.0) / Math.max(10.0, getWidth() - 12.0)));
        double ny = Math.max(0.0, Math.min(1.0, 1.0 - (my - 6.0) / Math.max(10.0, getHeight() - 12.0)));
        setNorm(pSpread(), nx);
        setNorm(pDecay(), ny);
        repaint();
    }

    @Override
    public boolean tick(double dtSeconds) {
        double excite = getNorm(pExcite(), 0.0);
        if (excite < 0.01) {
            return false;
        }
        shimmer += dtSeconds * (3.0 + excite * 6.0);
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
        double spread = getNorm(pSpread(), 0.5);
        double decay = getNorm(pDecay(), 0.6);
        double damp = getNorm(pDamp(), 0.3);
        double excite = getNorm(pExcite(), 0.0);
        int chord = getChordIndex();

        float botY = y + h - 4f;
        float maxBarH = h - 16f;
        g2.setStroke(STROKE_GRID);
        g2.setColor(withAlpha(theme.getGraphGridColor(), 140));
        g2.draw(new Line2D.Float(x, botY, x + w, botY));

        double maxRatio = 6.2;
        for (int r = 0; r < 6; r++) {
            double ratio = 1.0 + (CHORD_RATIOS[chord][r] - 1.0) * spread;
            double logX = Math.log(ratio) / Math.log(maxRatio);
            float bx = x + 10f + (float) (logX * (w - 22f));
            double hfDamp = Math.pow(1.0 - damp * 0.72, r * 0.65);
            double pulse = (excite > 0.01) ? (0.88 + 0.12 * Math.sin(shimmer + r * 1.3)) : 1.0;
            float bh = (float) Math.max(4.0, (0.22 + decay * 0.78) * hfDamp * pulse * maxBarH);
            Color rc = RES_COLORS[r % RES_COLORS.length];
            g2.setColor(withAlpha(rc, 210));
            g2.fill(new RoundRectangle2D.Float(bx - 3.0f, botY - bh, 6.0f, bh, 2.5f, 2.5f));
        }

        g2.setFont(FONT_TINY);
        g2.setColor(withAlpha(theme.Object_Default_Foreground, 175));
        g2.drawString("RESON · " + CHORD_NAMES[chord], x + 4f, y + 8.5f);
    }
}
