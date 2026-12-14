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

/**
 * Interactive voice-constellation and composite-waveform visualizer for REBORN/osc/osc_hybrid.
 * Drag horizontally to adjust stereo spread, vertically to adjust voice detune dispersion.
 */
public final class OscHybridMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private static final Color[] VOICE_COLORS = {
        new Color(0x3B, 0x82, 0xD6),
        new Color(0x3A, 0xA6, 0x6E),
        new Color(0xD9, 0xA1, 0x36),
        new Color(0xD9, 0x4E, 0x4E),
        new Color(0x8E, 0x5E, 0xC4),
        new Color(0x2F, 0x9E, 0xA8),
        new Color(0xC9, 0x67, 0x8B),
        new Color(0x6E, 0x7A, 0x8E)
    };

    private double animTime = 0.0;
    private boolean dragging = false;

    public OscHybridMicroGraph(IAxoObjectInstance obj) {
        super(obj, 168, 66);
        setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        setToolTipText("Drag X: stereo spread · Drag Y: pitch detune");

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
    private ParameterInstanceFrac32 pDetune() { return findFracParam("detune"); }
    private ParameterInstanceFrac32 pSin()    { return findFracParam("sin_lvl"); }
    private ParameterInstanceFrac32 pTri()    { return findFracParam("tri_lvl"); }
    private ParameterInstanceFrac32 pRect()   { return findFracParam("rect_lvl"); }
    private ParameterInstanceFrac32 pNoise()  { return findFracParam("noise_lvl"); }
    private ParameterInstanceFrac32 pTimbre() { return findFracParam("timbre"); }
    private ParameterInstanceFrac32 pFollow() { return findFracParam("follow"); }

    private void updateFromMouse(int mx, int my) {
        double nx = Math.max(0.0, Math.min(1.0, (mx - 6.0) / Math.max(10.0, getWidth() - 12.0)));
        double ny = Math.max(0.0, Math.min(1.0, 1.0 - (my - 6.0) / Math.max(10.0, getHeight() - 12.0)));
        setNorm(pSpread(), nx);
        setNorm(pDetune(), ny);
        repaint();
    }

    @Override
    public boolean tick(double dtSeconds) {
        animTime += dtSeconds * 2.2;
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
        double detune = getNorm(pDetune(), 0.25);
        double sinL = getNorm(pSin(), 0.7);
        double triL = getNorm(pTri(), 0.0);
        double rectL = getNorm(pRect(), 0.0);
        double noiseL = getNorm(pNoise(), 0.0);
        double timbre = getNorm(pTimbre(), 0.2);
        double follow = getNorm(pFollow(), 0.5) * 2.0 - 1.0;

        float midY = y + h * 0.5f;
        float midX = x + w * 0.5f;

        // Subtle crosshair grid
        g2.setStroke(STROKE_GRID);
        g2.setColor(withAlpha(theme.getGraphGridColor(), 140));
        g2.draw(new Line2D.Float(x, midY, x + w, midY));
        g2.draw(new Line2D.Float(midX, y, midX, y + h));

        // Composite waveform trace in background
        double totalL = Math.max(0.001, sinL + triL + rectL + noiseL);
        double triSlope = 0.05 + 0.45 * (1.0 - timbre);
        double rectPw = 0.5 - 0.46 * timbre;
        double pmDepth = timbre * 0.35;

        Path2D.Float wave = new Path2D.Float();
        int steps = Math.max(40, (int) w);
        for (int i = 0; i <= steps; i++) {
            double u = (double) i / steps;
            double p = (u * 2.0 + animTime * 0.12) % 1.0;
            double s = 0.0;
            if (sinL > 0.001) {
                double pm = p + pmDepth * Math.sin(p * Math.PI * 2.0);
                s += sinL * Math.sin(pm * Math.PI * 2.0);
            }
            if (triL > 0.001) {
                double wt = (p < triSlope)
                        ? (-1.0 + 2.0 * (p / triSlope))
                        : (1.0 - 2.0 * ((p - triSlope) / (1.0 - triSlope)));
                s += triL * wt;
            }
            if (rectL > 0.001) {
                s += rectL * ((p < rectPw) ? 1.0 : -1.0);
            }
            if (noiseL > 0.001) {
                double n = Math.sin(i * 12.9898 + animTime * 19.0) * 43758.5453;
                s += noiseL * ((n - Math.floor(n)) * 2.0 - 1.0) * 0.65;
            }
            s = Math.max(-1.0, Math.min(1.0, s / Math.max(1.0, totalL)));
            float px = x + (float) (u * w);
            float py = midY - (float) (s * (h * 0.34));
            if (i == 0) wave.moveTo(px, py);
            else wave.lineTo(px, py);
        }
        g2.setStroke(STROKE_CURVE);
        g2.setColor(withAlpha(theme.Component_Primary, 170));
        g2.draw(wave);

        // Voice constellation dots (6 representative voices)
        int nDots = 6;
        for (int v = 0; v < nDots; v++) {
            double frac = (double) v / (nDots - 1) * 2.0 - 1.0;
            double vx = midX + frac * spread * (w * 0.42);
            double bob = Math.sin(animTime * (1.2 + v * 0.35) + v) * 2.0;
            double vy = midY - frac * detune * (h * 0.34) + bob;
            Color vc = VOICE_COLORS[v % VOICE_COLORS.length];
            g2.setColor(withAlpha(vc, 70));
            g2.fill(new Ellipse2D.Double(vx - 5.5, vy - 5.5, 11, 11));
            g2.setColor(vc);
            g2.fill(new Ellipse2D.Double(vx - 2.7, vy - 2.7, 5.4, 5.4));
        }

        // Top badges (layer weights & Duck/Follow state)
        g2.setFont(FONT_TINY);
        g2.setColor(withAlpha(theme.Object_Default_Foreground, 175));
        String mode = (follow > 0.06) ? "FOLLOW" : ((follow < -0.06) ? "DUCK" : "FREE");
        g2.drawString("HYBRID · " + mode, x + 4f, y + 8.5f);
    }
}
