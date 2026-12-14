package axoloti.swingui.patch.object.graph;

import axoloti.datatypes.ValueFrac32;
import axoloti.mvc.IView;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.parameter.ParameterInstance;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.preferences.Theme;
import axoloti.realunits.FilterQ;
import axoloti.realunits.FreqHz;
import axoloti.realunits.KPitchHz;
import axoloti.realunits.LFOPitchHz;
import axoloti.realunits.NativeToReal;
import axoloti.realunits.PitchHz;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.RoundRectangle2D;
import java.beans.PropertyChangeEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;

/**
 * Base class for compact, host-only analytical micro-graphs displayed inside
 * expanded Akso nodes. Runs 100% on the desktop JVM (zero RAM/CPU impact on
 * the STM32H7 Akso Core).
 */
public abstract class MicroGraphPanel extends JComponent {

    protected static final Stroke STROKE_BORDER = new BasicStroke(1.0f);
    protected static final Stroke STROKE_GRID = new BasicStroke(0.75f);
    protected static final Stroke STROKE_CURVE = new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    protected static final Stroke STROKE_CURVE_THIN = new BasicStroke(1.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    protected static final Stroke STROKE_DASHED = new BasicStroke(
            0.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 0f, new float[]{2.5f, 3.0f}, 0f);
    protected static final java.awt.Font FONT_TINY = axoloti.utils.Constants.FONT_MONO.deriveFont(7.0f);

    protected final IAxoObjectInstance obj;
    private final List<ParamBridge> bridges = new ArrayList<>();

    private final class ParamBridge implements IView<ParameterInstance> {
        final ParameterInstance param;

        ParamBridge(ParameterInstance param) {
            this.param = param;
        }

        @Override
        public ParameterInstance getDModel() {
            return param;
        }

        @Override
        public void modelPropertyChange(PropertyChangeEvent evt) {
            onParameterChanged(param);
            repaint();
        }

        @Override
        public void dispose() {
        }
    }

    protected MicroGraphPanel(IAxoObjectInstance obj, int width, int height) {
        this.obj = obj;
        Dimension d = new Dimension(width, height);
        setPreferredSize(d);
        setMinimumSize(d);
        setMaximumSize(new Dimension(Short.MAX_VALUE, height));
        setAlignmentX(LEFT_ALIGNMENT);
        setOpaque(false);
        attachParameterListeners();
    }

    public final void attachParameterListeners() {
        detachParameterListeners();
        List<ParameterInstance> params = obj.getParameterInstances();
        if (params == null) {
            return;
        }
        for (ParameterInstance p : params) {
            ParamBridge b = new ParamBridge(p);
            p.getController().addView(b);
            bridges.add(b);
        }
    }

    public final void detachParameterListeners() {
        for (ParamBridge b : bridges) {
            try {
                b.param.getController().removeView(b);
            } catch (Exception ignored) {
            }
        }
        bridges.clear();
    }

    public void dispose() {
        detachParameterListeners();
    }

    protected void onParameterChanged(ParameterInstance param) {
    }

    protected ParameterInstanceFrac32 findFracParam(String... keywords) {
        List<ParameterInstance> params = obj.getParameterInstances();
        if (params == null) {
            return null;
        }
        for (String kw : keywords) {
            String k = kw.toLowerCase();
            for (ParameterInstance p : params) {
                if (p instanceof ParameterInstanceFrac32) {
                    String n = p.getName() != null ? p.getName().toLowerCase() : "";
                    if (n.equals(k)) {
                        return (ParameterInstanceFrac32) p;
                    }
                }
            }
        }
        for (String kw : keywords) {
            String k = kw.toLowerCase();
            for (ParameterInstance p : params) {
                if (p instanceof ParameterInstanceFrac32) {
                    String n = p.getName() != null ? p.getName().toLowerCase() : "";
                    if (n.contains(k)) {
                        return (ParameterInstanceFrac32) p;
                    }
                }
            }
        }
        return null;
    }

    protected List<ParameterInstanceFrac32> getAllFracParams() {
        List<ParameterInstanceFrac32> out = new ArrayList<>();
        List<ParameterInstance> params = obj.getParameterInstances();
        if (params != null) {
            for (ParameterInstance p : params) {
                if (p instanceof ParameterInstanceFrac32) {
                    out.add((ParameterInstanceFrac32) p);
                }
            }
        }
        return out;
    }

    protected List<axoloti.patch.object.parameter.ParameterInstanceInt32> getAllIntParams() {
        List<axoloti.patch.object.parameter.ParameterInstanceInt32> out = new ArrayList<>();
        List<ParameterInstance> params = obj.getParameterInstances();
        if (params != null) {
            for (ParameterInstance p : params) {
                if (p instanceof axoloti.patch.object.parameter.ParameterInstanceInt32) {
                    out.add((axoloti.patch.object.parameter.ParameterInstanceInt32) p);
                }
            }
        }
        return out;
    }

    protected static double getIntNorm(axoloti.patch.object.parameter.ParameterInstanceInt32 p, double fallback) {
        if (p == null) {
            return fallback;
        }
        Integer minObj = p.getMinValue();
        Integer maxObj = p.getMaxValue();
        int min = minObj != null ? minObj : -12;
        int max = maxObj != null ? maxObj : 12;
        if (max <= min) {
            return fallback;
        }
        Integer v = p.getValue();
        int val = v != null ? v : 0;
        return Math.max(0.0, Math.min(1.0, (double) (val - min) / (max - min)));
    }

    protected static void setIntNorm(axoloti.patch.object.parameter.ParameterInstanceInt32 p, double norm) {
        if (p == null) {
            return;
        }
        double n = Math.max(0.0, Math.min(1.0, norm));
        Integer minObj = p.getMinValue();
        Integer maxObj = p.getMaxValue();
        int min = minObj != null ? minObj : -12;
        int max = maxObj != null ? maxObj : 12;
        int v = (int) Math.round(min + n * (max - min));
        p.getController().changeValue(v);
    }

    protected boolean getBoolParam(String... keywords) {
        List<ParameterInstance> params = obj.getParameterInstances();
        if (params == null) {
            return false;
        }
        for (String kw : keywords) {
            String k = kw.toLowerCase();
            for (ParameterInstance p : params) {
                String n = p.getName() != null ? p.getName().toLowerCase() : "";
                if (n.equals(k) || n.contains(k)) {
                    Object v = p.getValue();
                    if (v instanceof Boolean) {
                        return (Boolean) v;
                    }
                    if (v instanceof Number) {
                        return ((Number) v).intValue() != 0;
                    }
                }
            }
        }
        return false;
    }

    protected void setBoolParam(boolean val, String... keywords) {
        List<ParameterInstance> params = obj.getParameterInstances();
        if (params == null) {
            return;
        }
        for (String kw : keywords) {
            String k = kw.toLowerCase();
            for (ParameterInstance p : params) {
                String n = p.getName() != null ? p.getName().toLowerCase() : "";
                if (n.equals(k) || n.contains(k)) {
                    Object cur = p.getValue();
                    if (cur instanceof Boolean) {
                        p.getController().changeValue(val);
                    } else {
                        p.getController().changeValue(val ? 1 : 0);
                    }
                    return;
                }
            }
        }
    }

    protected static double getNorm(ParameterInstanceFrac32 p, double fallback) {
        if (p == null) {
            return fallback;
        }
        double min = p.getMin();
        double max = p.getMax();
        if (max <= min) {
            return fallback;
        }
        Double v = p.getValue();
        double val = v != null ? v : 0.0;
        return Math.max(0.0, Math.min(1.0, (val - min) / (max - min)));
    }

    protected static void setNorm(ParameterInstanceFrac32 p, double norm) {
        if (p == null) {
            return;
        }
        double n = Math.max(0.0, Math.min(1.0, norm));
        double min = p.getMin();
        double max = p.getMax();
        double v = min + n * (max - min);
        p.getController().changeValue(v);
    }

    protected static double getRawValue(ParameterInstanceFrac32 p, double fallback) {
        if (p == null) {
            return fallback;
        }
        Double v = p.getValue();
        return v != null ? v : fallback;
    }

    /**
     * Formats a parameter using the exact same active NativeToReal conversion
     * (e.g. PitchHz, PitchToNote, LFOPitchHz, LFOBPM, FilterQ) as its control label,
     * falling back to the dial's native numeric format when no unit conversion exists.
     */
    protected static String formatParamControlValue(ParameterInstanceFrac32 p) {
        if (p == null) {
            return null;
        }
        double val = getRawValue(p, 0.0);
        NativeToReal conv = p.getConversion();
        if (conv != null) {
            String s = conv.convertToReal(new ValueFrac32(val));
            if (s != null && !s.trim().isEmpty()) {
                return s.trim();
            }
        }
        return String.format("%.1f", val);
    }

    private static boolean hasConversion(ParameterInstanceFrac32 p, Class<? extends NativeToReal> cls) {
        if (p == null) {
            return false;
        }
        NativeToReal active = p.getConversion();
        if (cls.isInstance(active)) {
            return true;
        }
        List<NativeToReal> convs = p.getConvs();
        if (convs != null) {
            for (NativeToReal c : convs) {
                if (cls.isInstance(c)) {
                    return true;
                }
            }
        }
        return false;
    }

    protected static boolean isLinearFreqParam(ParameterInstanceFrac32 p) {
        return hasConversion(p, FreqHz.class);
    }

    protected static boolean hasFilterQConversion(ParameterInstanceFrac32 p) {
        return hasConversion(p, FilterQ.class);
    }

    /**
     * Converts a frac32 parameter value to Hz using the exact Axoloti/Akso realunit formula
     * matching its parameter type (PitchHz, KPitchHz, LFOPitchHz, FreqHz).
     */
    protected static double valueToFreqHz(ParameterInstanceFrac32 p, double val, double fallbackHz) {
        if (p == null) {
            return fallbackHz;
        }
        if (hasConversion(p, LFOPitchHz.class)) {
            return 440.0 * Math.pow(2.0, (val + 64.0 - 69.0) / 12.0) / 64.0;
        }
        if (hasConversion(p, KPitchHz.class)) {
            return 440.0 * Math.pow(2.0, (val + 64.0 - 69.0) / 12.0) / 16.0;
        }
        if (hasConversion(p, PitchHz.class)) {
            return 440.0 * Math.pow(2.0, (val + 64.0 - 69.0) / 12.0);
        }
        if (hasConversion(p, FreqHz.class)) {
            return Math.max(0.01, 24000.0 * val / 64.0);
        }
        // Fallback for unmapped pitch/freq frac32 parameters (MTOF uses semitones relative to MIDI 64)
        return 440.0 * Math.pow(2.0, (val + 64.0 - 69.0) / 12.0);
    }

    protected static double paramToFreqHz(ParameterInstanceFrac32 p, double fallbackHz) {
        if (p == null) {
            return fallbackHz;
        }
        return valueToFreqHz(p, getRawValue(p, 0.0), fallbackHz);
    }

    protected static double[] paramFreqRangeHz(ParameterInstanceFrac32 p, double fallbackMinHz, double fallbackMaxHz) {
        if (p == null) {
            return new double[]{fallbackMinHz, fallbackMaxHz};
        }
        double minHz = valueToFreqHz(p, p.getMin(), fallbackMinHz);
        double maxHz = valueToFreqHz(p, p.getMax(), fallbackMaxHz);
        if (maxHz <= minHz) {
            return new double[]{fallbackMinHz, fallbackMaxHz};
        }
        return new double[]{minHz, maxHz};
    }

    /**
     * Converts a resonance parameter to FilterQ (32 / (64 - val)) when the control
     * uses FilterQ, otherwise returns fallbackQ.
     */
    protected static double paramToFilterQ(ParameterInstanceFrac32 p, double fallbackQ) {
        if (p == null || !hasFilterQConversion(p)) {
            return fallbackQ;
        }
        double val = getRawValue(p, 0.0);
        return 32.0 / Math.max(0.5, 64.0 - val);
    }

    @Override
    protected final void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            Theme theme = Theme.getCurrentTheme();
            int padX = 4;
            int padY = 2;
            float x = padX + 0.5f;
            float y = padY + 0.5f;
            float w = Math.max(10f, getWidth() - padX * 2 - 1f);
            float h = Math.max(10f, getHeight() - padY * 2 - 1f);

            RoundRectangle2D.Float frame = new RoundRectangle2D.Float(x, y, w, h, 4f, 4f);
            g2.setColor(theme.getGraphBackground());
            g2.fill(frame);

            java.awt.Shape oldClip = g2.getClip();
            g2.clip(frame);
            paintGraph(g2, x, y, w, h, theme);
            g2.setClip(oldClip);

            g2.setStroke(STROKE_BORDER);
            g2.setColor(theme.Object_Border_Unselected);
            g2.draw(frame);
        } finally {
            g2.dispose();
        }
    }

    protected static Color blend(Color a, Color b, double t) {
        double k = Math.max(0.0, Math.min(1.0, t));
        int r = (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * k);
        int g = (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * k);
        int bl = (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * k);
        return new Color(r, g, bl);
    }

    protected static Color withAlpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, alpha)));
    }

    protected abstract void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme);
}
