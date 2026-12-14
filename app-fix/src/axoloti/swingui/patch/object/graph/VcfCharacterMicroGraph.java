package axoloti.swingui.patch.object.graph;

import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.patch.object.parameter.ParameterInstanceInt32;
import axoloti.preferences.Theme;
import axoloti.utils.Constants;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.List;

/**
 * Interactive logarithmic frequency-response curve for aksofix/filter/vcf_character.
 * Adapts slope, color and resonance shape to Character (Moog 24dB, Korg MS-20,
 * Oberheim SEM, Acid 18dB) and Mode (LP, BP, HP, Notch), with draggable Cutoff x Reso.
 */
public final class VcfCharacterMicroGraph extends MicroGraphPanel {

    private static final String[] CHAR_NAMES = {"MOOG", "KORG", "SEM", "ACID"};
    private static final String[] MODE_NAMES = {"LP", "BP", "HP", "NOTCH"};
    private static final Color[] CHAR_COLORS = {
        new Color(0xD9, 0x4E, 0x4E), // Moog coral-red
        new Color(0xD9, 0x8A, 0x2B), // Korg screaming amber
        new Color(0x3B, 0x82, 0xD6), // SEM steel-blue
        new Color(0x3A, 0xA6, 0x6E)  // Acid sage-green
    };

    private boolean dragging = false;

    public VcfCharacterMicroGraph(IAxoObjectInstance obj) {
        super(obj, 154, 58);
        setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        setToolTipText("Drag node to control Cutoff (X) and Resonance (Y)");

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
    }

    private ParameterInstanceFrac32 pPitch()    { return findFracParam("pitch", "freq", "cutoff"); }
    private ParameterInstanceFrac32 pReso()     { return findFracParam("reso", "q", "res"); }
    private ParameterInstanceFrac32 pDrive()    { return findFracParam("drive", "sat"); }
    private ParameterInstanceFrac32 pEnvAmt()   { return findFracParam("env_amt", "env", "mod"); }
    private ParameterInstanceFrac32 pKeytrack() { return findFracParam("keytrack", "key", "kt"); }

    private int getIntByName(String kw, int fallback) {
        List<ParameterInstanceInt32> ints = getAllIntParams();
        for (ParameterInstanceInt32 p : ints) {
            String n = p.getName() != null ? p.getName().toLowerCase() : "";
            if (n.equals(kw) || n.contains(kw)) {
                Integer v = p.getValue();
                return v != null ? v : fallback;
            }
        }
        return fallback;
    }

    private void updateFromMouse(int mx, int my) {
        float w = Math.max(10f, getWidth() - 10f);
        float h = Math.max(10f, getHeight() - 6f);
        setNorm(pPitch(), (mx - 5.0) / w);
        setNorm(pReso(), 1.0 - (my - 3.0) / h);
        repaint();
    }

    @Override
    protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
        ParameterInstanceFrac32 pitchP = pPitch();
        ParameterInstanceFrac32 resoP = pReso();
        double fcNorm = getNorm(pitchP, 0.5);
        double reso = getNorm(resoP, 0.35);
        double drive = getNorm(pDrive(), 0.15);
        double envSigned = (getNorm(pEnvAmt(), 0.5) - 0.5) * 2.0; // -1..+1
        double keytrack = getNorm(pKeytrack(), 0.0);
        int ch = Math.max(0, Math.min(3, getIntByName("character", 0)));
        int mode = Math.max(0, Math.min(3, getIntByName("mode", 0)));

        // Subtle logarithmic frequency grid
        g2.setStroke(STROKE_GRID);
        g2.setColor(theme.getGraphGridColor());
        for (double gf : new double[]{0.2, 0.4, 0.6, 0.8}) {
            float gx = x + (float) (gf * w);
            g2.draw(new Line2D.Float(gx, y, gx, y + h));
        }
        float zeroDbY = y + h * 0.48f;
        g2.setColor(theme.getGraphAxisColor());
        g2.draw(new Line2D.Float(x, zeroDbY, x + w, zeroDbY));

        double[] rangeHz = paramFreqRangeHz(pitchP, 8.1758, 13289.75);
        double minHz = rangeHz[0];
        double maxHz = rangeHz[1];
        boolean linearFreq = isLinearFreqParam(pitchP);
        double fc = paramToFreqHz(pitchP, 329.6276);
        // Character-specific slope & Q sharpness
        double slopePow = (ch == 0) ? 2.0 : (ch == 3 ? 1.5 : 1.0); // 24dB / 18dB / 12dB
        double qMax = (ch == 1) ? 14.0 : (ch == 3 ? 11.0 : 9.5);
        double q = paramToFilterQ(resoP, 0.55 + reso * reso * qMax);
        double qCurve = Math.max(0.5, Math.min(16.0, q));

        Color accent = CHAR_COLORS[ch];
        Path2D.Float path = new Path2D.Float();
        Path2D.Float fill = new Path2D.Float();
        int steps = Math.max(72, (int) w);
        fill.moveTo(x, y + h);
        float nodeX = x + (float) (fcNorm * w);
        float nodeY = zeroDbY;

        for (int i = 0; i <= steps; i++) {
            double u = (double) i / steps;
            double f = linearFreq
                    ? (minHz + (maxHz - minHz) * u)
                    : (minHz * Math.pow(maxHz / minHz, u));
            double r = f / Math.max(1e-3, fc);
            double r2 = r * r;
            double denom = Math.sqrt((1.0 - r2) * (1.0 - r2) + (r / qCurve) * (r / qCurve));
            double mag2;
            if (mode == 0) { // LP
                mag2 = 1.0 / Math.max(1e-4, denom);
            } else if (mode == 1) { // BP
                mag2 = (r / qCurve) / Math.max(1e-4, denom);
            } else if (mode == 2) { // HP
                mag2 = r2 / Math.max(1e-4, denom);
            } else { // Notch
                mag2 = Math.abs(1.0 - r2) / Math.max(1e-4, denom);
            }
            // Apply steeper 18dB / 24dB rolloff in stopband while keeping resonant peak musical
            double mag = (mag2 < 1.0 && slopePow > 1.0)
                    ? Math.pow(mag2, slopePow)
                    : mag2;
            double db = 20.0 * Math.log10(Math.max(1e-3, mag));
            double normY = (18.0 - Math.max(-32.0, Math.min(18.0, db))) / 50.0;
            float px = x + (float) (u * w);
            float py = y + 3f + (float) (normY * (h - 5f));
            if (i == 0) { path.moveTo(px, py); } else { path.lineTo(px, py); }
            fill.lineTo(px, py);
            if (Math.abs(u - fcNorm) < (1.0 / steps)) {
                nodeY = py;
            }
        }
        fill.lineTo(x + w, y + h);
        fill.closePath();

        // Warmth fill intensifies slightly with drive + soft saturation aura on curve
        int fillAlpha = (int) (24 + drive * 40);
        g2.setColor(withAlpha(accent, fillAlpha));
        g2.fill(fill);

        if (drive > 0.05) {
            g2.setStroke(new java.awt.BasicStroke((float) (2.4 + drive * 3.8),
                    java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g2.setColor(withAlpha(accent, (int) (22 + drive * 55)));
            g2.draw(path);
        }

        // Env mod sweep indicator: dashed ghost marker showing sweep direction & range
        if (Math.abs(envSigned) > 0.04) {
            double sweepNorm = Math.max(0.03, Math.min(0.97, fcNorm + envSigned * 0.36));
            float sweepX = x + (float) (sweepNorm * w);
            g2.setStroke(STROKE_DASHED);
            g2.setColor(withAlpha(accent, 130));
            g2.draw(new Line2D.Float(nodeX, nodeY, sweepX, nodeY));
            g2.draw(new Line2D.Float(sweepX, y + 6f, sweepX, y + h - 4f));
        }

        g2.setStroke(STROKE_CURVE);
        g2.setColor(accent);
        g2.draw(path);

        // Keytrack ring arc around cutoff node
        if (keytrack > 0.03) {
            g2.setStroke(STROKE_CURVE_THIN);
            g2.setColor(withAlpha(theme.Component_Illuminated, 175));
            g2.draw(new java.awt.geom.Arc2D.Float(
                    nodeX - 5.8f, nodeY - 5.8f, 11.6f, 11.6f, 90f, (float) (-keytrack * 360.0),
                    java.awt.geom.Arc2D.OPEN));
        }

        // Draggable Cutoff x Reso control point
        g2.setColor(withAlpha(accent, 48));
        g2.fill(new Ellipse2D.Float(nodeX - 5.0f, nodeY - 5.0f, 10f, 10f));
        g2.setColor(theme.Object_Default_Background);
        g2.fill(new Ellipse2D.Float(nodeX - 3f, nodeY - 3f, 6f, 6f));
        g2.setStroke(STROKE_CURVE);
        g2.setColor(accent);
        g2.draw(new Ellipse2D.Float(nodeX - 3f, nodeY - 3f, 6f, 6f));

        // Top-left character+mode badge & top-right frequency/reso readout aligned with controls
        g2.setFont(Constants.FONT_MONO.deriveFont(7.5f));
        FontMetrics fm = g2.getFontMetrics();
        String leftLbl = CHAR_NAMES[ch] + " · " + MODE_NAMES[mode];
        g2.setColor(accent);
        g2.drawString(leftLbl, x + 4f, y + fm.getAscent() + 1f);

        String pitchStr = formatParamControlValue(pitchP);
        if (pitchStr == null) {
            pitchStr = fc >= 1000.0 ? String.format("%.2f kHz", fc / 1000.0) : String.format("%.1f Hz", fc);
        }
        String rightLbl = pitchStr;
        if (resoP != null) {
            String resoStr = formatParamControlValue(resoP);
            if (resoStr != null) {
                String resoPart = hasFilterQConversion(resoP) ? resoStr : ("R " + resoStr);
                String combined = pitchStr + " · " + resoPart;
                if (fm.stringWidth(leftLbl) + fm.stringWidth(combined) + 12f <= w) {
                    rightLbl = combined;
                }
            }
        }
        g2.setColor(theme.getMutedTextColor());
        g2.drawString(rightLbl, x + w - fm.stringWidth(rightLbl) - 3f, y + fm.getAscent() + 1f);
    }
}
