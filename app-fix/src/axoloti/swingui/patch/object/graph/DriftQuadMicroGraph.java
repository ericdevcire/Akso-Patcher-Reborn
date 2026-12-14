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
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.Random;

/**
 * Live 4-channel scrolling trace visualizer for REBORN/lfo/drift_quad.
 * Drag horizontally to adjust ease curve, vertically to adjust modulation amplitude.
 */
public final class DriftQuadMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private static final int N_CH = 4;
    private static final int HIST_LEN = 72;
    private static final Color[] CH_COLORS = {
        new Color(0x3B, 0x82, 0xD6),
        new Color(0xD9, 0x4E, 0x4E),
        new Color(0x3A, 0xA6, 0x6E),
        new Color(0xD9, 0xA1, 0x36)
    };

    private final double[] phase = new double[N_CH];
    private final double[] startVal = new double[N_CH];
    private final double[] targetVal = new double[N_CH];
    private final double[] stepMul = { 1, 1, 1, 1 };
    private final double[][] history = new double[N_CH][HIST_LEN];
    private final Random rng = new Random(0x2468ACE1L);
    private int histHead = 0;
    private double sampleAccum = 0.0;
    private boolean dragging = false;

    public DriftQuadMicroGraph(IAxoObjectInstance obj) {
        super(obj, 160, 60);
        setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        setToolTipText("Drag X: ease curve · Drag Y: amplitude");

        for (int c = 0; c < N_CH; c++) {
            phase[c] = c * 0.25;
            startVal[c] = rng.nextDouble() * 2.0 - 1.0;
            targetVal[c] = rng.nextDouble() * 2.0 - 1.0;
        }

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

    private ParameterInstanceFrac32 pFreq()   { return findFracParam("freq"); }
    private ParameterInstanceFrac32 pAmp()    { return findFracParam("amp"); }
    private ParameterInstanceFrac32 pEase()   { return findFracParam("ease"); }
    private ParameterInstanceFrac32 pSlant()  { return findFracParam("slant"); }
    private ParameterInstanceFrac32 pJitter() { return findFracParam("jitter"); }

    private void updateFromMouse(int mx, int my) {
        double nx = Math.max(0.0, Math.min(1.0, (mx - 6.0) / Math.max(10.0, getWidth() - 12.0)));
        double ny = Math.max(0.0, Math.min(1.0, 1.0 - (my - 6.0) / Math.max(10.0, getHeight() - 12.0)));
        setNorm(pEase(), nx);
        setNorm(pAmp(), ny);
        repaint();
    }

    private static double shapeEase(double t, double ease) {
        if (t <= 0.0) return 0.0;
        if (t >= 1.0) return 1.0;
        double smooth = 0.5 * (1.0 - Math.cos(Math.PI * t));
        if (ease >= 0.0) {
            double stepped = (t < 0.02) ? 0.0 : 1.0;
            return smooth + (stepped - smooth) * ease;
        } else {
            double amt = -ease;
            double late = Math.pow(t, 1.0 + amt * 7.0);
            return smooth + (late - smooth) * amt;
        }
    }

    @Override
    public boolean tick(double dtSeconds) {
        double hz = Math.min(12.0, paramToFreqHz(pFreq(), 1.2));
        double amp = getNorm(pAmp(), 0.7);
        double ease = getNorm(pEase(), 0.5) * 2.0 - 1.0;
        double slant = getNorm(pSlant(), 0.5) * 2.0 - 1.0;
        double jitter = getNorm(pJitter(), 0.15);

        sampleAccum += dtSeconds * 30.0;
        int steps = Math.min(4, (int) sampleAccum);
        if (steps <= 0) return false;
        sampleAccum -= steps;

        for (int s = 0; s < steps; s++) {
            double dt = 1.0 / 30.0;
            for (int c = 0; c < N_CH; c++) {
                boolean rising = targetVal[c] >= startVal[c];
                double slantMul = Math.pow(2.0, (rising ? slant : -slant) * 1.5);
                phase[c] += dt * hz * stepMul[c] * slantMul;
                if (phase[c] >= 1.0) {
                    phase[c] -= Math.floor(phase[c]);
                    startVal[c] = targetVal[c];
                    targetVal[c] = rng.nextDouble() * 2.0 - 1.0;
                    stepMul[c] = Math.pow(2.0, (rng.nextDouble() * 2.0 - 1.0) * jitter * 0.75);
                }
                double u = shapeEase(phase[c], ease);
                history[c][histHead] = (startVal[c] + (targetVal[c] - startVal[c]) * u) * amp;
            }
            histHead = (histHead + 1) % HIST_LEN;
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
        float midY = y + h * 0.52f;
        g2.setStroke(STROKE_GRID);
        g2.setColor(withAlpha(theme.getGraphGridColor(), 140));
        g2.draw(new Line2D.Float(x, midY, x + w, midY));

        g2.setStroke(STROKE_CURVE_THIN);
        for (int c = 0; c < N_CH; c++) {
            Path2D.Float path = new Path2D.Float();
            for (int i = 0; i < HIST_LEN; i++) {
                int idx = (histHead + i) % HIST_LEN;
                float px = x + (float) i / (HIST_LEN - 1) * w;
                float py = midY - (float) (history[c][idx] * (h * 0.40));
                if (i == 0) path.moveTo(px, py);
                else path.lineTo(px, py);
            }
            g2.setColor(withAlpha(CH_COLORS[c], 210));
            g2.draw(path);
        }

        g2.setFont(FONT_TINY);
        g2.setColor(withAlpha(theme.Object_Default_Foreground, 175));
        g2.drawString("QUAD DRIFT", x + 4f, y + 8.5f);
    }
}
