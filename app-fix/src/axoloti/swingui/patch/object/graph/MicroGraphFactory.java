package axoloti.swingui.patch.object.graph;

import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.patch.object.parameter.ParameterInstanceInt32;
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
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.List;

/**
 * Factory for compact, GRM-Atelier-inspired interactive micro-graphs tailored
 * to Akso's factory object library. Runs 100% on the host JVM (0% Core DSP).
 */
public final class MicroGraphFactory {

    private MicroGraphFactory() {
    }

    public static boolean autoExpandByDefault(IAxoObjectInstance obj) {
        if (obj == null || obj.getTypeName() == null) {
            return false;
        }
        String t = obj.getTypeName().toLowerCase();
        return t.contains("granular") || t.contains("osc_morph") || t.contains("lfo_morph")
                || t.contains("vcf_character") || t.contains("automation")
                || t.contains("osc_hybrid") || t.contains("tape_heads")
                || t.contains("drift_quad") || t.contains("adsr_chance")
                || t.contains("osc_reson");
    }

    public static boolean supports(IAxoObjectInstance obj) {
        if (obj == null || obj.getTypeName() == null) {
            return false;
        }
        String t = obj.getTypeName().toLowerCase();
        // Retractable playable MIDI keyboard on midi/in/keyb* nodes & host automation
        if (t.startsWith("midi/in/keyb") || t.contains("automation")) {
            return true;
        }
        // Pure utility / I/O / matrix categories stay compact without a graph chevron
        if (t.startsWith("math/")
                || t.startsWith("logic/")
                || t.startsWith("const/")
                || t.startsWith("conv/")
                || t.startsWith("gpio/")
                || t.startsWith("midi/")
                || t.startsWith("patch/")
                || t.startsWith("disp/")
                || t.startsWith("sel/")
                || t.startsWith("ctrl/")
                || t.startsWith("audio/")
                || t.startsWith("mux/")
                || t.startsWith("demux/")
                || t.startsWith("string/")
                || t.startsWith("trs-config/")
                || t.startsWith("usb/")
                || t.startsWith("util/")) {
            return false;
        }
        if (t.contains("granular")
                || t.startsWith("lfo/") || t.contains("/lfo")
                || t.startsWith("filter/") || t.startsWith("kfilter/") || t.contains("/filter") || t.contains("/vcf") || t.contains("/eq")
                || t.startsWith("env/") || t.contains("/env") || t.contains("adsr")
                || t.startsWith("osc/") || t.contains("/osc")
                || t.startsWith("dist/") || t.startsWith("nam/") || t.contains("/dist")
                || t.startsWith("dyn/") || t.contains("/comp")
                || t.startsWith("spat/") || t.contains("/pan")
                || t.startsWith("delay/echo") || t.contains("/delay") || t.contains("/echo")
                || t.startsWith("reverb/") || t.contains("/reverb") || t.contains("/diffuser")
                || t.startsWith("fx/") || t.contains("/fx/")
                || t.startsWith("mix/") || t.contains("/mix")
                || t.startsWith("noise/") || t.startsWith("rand/")
                || t.contains("looper")) {
            return true;
        }
        if (t.startsWith("pulse/") && (t.contains("ahd") || t.contains("hd") || t.startsWith("pulse/d"))) {
            return true;
        }
        int fracCount = 0;
        if (obj.getParameterInstances() != null) {
            for (Object p : obj.getParameterInstances()) {
                if (p instanceof ParameterInstanceFrac32) {
                    fracCount++;
                }
            }
        }
        return fracCount >= 2;
    }

    public static MicroGraphPanel create(IAxoObjectInstance obj) {
        if (obj == null || obj.getTypeName() == null) {
            return null;
        }
        String t = obj.getTypeName().toLowerCase();
        if (t.contains("automation")) {
            return new AutomationMicroGraph(obj);
        }
        if (t.startsWith("midi/in/keyb")) {
            return new KeyboardMicroGraph(obj);
        }
        if (t.contains("granular") || t.startsWith("fx/clds/")) {
            return new GranularMicroGraph(obj);
        }
        if (t.contains("osc_hybrid")) {
            return new OscHybridMicroGraph(obj);
        }
        if (t.contains("tape_heads")) {
            return new TapeHeadsMicroGraph(obj);
        }
        if (t.contains("creative_looper")) {
            return new CreativeLooperMicroGraph(obj);
        }
        if (t.contains("drift_quad")) {
            return new DriftQuadMicroGraph(obj);
        }
        if (t.contains("adsr_chance")) {
            return new AdsrChanceMicroGraph(obj);
        }
        if (t.contains("osc_reson")) {
            return new OscResonMicroGraph(obj);
        }
        if (t.contains("osc_morph")) {
            return new MorphWaveMicroGraph(obj, false);
        }
        if (t.contains("vcf_character")) {
            return new VcfCharacterMicroGraph(obj);
        }
        if (t.contains("lfo_morph")) {
            return new MorphWaveMicroGraph(obj, true);
        }
        if (t.startsWith("lfo/") || t.contains("/lfo")) {
            return new LfoMicroGraph(obj, t);
        }
        if (t.startsWith("filter/eq") || t.contains("/eq")) {
            return new EqBandsMicroGraph(obj);
        }
        if (t.startsWith("filter/") || t.startsWith("kfilter/") || t.contains("/filter") || t.contains("/vcf")) {
            return new FilterMicroGraph(obj, t);
        }
        if (t.startsWith("env/") || t.startsWith("pulse/") || t.contains("/env") || t.contains("adsr")) {
            return new EnvMicroGraph(obj, t);
        }
        if (t.startsWith("osc/") || t.contains("/osc")) {
            return new OscMicroGraph(obj, t);
        }
        if (t.startsWith("dyn/") || t.contains("/comp")) {
            return new CompressorMicroGraph(obj);
        }
        if (t.startsWith("spat/") || t.contains("/pan")) {
            return new PanArcMicroGraph(obj);
        }
        if (t.startsWith("delay/echo") || t.startsWith("reverb/")
                || t.contains("/reverb") || t.contains("/diffuser") || t.contains("/echo")) {
            return new DelayReverbMicroGraph(obj, t);
        }
        if (t.startsWith("dist/") || t.startsWith("nam/") || t.contains("/dist")) {
            return new TransferCurveMicroGraph(obj, t);
        }
        if (t.startsWith("noise/") || t.startsWith("rand/")) {
            return new NoiseSpectrumMicroGraph(obj, t);
        }
        if (t.startsWith("mix/") || t.contains("/mix")) {
            return new MixBarsMicroGraph(obj);
        }
        return new XyPadMicroGraph(obj);
    }

    // ------------------------------------------------------------------ LFO
    private static final class LfoMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {
        private final String typeName;
        private double phase = 0.0;

        LfoMicroGraph(IAxoObjectInstance obj, String typeName) {
            super(obj, 118, 38);
            this.typeName = typeName;
            UiAnimator.register(this);
        }

        @Override
        public boolean tick(double dtSeconds) {
            ParameterInstanceFrac32 pitch = findFracParam("pitch", "freq", "rate");
            double hz = paramToFreqHz(pitch, 1.0);
            phase = (phase + dtSeconds * Math.min(hz, 24.0) / 1.5) % 1.0;
            return true;
        }

        @Override
        public Component getComponent() { return this; }

        @Override
        public void dispose() {
            UiAnimator.unregister(this);
            super.dispose();
        }

        private double evalWave(double p) {
            double u = p - Math.floor(p);
            if (typeName.contains("saw")) {
                return typeName.contains("down") ? (1.0 - 2.0 * u) : (2.0 * u - 1.0);
            }
            if (typeName.contains("square") || typeName.contains("pulse")) {
                return u < 0.5 ? 1.0 : -1.0;
            }
            if (typeName.contains("tri")) {
                return u < 0.25 ? 4.0 * u : (u < 0.75 ? 2.0 - 4.0 * u : 4.0 * u - 4.0);
            }
            return Math.sin(u * Math.PI * 2.0);
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            float midY = y + h * 0.5f;
            float amp = h * 0.36f;

            g2.setStroke(STROKE_GRID);
            g2.setColor(theme.getGraphAxisColor());
            g2.draw(new Line2D.Float(x + 2, midY, x + w - 2, midY));

            Color accent = theme.Cable_Frac32;
            Path2D.Float path = new Path2D.Float();
            Path2D.Float fill = new Path2D.Float();
            int steps = Math.max(48, (int) w);
            fill.moveTo(x, midY);
            for (int i = 0; i <= steps; i++) {
                double t = (double) i / steps;
                float px = x + (float) (t * w);
                float py = midY - (float) (evalWave(t * 1.5) * amp);
                if (i == 0) { path.moveTo(px, py); } else { path.lineTo(px, py); }
                fill.lineTo(px, py);
            }
            fill.lineTo(x + w, midY);
            fill.closePath();

            g2.setColor(withAlpha(accent, 34));
            g2.fill(fill);
            g2.setStroke(STROKE_CURVE);
            g2.setColor(accent);
            g2.draw(path);

            float dotX = x + (float) (phase * w);
            float dotY = midY - (float) (evalWave(phase * 1.5) * amp);
            g2.setColor(withAlpha(accent, 55));
            g2.fill(new Ellipse2D.Float(dotX - 4.5f, dotY - 4.5f, 9f, 9f));
            g2.setColor(accent);
            g2.fill(new Ellipse2D.Float(dotX - 2.3f, dotY - 2.3f, 4.6f, 4.6f));

            ParameterInstanceFrac32 pitch = findFracParam("pitch", "freq", "rate");
            String lbl = formatParamControlValue(pitch);
            if (lbl != null) {
                g2.setFont(Constants.FONT_MONO.deriveFont(7.5f));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(theme.getMutedTextColor());
                g2.drawString(lbl, x + w - fm.stringWidth(lbl) - 3f, y + fm.getAscent() + 1f);
            }
        }
    }

    // ---------------------------------------- MULTI-BAND EQ (filter/eq4, eq5hq)
    private static final class EqBandsMicroGraph extends MicroGraphPanel {
        private int activeBand = -1;

        EqBandsMicroGraph(IAxoObjectInstance obj) {
            super(obj, 148, 54);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    List<ParameterInstanceInt32> bands = getAllIntParams();
                    if (bands.isEmpty()) { return; }
                    float w = Math.max(10f, getWidth() - 10f);
                    double rel = Math.max(0.0, Math.min(0.999, (e.getX() - 5.0) / w));
                    activeBand = (int) (rel * bands.size());
                    updateBand(e.getY());
                    e.consume();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (activeBand >= 0) {
                        updateBand(e.getY());
                        e.consume();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    activeBand = -1;
                }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
        }

        private void updateBand(int my) {
            List<ParameterInstanceInt32> bands = getAllIntParams();
            if (activeBand < 0 || activeBand >= bands.size()) { return; }
            float h = Math.max(10f, getHeight() - 8f);
            double ny = 1.0 - (my - 4.0) / h;
            setIntNorm(bands.get(activeBand), ny);
            repaint();
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            List<ParameterInstanceInt32> bands = getAllIntParams();
            int n = bands.size();
            if (n == 0) { return; }

            float midY = y + h * 0.5f;
            g2.setStroke(STROKE_GRID);
            g2.setColor(theme.getGraphGridColor());
            for (int i = 0; i < n; i++) {
                float gx = x + (float) ((i + 0.5) / n * w);
                g2.draw(new Line2D.Float(gx, y, gx, y + h));
            }
            g2.setColor(theme.getGraphAxisColor());
            g2.draw(new Line2D.Float(x, midY, x + w, midY));

            double[] bandX = new double[n];
            double[] bandGain = new double[n];
            for (int i = 0; i < n; i++) {
                bandX[i] = (i + 0.5) / n;
                bandGain[i] = (getIntNorm(bands.get(i), 0.5) - 0.5) * 2.0; // -1 .. +1
            }

            Color accent = theme.Cable_Frac32Buffer;
            Path2D.Float curve = new Path2D.Float();
            Path2D.Float fill = new Path2D.Float();
            int steps = Math.max(72, (int) w);
            float amp = h * 0.42f;
            double sigma = 0.72 / n;
            fill.moveTo(x, midY);
            for (int s = 0; s <= steps; s++) {
                double u = (double) s / steps;
                double sum = 0.0;
                for (int i = 0; i < n; i++) {
                    double d = (u - bandX[i]) / sigma;
                    sum += bandGain[i] * Math.exp(-0.5 * d * d);
                }
                sum = Math.max(-1.05, Math.min(1.05, sum));
                float px = x + (float) (u * w);
                float py = midY - (float) (sum * amp);
                if (s == 0) { curve.moveTo(px, py); } else { curve.lineTo(px, py); }
                fill.lineTo(px, py);
            }
            fill.lineTo(x + w, midY);
            fill.closePath();

            g2.setColor(withAlpha(accent, 30));
            g2.fill(fill);
            g2.setStroke(STROKE_CURVE);
            g2.setColor(theme.Component_Primary);
            g2.draw(curve);

            // Draggable band control nodes
            for (int i = 0; i < n; i++) {
                float nx = x + (float) (bandX[i] * w);
                float ny = midY - (float) (bandGain[i] * amp);
                g2.setColor(theme.Object_Default_Background);
                g2.fill(new Ellipse2D.Float(nx - 2.8f, ny - 2.8f, 5.6f, 5.6f));
                g2.setColor(i == activeBand ? accent : theme.Component_Primary);
                g2.draw(new Ellipse2D.Float(nx - 2.8f, ny - 2.8f, 5.6f, 5.6f));
            }
        }
    }

    // ------------------------------------------------- FILTER / KFILTER
    private static final class FilterMicroGraph extends MicroGraphPanel {
        private final String typeName;
        private boolean dragging = false;

        FilterMicroGraph(IAxoObjectInstance obj, String typeName) {
            super(obj, 138, 52);
            this.typeName = typeName;
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));

            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    dragging = true;
                    updateFromMouse(e.getX(), e.getY());
                    e.consume();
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

        private ParameterInstanceFrac32 freqParam() {
            ParameterInstanceFrac32 p = findFracParam("pitch", "freq", "cutoff", "cut", "f", "g");
            if (p == null) {
                List<ParameterInstanceFrac32> all = getAllFracParams();
                if (!all.isEmpty()) { return all.get(0); }
            }
            return p;
        }

        private ParameterInstanceFrac32 resoParam() {
            ParameterInstanceFrac32 p = findFracParam("reso", "q", "res", "gain", "bw", "a", "b");
            if (p == null) {
                List<ParameterInstanceFrac32> all = getAllFracParams();
                if (all.size() >= 2) { return all.get(1); }
            }
            return p;
        }

        private void updateFromMouse(int mx, int my) {
            float w = Math.max(10f, getWidth() - 10f);
            float h = Math.max(10f, getHeight() - 6f);
            setNorm(freqParam(), (mx - 5.0) / w);
            setNorm(resoParam(), 1.0 - (my - 3.0) / h);
            repaint();
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            ParameterInstanceFrac32 freqP = freqParam();
            ParameterInstanceFrac32 resoP = resoParam();
            double fcNorm = getNorm(freqP, 0.5);
            double qNorm = getNorm(resoP, 0.35);

            g2.setStroke(STROKE_GRID);
            g2.setColor(theme.getGraphGridColor());
            for (double gf : new double[]{0.2, 0.4, 0.6, 0.8}) {
                float gx = x + (float) (gf * w);
                g2.draw(new Line2D.Float(gx, y, gx, y + h));
            }
            float zeroDbY = y + h * 0.48f;
            g2.setColor(theme.getGraphAxisColor());
            g2.draw(new Line2D.Float(x, zeroDbY, x + w, zeroDbY));

            double[] rangeHz = paramFreqRangeHz(freqP, 8.1758, 13289.75);
            double minHz = rangeHz[0];
            double maxHz = rangeHz[1];
            boolean linearFreq = isLinearFreqParam(freqP);
            double fc = paramToFreqHz(freqP, 329.6276);
            double q = (resoP == null)
                    ? 0.707
                    : paramToFilterQ(resoP, 0.5 + qNorm * qNorm * 9.5);
            double qCurve = Math.max(0.5, Math.min(16.0, q));
            boolean isHp = typeName.contains("hp");
            boolean isBp = typeName.contains("bp");
            boolean isComb = typeName.contains("comb");

            Color accent = typeName.startsWith("kfilter/") ? theme.Cable_Frac32 : theme.Cable_Frac32Buffer;
            Path2D.Float path = new Path2D.Float();
            Path2D.Float fill = new Path2D.Float();
            int steps = Math.max(64, (int) w);
            fill.moveTo(x, y + h);
            float nodeX = x + (float) (fcNorm * w);
            float nodeY = zeroDbY;

            for (int i = 0; i <= steps; i++) {
                double u = (double) i / steps;
                double mag;
                if (isComb) {
                    double fb = 0.1 + 0.82 * qNorm;
                    double cyc = u * (2.0 + fcNorm * 10.0) * Math.PI * 2.0;
                    mag = 1.0 / Math.sqrt(1.0 + fb * fb - 2.0 * fb * Math.cos(cyc));
                } else {
                    double f = linearFreq
                            ? (minHz + (maxHz - minHz) * u)
                            : (minHz * Math.pow(maxHz / minHz, u));
                    double r = f / Math.max(1e-3, fc);
                    double r2 = r * r;
                    double denom = Math.sqrt((1.0 - r2) * (1.0 - r2) + (r / qCurve) * (r / qCurve));
                    if (isHp) {
                        mag = r2 / Math.max(1e-4, denom);
                    } else if (isBp) {
                        mag = (r / qCurve) / Math.max(1e-4, denom);
                    } else {
                        mag = 1.0 / Math.max(1e-4, denom);
                    }
                }
                double db = 20.0 * Math.log10(Math.max(1e-3, mag));
                double normY = (18.0 - Math.max(-30.0, Math.min(18.0, db))) / 48.0;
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

            g2.setColor(withAlpha(accent, 34));
            g2.fill(fill);
            g2.setStroke(STROKE_CURVE);
            g2.setColor(accent);
            g2.draw(path);

            g2.setColor(withAlpha(accent, 50));
            g2.fill(new Ellipse2D.Float(nodeX - 5.5f, nodeY - 5.5f, 11f, 11f));
            g2.setColor(theme.Object_Default_Background);
            g2.fill(new Ellipse2D.Float(nodeX - 3f, nodeY - 3f, 6f, 6f));
            g2.setStroke(STROKE_CURVE);
            g2.setColor(accent);
            g2.draw(new Ellipse2D.Float(nodeX - 3f, nodeY - 3f, 6f, 6f));

            String label;
            if (isComb) {
                String fbStr = formatParamControlValue(resoP);
                label = fbStr != null ? ("comb · " + fbStr) : String.format("comb · fb %.0f%%", qNorm * 100.0);
            } else {
                String freqStr = formatParamControlValue(freqP);
                if (freqStr == null) {
                    freqStr = fc >= 1000.0 ? String.format("%.2f kHz", fc / 1000.0) : String.format("%.1f Hz", fc);
                }
                if (resoP != null) {
                    String resoStr = formatParamControlValue(resoP);
                    if (resoStr != null) {
                        String resoPart = hasFilterQConversion(resoP) ? resoStr : ("R " + resoStr);
                        label = freqStr + " · " + resoPart;
                    } else {
                        label = freqStr;
                    }
                } else {
                    label = freqStr;
                }
            }
            g2.setFont(Constants.FONT_MONO.deriveFont(7.5f));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(theme.getMutedTextColor());
            g2.drawString(label, x + w - fm.stringWidth(label) - 3f, y + fm.getAscent() + 1f);
        }
    }

    // -------------------------------------------- COMPRESSOR KNEE (dyn/comp)
    private static final class CompressorMicroGraph extends MicroGraphPanel {
        private boolean dragging = false;

        CompressorMicroGraph(IAxoObjectInstance obj) {
            super(obj, 116, 52);
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    dragging = true;
                    update(e.getX(), e.getY());
                    e.consume();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (dragging) {
                        update(e.getX(), e.getY());
                        e.consume();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) { dragging = false; }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
        }

        private ParameterInstanceFrac32 pThresh() { return findFracParam("tresh", "thresh", "thr"); }
        private ParameterInstanceFrac32 pRatio() { return findFracParam("ratio", "rat", "slope"); }

        private void update(int mx, int my) {
            float w = Math.max(10f, getWidth() - 10f);
            float h = Math.max(10f, getHeight() - 6f);
            setNorm(pThresh(), (mx - 5.0) / w);
            setNorm(pRatio(), 1.0 - (my - 3.0) / h);
            repaint();
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            double thr = getNorm(pThresh(), 0.5);
            double rat = getNorm(pRatio(), 0.5);
            double slope = 1.0 / (1.0 + rat * 9.0); // 1:1 .. 10:1

            float pad = 4f;
            float gx = x + pad;
            float gy = y + pad;
            float gw = w - pad * 2f;
            float gh = h - pad * 2f;

            // Unity 1:1 reference line
            g2.setStroke(STROKE_GRID);
            g2.setColor(theme.getGraphAxisColor());
            g2.draw(new Line2D.Float(gx, gy + gh, gx + gw, gy));

            float tx = gx + (float) (thr * gw);
            float ty = gy + gh - (float) (thr * gh);
            double outTop = thr + (1.0 - thr) * slope;
            float ex = gx + gw;
            float ey = gy + gh - (float) (outTop * gh);

            Color accent = theme.Cable_Int32;
            Path2D.Float curve = new Path2D.Float();
            curve.moveTo(gx, gy + gh);
            curve.lineTo(tx, ty);
            curve.lineTo(ex, ey);

            Path2D.Float fill = new Path2D.Float(curve);
            fill.lineTo(gx + gw, gy + gh);
            fill.closePath();
            g2.setColor(withAlpha(accent, 30));
            g2.fill(fill);

            g2.setStroke(STROKE_CURVE);
            g2.setColor(accent);
            g2.draw(curve);

            // Draggable knee point
            g2.setColor(theme.Object_Default_Background);
            g2.fill(new Ellipse2D.Float(tx - 3f, ty - 3f, 6f, 6f));
            g2.setColor(accent);
            g2.draw(new Ellipse2D.Float(tx - 3f, ty - 3f, 6f, 6f));

            String lbl = String.format("%.1f:1", 1.0 + rat * 9.0);
            g2.setFont(Constants.FONT_MONO);
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(theme.getMutedTextColor());
            g2.drawString(lbl, x + w - fm.stringWidth(lbl) - 3f, y + fm.getAscent() + 1f);
        }
    }

    // ----------------------------------------- STEREO PAN ARC (spat/pan*)
    private static final class PanArcMicroGraph extends MicroGraphPanel {
        private boolean dragging = false;

        PanArcMicroGraph(IAxoObjectInstance obj) {
            super(obj, 116, 42);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    dragging = true;
                    update(e.getX());
                    e.consume();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (dragging) {
                        update(e.getX());
                        e.consume();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) { dragging = false; }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
        }

        private ParameterInstanceFrac32 pPan() {
            ParameterInstanceFrac32 p = findFracParam("c", "pan", "pos");
            if (p == null) {
                List<ParameterInstanceFrac32> all = getAllFracParams();
                if (!all.isEmpty()) { return all.get(0); }
            }
            return p;
        }

        private void update(int mx) {
            float w = Math.max(10f, getWidth() - 16f);
            setNorm(pPan(), (mx - 8.0) / w);
            repaint();
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            double pan = getNorm(pPan(), 0.5); // 0=L, 0.5=C, 1=R
            float cx = x + w * 0.5f;
            float cy = y + h - 5f;
            float r = Math.min(w * 0.42f, h - 10f);

            g2.setStroke(STROKE_GRID);
            g2.setColor(theme.getGraphAxisColor());
            g2.draw(new Arc2D.Float(cx - r, cy - r, r * 2f, r * 2f, 0f, 180f, Arc2D.OPEN));
            g2.draw(new Line2D.Float(cx, cy, cx, cy - r));

            double ang = Math.PI * (1.0 - pan); // PI (left) .. 0 (right)
            float px = cx + (float) (Math.cos(ang) * r);
            float py = cy - (float) (Math.sin(ang) * r);

            Color accent = theme.Component_Illuminated;
            g2.setStroke(STROKE_CURVE);
            g2.setColor(withAlpha(accent, 110));
            g2.draw(new Line2D.Float(cx, cy, px, py));

            g2.setColor(withAlpha(accent, 55));
            g2.fill(new Ellipse2D.Float(px - 5.5f, py - 5.5f, 11f, 11f));
            g2.setColor(accent);
            g2.fill(new Ellipse2D.Float(px - 2.8f, py - 2.8f, 5.6f, 5.6f));

            g2.setFont(Constants.FONT_MONO);
            g2.setColor(theme.getMutedTextColor());
            g2.drawString("L", x + 4f, cy);
            g2.drawString("R", x + w - 10f, cy);
        }
    }

    // -------- DELAY TAPS / REVERB TAIL (delay/echo, reverb/fdn4, fx/*/reverb)
    private static final class DelayReverbMicroGraph extends MicroGraphPanel {
        private final boolean isEcho;
        private boolean dragging = false;

        DelayReverbMicroGraph(IAxoObjectInstance obj, String typeName) {
            super(obj, 138, 48);
            this.isEcho = typeName.contains("echo") || typeName.startsWith("delay/");
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
            setToolTipText("Drag: X = time/feedback · Y = amount/mix (diffusion, gain & lowpass shape density, height & brightness)");
            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    dragging = true;
                    update(e.getX(), e.getY());
                    e.consume();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (dragging) {
                        update(e.getX(), e.getY());
                        e.consume();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) { dragging = false; }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
        }

        private ParameterInstanceFrac32 pTime() {
            ParameterInstanceFrac32 p = findFracParam("time", "feedback", "g", "decay", "size");
            if (p == null) {
                List<ParameterInstanceFrac32> all = getAllFracParams();
                if (!all.isEmpty()) { return all.get(0); }
            }
            return p;
        }

        private ParameterInstanceFrac32 pAmount() {
            ParameterInstanceFrac32 p = findFracParam("amount", "mix", "wet");
            if (p == null) {
                List<ParameterInstanceFrac32> all = getAllFracParams();
                if (all.size() >= 2) { return all.get(1); }
            }
            return p;
        }

        private ParameterInstanceFrac32 pDiffusion() { return findFracParam("diffusion", "diff", "spread"); }
        private ParameterInstanceFrac32 pGain()      { return findFracParam("gain", "level", "in"); }
        private ParameterInstanceFrac32 pLowpass()   { return findFracParam("lowpass", "damp", "lp", "tone", "bright"); }

        private void update(int mx, int my) {
            float w = Math.max(10f, getWidth() - 10f);
            float h = Math.max(10f, getHeight() - 6f);
            setNorm(pTime(), (mx - 5.0) / w);
            setNorm(pAmount(), 1.0 - (my - 3.0) / h);
            repaint();
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            double time = getNorm(pTime(), 0.55);
            double amount = getNorm(pAmount(), 0.65);
            double diffusion = getNorm(pDiffusion(), 0.55);
            double gain = pGain() != null ? (0.35 + 0.65 * getNorm(pGain(), 0.75)) : 1.0;
            double lowpass = getNorm(pLowpass(), 0.65);

            float pad = 4f;
            float baseY = y + h - pad;
            float maxH = h - pad * 2f;
            float usableW = w - pad * 2f;

            // Color temperature driven by lowpass: warm dark amber (damped) -> bright cyan-blue (open)
            Color warmDark = new Color(0xC9, 0x7A, 0x3A);
            Color brightOpen = theme.Component_Illuminated;
            Color accent = blend(warmDark, brightOpen, lowpass);

            if (isEcho) {
                int taps = 10;
                float step = usableW / taps;
                double amp = (0.15 + 0.85 * amount) * gain;
                for (int i = 0; i < taps; i++) {
                    float tx = x + pad + i * step + 2f;
                    float bh = (float) Math.min(maxH, amp * maxH);
                    g2.setColor(withAlpha(accent, (int) (55 + 195 * Math.min(1.0, amp))));
                    g2.fillRect(Math.round(tx), Math.round(baseY - bh), 3, Math.round(bh));
                    amp *= (0.20 + 0.74 * time);
                }
            } else {
                // Dry impulse reference tick on far left
                float dryH = (float) (maxH * 0.85 * gain);
                g2.setColor(withAlpha(theme.Component_Mid_Dark, 140));
                g2.fillRect(Math.round(x + pad), Math.round(baseY - dryH), 2, Math.round(dryH));

                // Smooth exponential reverb tail envelope (scaled by amount, gain, time)
                double rate = 0.65 + (1.0 - time) * 5.8;
                double tailHeight = (0.12 + 0.88 * amount) * gain;

                // Internal reflection impulses driven by diffusion (sparse lines -> dense smeared cloud)
                int numRefl = 6 + (int) Math.round(diffusion * 34.0);
                float reflW = 1.0f + (float) (diffusion * 1.6f);
                for (int i = 1; i <= numRefl; i++) {
                    double u = (double) i / (numRefl + 1);
                    // Slight deterministic scatter that smooths out at high diffusion
                    double jitter = (1.0 - diffusion) * 0.25 * Math.sin(i * 7.3);
                    double env = Math.exp(-u * rate) * tailHeight * (0.78 + 0.22 * Math.abs(Math.cos(i * 4.1 + jitter)));
                    // High-frequency damping attenuates the tail faster when lowpass is low
                    env *= Math.pow(1.0 - u * 0.45, (1.0 - lowpass) * 2.2);
                    float rx = x + pad + 4f + (float) (u * (usableW - 4f));
                    float rh = (float) Math.max(1.0, Math.min(maxH, env * maxH));
                    int alpha = (int) ((35 + 115 * amount) * (0.45 + 0.55 * (1.0 - u)));
                    g2.setColor(withAlpha(accent, alpha));
                    g2.fillRect(Math.round(rx), Math.round(baseY - rh), Math.max(1, Math.round(reflW)), Math.round(rh));
                }

                // Smooth outer decay curve + translucent fill
                Path2D.Float envPath = new Path2D.Float();
                Path2D.Float fillPath = new Path2D.Float();
                int steps = Math.max(56, (int) usableW);
                fillPath.moveTo(x + pad + 3f, baseY);
                for (int i = 0; i <= steps; i++) {
                    double u = (double) i / steps;
                    double envVal = Math.exp(-u * rate) * tailHeight;
                    envVal *= Math.pow(1.0 - u * 0.40, (1.0 - lowpass) * 1.8);
                    float px = x + pad + 3f + (float) (u * (usableW - 3f));
                    float py = baseY - (float) Math.min(maxH, envVal * maxH);
                    if (i == 0) { envPath.moveTo(px, py); } else { envPath.lineTo(px, py); }
                    fillPath.lineTo(px, py);
                }
                fillPath.lineTo(x + w - pad, baseY);
                fillPath.closePath();

                g2.setColor(withAlpha(accent, (int) (18 + 42 * amount * (0.4 + 0.6 * diffusion))));
                g2.fill(fillPath);
                g2.setStroke(STROKE_CURVE);
                g2.setColor(withAlpha(accent, (int) (90 + 165 * amount)));
                g2.draw(envPath);

                // Subtle brightness shimmer top contour when lowpass is high
                if (lowpass > 0.55 && amount > 0.1) {
                    g2.setStroke(STROKE_CURVE_THIN);
                    g2.setColor(withAlpha(brightOpen, (int) ((lowpass - 0.55) * 280 * amount)));
                    g2.draw(envPath);
                }
            }
        }
    }

    // -------------------------------------------- ENVELOPE (env/*, pulse/*)
    private static final class EnvMicroGraph extends MicroGraphPanel {
        private final String typeName;
        private int activeHandle = -1;

        EnvMicroGraph(IAxoObjectInstance obj, String typeName) {
            super(obj, 122, 36);
            this.typeName = typeName;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    activeHandle = pickHandle(e.getX());
                    dragHandle(e.getX(), e.getY());
                    e.consume();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (activeHandle >= 0) {
                        dragHandle(e.getX(), e.getY());
                        e.consume();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) { activeHandle = -1; }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
        }

        private ParameterInstanceFrac32 pAttack() { return findFracParam("a", "attack", "att", "t1"); }
        private ParameterInstanceFrac32 pDecay() { return findFracParam("d", "decay", "dec", "t2"); }
        private ParameterInstanceFrac32 pSustain() { return findFracParam("s", "sustain", "sus", "v1"); }
        private ParameterInstanceFrac32 pRelease() { return findFracParam("r", "release", "rel"); }

        private int pickHandle(int mx) {
            float w = Math.max(10f, getWidth() - 10f);
            double rel = (mx - 5.0) / w;
            if (rel < 0.30) { return 0; }
            if (rel < 0.68) { return 1; }
            return 2;
        }

        private void dragHandle(int mx, int my) {
            float w = Math.max(10f, getWidth() - 10f);
            float h = Math.max(10f, getHeight() - 6f);
            double nx = Math.max(0.0, Math.min(1.0, (mx - 5.0) / w));
            double ny = Math.max(0.0, Math.min(1.0, 1.0 - (my - 3.0) / h));
            if (activeHandle == 0) {
                setNorm(pAttack(), nx / 0.30);
            } else if (activeHandle == 1) {
                setNorm(pDecay(), (nx - 0.25) / 0.35);
                setNorm(pSustain(), ny);
            } else if (activeHandle == 2) {
                setNorm(pRelease(), (nx - 0.65) / 0.35);
            }
            repaint();
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            boolean hasA = pAttack() != null;
            boolean hasS = pSustain() != null;
            boolean hasR = pRelease() != null;

            double a = hasA ? getNorm(pAttack(), 0.2) : 0.02;
            double d = getNorm(pDecay(), 0.4);
            double s = hasS ? getNorm(pSustain(), 0.65) : (typeName.contains("hd") ? 1.0 : 0.0);
            double r = hasR ? getNorm(pRelease(), 0.35) : 0.0;

            float pad = 4f;
            float baseY = y + h - pad;
            float topY = y + pad;
            float usableW = w - pad * 2f;

            float x0 = x + pad;
            float xA = x0 + (float) (hasA ? (0.04 + a * 0.26) : 0.02) * usableW;
            float xD = xA + (float) (0.06 + d * (hasR ? 0.28 : 0.55)) * usableW;
            float xS = hasS ? (xD + 0.14f * usableW) : xD;
            float xR = hasR ? Math.min(x + w - pad, xS + (float) (0.05 + r * 0.24) * usableW) : xD;
            float yS = baseY - (float) s * (baseY - topY);

            Color accent = theme.Component_Primary;
            Path2D.Float path = new Path2D.Float();
            path.moveTo(x0, baseY);
            path.lineTo(xA, topY);
            path.lineTo(xD, yS);
            if (hasS) {
                path.lineTo(xS, yS);
            }
            if (hasR) {
                path.lineTo(xR, baseY);
            }

            Path2D.Float fill = new Path2D.Float(path);
            fill.lineTo(xR, baseY);
            fill.lineTo(x0, baseY);
            fill.closePath();

            g2.setColor(withAlpha(theme.Cable_Frac32, 26));
            g2.fill(fill);
            g2.setStroke(STROKE_CURVE);
            g2.setColor(accent);
            g2.draw(path);

            float[][] pts = hasR ? new float[][]{{xA, topY}, {xD, yS}, {xR, baseY}}
                    : new float[][]{{xA, topY}, {xD, yS}};
            for (float[] pt : pts) {
                g2.setColor(theme.Object_Default_Background);
                g2.fill(new Ellipse2D.Float(pt[0] - 2.4f, pt[1] - 2.4f, 4.8f, 4.8f));
                g2.setColor(accent);
                g2.draw(new Ellipse2D.Float(pt[0] - 2.4f, pt[1] - 2.4f, 4.8f, 4.8f));
            }
        }
    }

    // --------------------------------------------------------- OSCILLATOR
    private static final class OscMicroGraph extends MicroGraphPanel {
        private final String typeName;

        OscMicroGraph(IAxoObjectInstance obj, String typeName) {
            super(obj, 122, 36);
            this.typeName = typeName;
        }

        private double evalOsc(double u, double pw, double timbre, double color) {
            if (typeName.contains("saw") || typeName.contains("phasor")) {
                double base = 1.0 - 2.0 * u;
                return base * (1.0 - 0.35 * timbre) + Math.sin(u * Math.PI * 2.0 * (1.0 + color * 3.0)) * 0.35 * timbre;
            }
            if (typeName.contains("square") || typeName.contains("pwm")) {
                double duty = 0.1 + 0.8 * pw;
                return u < duty ? 0.9 : -0.9;
            }
            if (typeName.contains("tri")) {
                return u < 0.25 ? 4.0 * u : (u < 0.75 ? 2.0 - 4.0 * u : 4.0 * u - 4.0);
            }
            if (typeName.contains("brds")) {
                double h1 = Math.sin(u * Math.PI * 2.0);
                double h2 = Math.sin(u * Math.PI * 4.0 + color * Math.PI) * (0.2 + 0.6 * timbre);
                double h3 = Math.sin(u * Math.PI * 6.0) * (0.1 + 0.45 * color);
                return Math.tanh((h1 + h2 + h3) * (1.0 + timbre));
            }
            return Math.sin(u * Math.PI * 2.0);
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            ParameterInstanceFrac32 pitchP = findFracParam("pitch", "freq");
            double pitch = getNorm(pitchP, 0.5);
            double pw = getNorm(findFracParam("pw", "width", "shape"), 0.5);
            double timbre = getNorm(findFracParam("timbre", "mod", "fold", "fm", "detune"), 0.35);
            double color = getNorm(findFracParam("color", "harm", "mix"), 0.3);

            float midY = y + h * 0.5f;
            float amp = h * 0.36f;
            double cycles = 1.2 + pitch * 2.3;

            g2.setStroke(STROKE_GRID);
            g2.setColor(theme.getGraphAxisColor());
            g2.draw(new Line2D.Float(x + 2, midY, x + w - 2, midY));

            Color primary = blend(theme.Component_Primary, theme.Cable_Frac32Buffer, timbre * 0.55);
            int steps = Math.max(64, (int) w);
            boolean isSuper = typeName.contains("super");

            // Subtle harmonic / detuned ghost contours
            int ghosts = isSuper ? 2 : 1;
            for (int gIdx = 1; gIdx <= ghosts; gIdx++) {
                Path2D.Float ghost = new Path2D.Float();
                double phaseShift = gIdx * 0.12 * (0.3 + timbre);
                for (int i = 0; i <= steps; i++) {
                    double t = (double) i / steps;
                    double u = (t * cycles + phaseShift) % 1.0;
                    float px = x + (float) (t * w);
                    float py = midY - (float) (evalOsc(u, pw, timbre * 0.5, color * 0.5) * amp * (isSuper ? 0.85f : 0.65f));
                    if (i == 0) { ghost.moveTo(px, py); } else { ghost.lineTo(px, py); }
                }
                g2.setStroke(STROKE_CURVE_THIN);
                g2.setColor(withAlpha(primary, 55));
                g2.draw(ghost);
            }

            Path2D.Float main = new Path2D.Float();
            for (int i = 0; i <= steps; i++) {
                double t = (double) i / steps;
                double u = (t * cycles) % 1.0;
                float px = x + (float) (t * w);
                float py = midY - (float) (evalOsc(u, pw, timbre, color) * amp);
                if (i == 0) { main.moveTo(px, py); } else { main.lineTo(px, py); }
            }
            g2.setStroke(STROKE_CURVE);
            g2.setColor(primary);
            g2.draw(main);

            String pitchLbl = formatParamControlValue(pitchP);
            if (pitchLbl != null) {
                g2.setFont(Constants.FONT_MONO.deriveFont(7.5f));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(theme.getMutedTextColor());
                g2.drawString(pitchLbl, x + w - fm.stringWidth(pitchLbl) - 3f, y + fm.getAscent() + 1f);
            }
        }
    }

    // ----------------------------------------- TRANSFER CURVE (dist / nam)
    private static final class TransferCurveMicroGraph extends MicroGraphPanel {
        private final String typeName;

        TransferCurveMicroGraph(IAxoObjectInstance obj, String typeName) {
            super(obj, 112, 44);
            this.typeName = typeName;
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            ParameterInstanceFrac32 driveP = findFracParam("drive", "gain", "level", "in", "slew");
            if (driveP == null) {
                List<ParameterInstanceFrac32> all = getAllFracParams();
                if (!all.isEmpty()) { driveP = all.get(0); }
            }
            double drive = 0.8 + getNorm(driveP, 0.45) * 5.0;

            float cx = x + w * 0.5f;
            float cy = y + h * 0.5f;
            g2.setStroke(STROKE_GRID);
            g2.setColor(theme.getGraphGridColor());
            g2.draw(new Line2D.Float(x + 2, cy, x + w - 2, cy));
            g2.draw(new Line2D.Float(cx, y + 2, cx, y + h - 2));
            g2.setColor(theme.getGraphAxisColor());
            g2.draw(new Line2D.Float(x + 6, y + h - 4, x + w - 6, y + 4));

            Color accent = theme.Cable_Frac32Buffer;
            Path2D.Float path = new Path2D.Float();
            int steps = 48;
            for (int i = 0; i <= steps; i++) {
                double in = -1.0 + 2.0 * i / steps;
                double out;
                if (typeName.contains("rectifier full")) {
                    out = Math.abs(in);
                } else if (typeName.contains("rectifier")) {
                    out = Math.max(0.0, in);
                } else if (typeName.contains("schmitt")) {
                    out = in >= 0.15 ? 0.85 : -0.85;
                } else {
                    out = Math.tanh(in * drive);
                }
                float px = x + 6f + (float) ((in * 0.5 + 0.5) * (w - 12f));
                float py = y + h - 4f - (float) ((out * 0.5 + 0.5) * (h - 8f));
                if (i == 0) { path.moveTo(px, py); } else { path.lineTo(px, py); }
            }
            g2.setStroke(STROKE_CURVE);
            g2.setColor(accent);
            g2.draw(path);
        }
    }

    // ----------------------------------------- NOISE / RAND SPECTRUM
    private static final class NoiseSpectrumMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {
        private final String typeName;
        private double tAcc = 0.0;

        NoiseSpectrumMicroGraph(IAxoObjectInstance obj, String typeName) {
            super(obj, 116, 36);
            this.typeName = typeName;
            UiAnimator.register(this);
        }

        @Override
        public boolean tick(double dtSeconds) {
            tAcc += dtSeconds * 8.0;
            return true;
        }

        @Override
        public Component getComponent() { return this; }

        @Override
        public void dispose() {
            UiAnimator.unregister(this);
            super.dispose();
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            boolean isPink = typeName.contains("pink");
            boolean isGauss = typeName.contains("gauss");
            int bars = 24;
            float gap = 1.5f;
            float bw = Math.max(2f, (w - 6f - gap * bars) / bars);
            Color accent = theme.Component_Mid_Dark;
            for (int i = 0; i < bars; i++) {
                double u = (double) i / (bars - 1);
                double env;
                if (isPink) {
                    env = 0.92 - u * 0.65;
                } else if (isGauss) {
                    double d = (u - 0.5) * 3.4;
                    env = Math.exp(-0.5 * d * d);
                } else {
                    env = 0.65;
                }
                double jitter = 0.72 + 0.28 * Math.sin(tAcc * 2.3 + i * 1.9 + Math.cos(tAcc + i * 3.1));
                float bh = (float) Math.max(2.0, env * jitter * (h - 8f));
                float bx = x + 3f + i * (bw + gap);
                g2.setColor(withAlpha(accent, 145));
                g2.fillRect(Math.round(bx), Math.round(y + h - 4f - bh), Math.round(bw), Math.round(bh));
            }
        }
    }

    // --------------------------------------- INTERACTIVE MIXER BARS (mix/*)
    private static final class MixBarsMicroGraph extends MicroGraphPanel {
        private int activeBar = -1;

        MixBarsMicroGraph(IAxoObjectInstance obj) {
            super(obj, 122, 38);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    List<ParameterInstanceFrac32> all = getAllFracParams();
                    int count = Math.min(8, all.size());
                    if (count == 0) { return; }
                    float w = Math.max(10f, getWidth() - 10f);
                    double rel = Math.max(0.0, Math.min(0.999, (e.getX() - 5.0) / w));
                    activeBar = (int) (rel * count);
                    updateBar(e.getY());
                    e.consume();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (activeBar >= 0) {
                        updateBar(e.getY());
                        e.consume();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) { activeBar = -1; }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
        }

        private void updateBar(int my) {
            List<ParameterInstanceFrac32> all = getAllFracParams();
            if (activeBar < 0 || activeBar >= all.size()) { return; }
            float h = Math.max(10f, getHeight() - 8f);
            setNorm(all.get(activeBar), 1.0 - (my - 4.0) / h);
            repaint();
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            List<ParameterInstanceFrac32> all = getAllFracParams();
            int count = Math.min(8, all.size());
            if (count == 0) { return; }
            float gap = 3f;
            float bw = Math.max(4f, (w - gap * (count + 1)) / count);
            Color accent = theme.Cable_Frac32;
            for (int i = 0; i < count; i++) {
                double v = getNorm(all.get(i), 0.5);
                float bx = x + gap + i * (bw + gap);
                float bh = (float) (v * (h - 6f));
                g2.setColor(theme.getGraphGridColor());
                g2.fillRect(Math.round(bx), Math.round(y + 3f), Math.round(bw), Math.round(h - 6f));
                g2.setColor(i == activeBar ? theme.Component_Illuminated : accent);
                g2.fillRect(Math.round(bx), Math.round(y + h - 3f - bh), Math.round(bw), Math.round(bh));
            }
        }
    }

    // ----------------------------- 2D XY MORPH PAD (fx/clds, rngs, lmnts, wrps)
    private static final class XyPadMicroGraph extends MicroGraphPanel {
        private boolean dragging = false;

        XyPadMicroGraph(IAxoObjectInstance obj) {
            super(obj, 122, 54);
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    dragging = true;
                    update(e.getX(), e.getY());
                    e.consume();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (dragging) {
                        update(e.getX(), e.getY());
                        e.consume();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) { dragging = false; }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
        }

        private ParameterInstanceFrac32 paramX() {
            List<ParameterInstanceFrac32> all = getAllFracParams();
            return all.size() >= 1 ? all.get(0) : null;
        }

        private ParameterInstanceFrac32 paramY() {
            List<ParameterInstanceFrac32> all = getAllFracParams();
            return all.size() >= 2 ? all.get(1) : null;
        }

        private void update(int mx, int my) {
            float w = Math.max(10f, getWidth() - 10f);
            float h = Math.max(10f, getHeight() - 6f);
            setNorm(paramX(), (mx - 5.0) / w);
            setNorm(paramY(), 1.0 - (my - 3.0) / h);
            repaint();
        }

        @Override
        protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
            List<ParameterInstanceFrac32> all = getAllFracParams();
            ParameterInstanceFrac32 pxP = all.size() >= 1 ? all.get(0) : null;
            ParameterInstanceFrac32 pyP = all.size() >= 2 ? all.get(1) : null;
            double nx = getNorm(pxP, 0.5);
            double ny = getNorm(pyP, 0.5);
            // Extra parameters (3rd, 4th...) visibly drive ring count, radius & color warmth
            double p3 = all.size() >= 3 ? getNorm(all.get(2), 0.4) : 0.4;
            double p4 = all.size() >= 4 ? getNorm(all.get(3), 0.3) : 0.3;

            float cx = x + w * 0.5f;
            float cy = y + h * 0.5f;
            float maxR = Math.min(w, h) * 0.44f;
            Color accent = blend(theme.Component_Illuminated, theme.Cable_Frac32Buffer, p4 * 0.75);

            g2.setStroke(STROKE_GRID);
            g2.setColor(theme.getGraphGridColor());
            int rings = 2 + (int) Math.round(p3 * 3.0);
            for (int rIdx = 1; rIdx <= rings; rIdx++) {
                float rr = maxR * ((float) rIdx / rings);
                g2.draw(new Ellipse2D.Float(cx - rr, cy - rr, rr * 2f, rr * 2f));
            }
            g2.draw(new Line2D.Float(x + 2, cy, x + w - 2, cy));
            g2.draw(new Line2D.Float(cx, y + 2, cx, y + h - 2));

            float dotX = x + 4f + (float) (nx * (w - 8f));
            float dotY = y + h - 4f - (float) (ny * (h - 8f));

            g2.setColor(withAlpha(accent, 55));
            g2.draw(new Line2D.Float(dotX, y + 2, dotX, y + h - 2));
            g2.draw(new Line2D.Float(x + 2, dotY, x + w - 2, dotY));

            float haloR = (float) (5.0 + p3 * 4.5);
            g2.setColor(withAlpha(accent, (int) (40 + p4 * 55)));
            g2.fill(new Ellipse2D.Float(dotX - haloR, dotY - haloR, haloR * 2f, haloR * 2f));
            g2.setColor(theme.Object_Default_Background);
            g2.fill(new Ellipse2D.Float(dotX - 3f, dotY - 3f, 6f, 6f));
            g2.setStroke(STROKE_CURVE);
            g2.setColor(accent);
            g2.draw(new Ellipse2D.Float(dotX - 3f, dotY - 3f, 6f, 6f));

            g2.setFont(Constants.FONT_MONO);
            g2.setColor(theme.getMutedTextColor());
            String lx = pxP != null && pxP.getName() != null ? pxP.getName() : "x";
            String ly = pyP != null && pyP.getName() != null ? pyP.getName() : "y";
            String lbl = lx + " × " + ly;
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(lbl, x + w - fm.stringWidth(lbl) - 3f, y + fm.getAscent() + 1f);
        }
    }
}
