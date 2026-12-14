package axoloti.swingui.patch.object.graph;

import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.preferences.Theme;
import axoloti.swingui.animation.UiAnimator;
import axoloti.utils.Constants;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;

/**
 * Interactive 5-stage morphing waveform visualizer (SIN -> TRI -> SAW -> SQR -> NSE)
 * for aksofix/osc/morph_osc and aksofix/lfo/morph_lfo.
 *
 * - Drag horizontally on the graph to scrub morph smoothly.
 * - Previews FM phase-warping and Ring amplitude-modulation depth live.
 * - Animates phase playhead at 60 fps for LFO (and live noise texture when morph > 0.75).
 */
public final class MorphWaveMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private static final String[] STAGE_LABELS = {"SIN", "TRI", "SAW", "SQR", "NSE"};
    private static final double LFO_CYCLES = 1.5;
    private final boolean isLfo;
    private double phase = 0.0;
    private double noiseClock = 0.0;
    private boolean dragging = false;

    public MorphWaveMicroGraph(IAxoObjectInstance obj, boolean isLfo) {
        super(obj, 146, 50);
        this.isLfo = isLfo;
        setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
        setToolTipText("Drag horizontally to morph: SIN · TRI · SAW · SQR · NSE");

        MouseAdapter ma = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1) {
                    dragging = true;
                    updateMorphFromX(e.getX());
                    e.consume();
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragging) {
                    updateMorphFromX(e.getX());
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

    private ParameterInstanceFrac32 pMorph() { return findFracParam("morph"); }
    private ParameterInstanceFrac32 pPitch() { return findFracParam("pitch", "freq", "rate"); }
    private ParameterInstanceFrac32 pFm()    { return findFracParam("fm_amt", "fm"); }
    private ParameterInstanceFrac32 pRing()  { return findFracParam("ring_amt", "ring"); }

    private void updateMorphFromX(int mx) {
        float w = Math.max(10f, getWidth() - 10f);
        double norm = Math.max(0.0, Math.min(1.0, (mx - 5.0) / w));
        setNorm(pMorph(), norm);
        repaint();
    }

    @Override
    public boolean tick(double dtSeconds) {
        double morph = getNorm(pMorph(), 0.0);
        boolean animateNoise = morph > 0.75;
        if (!isLfo && !animateNoise) {
            return false;
        }
        if (isLfo) {
            double hz = paramToFreqHz(pPitch(), 1.0);
            phase = (phase + dtSeconds * Math.min(hz, 24.0) / LFO_CYCLES) % 1.0;
        }
        if (animateNoise) {
            noiseClock += dtSeconds * 16.0;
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

    private double evalWave(double p, double morph, double fmAmt, double ringAmt, double seed) {
        double u = p - Math.floor(p);
        if (fmAmt > 0.01) {
            u = u + Math.sin(u * Math.PI * 6.0) * fmAmt * 0.22;
            u = u - Math.floor(u);
        }
        double seg = morph * 4.0;
        double wSin = Math.sin(u * Math.PI * 2.0);
        double wTri = (u < 0.25) ? (4.0 * u) : ((u < 0.75) ? (2.0 - 4.0 * u) : (4.0 * u - 4.0));
        double out;
        if (seg < 1.0) {
            out = wSin + (wTri - wSin) * seg;
        } else if (seg < 2.0) {
            double wSaw = 2.0 * u - 1.0;
            out = wTri + (wSaw - wTri) * (seg - 1.0);
        } else if (seg < 3.0) {
            double wSaw = 2.0 * u - 1.0;
            double wSqr = (u < 0.5) ? 1.0 : -1.0;
            out = wSaw + (wSqr - wSaw) * (seg - 2.0);
        } else {
            double wSqr = (u < 0.5) ? 1.0 : -1.0;
            double n = Math.sin(seed * 19.3 + noiseClock * 2.1) * 0.55
                    + Math.cos(seed * 47.7 - noiseClock * 3.3) * 0.45;
            out = wSqr + (n - wSqr) * (seg - 3.0);
        }
        if (ringAmt > 0.01) {
            double ringCarrier = Math.sin(p * Math.PI * 10.0);
            out = out * (1.0 - ringAmt * 0.75) + (out * ringCarrier) * (ringAmt * 0.75);
        }
        return Math.max(-1.05, Math.min(1.05, out));
    }

    @Override
    protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
        ParameterInstanceFrac32 pitchP = pPitch();
        double pitchNorm = getNorm(pitchP, 0.5);
        double morph = getNorm(pMorph(), 0.0);
        double fmAmt = getNorm(pFm(), 0.0);
        double ringAmt = getNorm(pRing(), 0.0);
        double cycles = isLfo ? LFO_CYCLES : (1.0 + pitchNorm * 3.0);

        float footerH = 11f;
        float plotH = Math.max(16f, h - footerH);
        float midY = y + plotH * 0.5f;
        float amp = plotH * 0.38f;

        // Hairline center axis + 5 stage vertical guides
        g2.setStroke(STROKE_GRID);
        g2.setColor(theme.getGraphGridColor());
        for (int i = 1; i < 4; i++) {
            float gx = x + (w * i) / 4f;
            g2.draw(new Line2D.Float(gx, y, gx, y + plotH));
        }
        g2.setColor(theme.getGraphAxisColor());
        g2.draw(new Line2D.Float(x + 2, midY, x + w - 2, midY));

        Color baseAccent = isLfo ? theme.Cable_Frac32 : theme.Component_Primary;
        // Tint shifts subtly with FM / Ring energy
        Color accent = fmAmt > 0.05
                ? blend(baseAccent, theme.Cable_Frac32Buffer, fmAmt * 0.65)
                : (ringAmt > 0.05 ? blend(baseAccent, theme.Cable_Bool32, ringAmt * 0.55) : baseAccent);

        // Secondary FM harmonic ghost curve when fm_amt > 0
        if (fmAmt > 0.04) {
            Path2D.Float fmGhost = new Path2D.Float();
            int gSteps = Math.max(64, (int) w);
            for (int i = 0; i <= gSteps; i++) {
                double t = (double) i / gSteps;
                float px = x + (float) (t * w);
                double val = evalWave(t * cycles + 0.08 * fmAmt, morph, fmAmt * 1.4, 0.0, i * 0.37);
                float py = midY - (float) (val * amp * 0.85f);
                if (i == 0) { fmGhost.moveTo(px, py); } else { fmGhost.lineTo(px, py); }
            }
            g2.setStroke(STROKE_CURVE_THIN);
            g2.setColor(withAlpha(theme.Cable_Frac32Buffer, (int) (45 + fmAmt * 95)));
            g2.draw(fmGhost);
        }

        // Ring / AM modulation dashed envelope outline when ring_amt > 0
        if (ringAmt > 0.04) {
            Path2D.Float envTop = new Path2D.Float();
            Path2D.Float envBot = new Path2D.Float();
            int rSteps = 48;
            for (int i = 0; i <= rSteps; i++) {
                double t = (double) i / rSteps;
                float px = x + (float) (t * w);
                double env = 1.0 - ringAmt * 0.55 * (0.5 - 0.5 * Math.cos(t * Math.PI * 6.0));
                float pyT = midY - (float) (env * amp);
                float pyB = midY + (float) (env * amp);
                if (i == 0) {
                    envTop.moveTo(px, pyT);
                    envBot.moveTo(px, pyB);
                } else {
                    envTop.lineTo(px, pyT);
                    envBot.lineTo(px, pyB);
                }
            }
            g2.setStroke(STROKE_DASHED);
            g2.setColor(withAlpha(theme.Cable_Bool32, (int) (60 + ringAmt * 120)));
            g2.draw(envTop);
            g2.draw(envBot);
        }

        Path2D.Float trace = new Path2D.Float();
        Path2D.Float fill = new Path2D.Float();
        int steps = Math.max(72, (int) w);

        fill.moveTo(x, midY);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            float px = x + (float) (t * w);
            double val = evalWave(t * cycles, morph, fmAmt, ringAmt, i * 0.37);
            float py = midY - (float) (val * amp);
            if (i == 0) { trace.moveTo(px, py); } else { trace.lineTo(px, py); }
            fill.lineTo(px, py);
        }
        fill.lineTo(x + w, midY);
        fill.closePath();

        g2.setColor(withAlpha(isLfo ? theme.Cable_Frac32 : theme.Cable_Frac32Buffer, 28));
        g2.fill(fill);
        g2.setStroke(STROKE_CURVE);
        g2.setColor(accent);
        g2.draw(trace);

        // Animated phase dot for LFO
        if (isLfo) {
            float dotX = x + (float) (phase * w);
            double dotVal = evalWave(phase * cycles, morph, fmAmt, ringAmt, phase * 40.0);
            float dotY = midY - (float) (dotVal * amp);
            g2.setColor(withAlpha(accent, 55));
            g2.fill(new Ellipse2D.Float(dotX - 4.5f, dotY - 4.5f, 9f, 9f));
            g2.setColor(accent);
            g2.fill(new Ellipse2D.Float(dotX - 2.3f, dotY - 2.3f, 4.6f, 4.6f));
        }

        // Top-right pitch / rate readout aligned with the control's active unit
        String pitchLbl = formatParamControlValue(pitchP);
        if (pitchLbl != null) {
            g2.setFont(Constants.FONT_MONO.deriveFont(7.5f));
            FontMetrics pfm = g2.getFontMetrics();
            g2.setColor(theme.getMutedTextColor());
            g2.drawString(pitchLbl, x + w - pfm.stringWidth(pitchLbl) - 3f, y + pfm.getAscent() + 1f);
        }

        // Morph position indicator bar + 5 stage labels (SIN TRI SAW SQR NSE)
        float fy = y + plotH;
        g2.setColor(theme.getGraphGridColor());
        g2.draw(new Line2D.Float(x, fy, x + w, fy));

        float indicatorX = x + 3f + (float) (morph * (w - 6f));
        g2.setColor(theme.Component_Illuminated);
        g2.fill(new Ellipse2D.Float(indicatorX - 2f, fy - 2f, 4f, 4f));

        g2.setFont(Constants.FONT_MONO.deriveFont(7.5f));
        FontMetrics fm = g2.getFontMetrics();
        int nearest = (int) Math.round(morph * 4.0);
        for (int i = 0; i < STAGE_LABELS.length; i++) {
            String lbl = STAGE_LABELS[i];
            int lw = fm.stringWidth(lbl);
            float lx;
            if (i == 0) {
                lx = x + 2f;
            } else if (i == 4) {
                lx = x + w - lw - 2f;
            } else {
                lx = x + (w * i) / 4f - lw * 0.5f;
            }
            g2.setColor(i == nearest ? theme.Component_Illuminated : theme.getMutedTextColor());
            g2.drawString(lbl, lx, y + h - 2f);
        }
    }
}
