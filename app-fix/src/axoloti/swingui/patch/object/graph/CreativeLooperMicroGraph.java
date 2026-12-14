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
import java.awt.geom.Rectangle2D;

/**
 * Interactive creative looper visualizer for REBORN/fx/creative_looper.
 * Shows loop window, mode badge (TAPE/SHIMMER/SLICE/GLITCH/PINGPONG),
 * slice grid, animated playheads, and DJ filter tilt.
 * Drag X: loop start offset · Drag Y: loop window length.
 */
public final class CreativeLooperMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private static final String[] MODE_LABELS = { "TAPE", "SHIMMER", "SLICE", "GLITCH", "PINGPONG" };
    private static final Color[] MODE_COLORS = {
        new Color(0xD9, 0xA1, 0x36), // Tape amber
        new Color(0x8B, 0x5C, 0xF6), // Shimmer violet
        new Color(0x3A, 0xA6, 0x6E), // Slice emerald
        new Color(0xE0, 0x52, 0x63), // Glitch crimson
        new Color(0x3B, 0x82, 0xD6)  // PingPong blue
    };

    private double head1 = 0.0;
    private double head2 = 0.0;
    private double ppDir1 = 1.0;
    private double ppDir2 = 1.0;
    private boolean dragging = false;

    public CreativeLooperMicroGraph(IAxoObjectInstance obj) {
        super(obj, 176, 68);
        setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        setToolTipText("Drag X: loop start · Drag Y: loop window");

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
    private ParameterInstanceFrac32 pWindow() { return findFracParam("window"); }
    private ParameterInstanceFrac32 pChaos()  { return findFracParam("chaos"); }
    private ParameterInstanceFrac32 pSpeed()  { return findFracParam("speed"); }
    private ParameterInstanceFrac32 pFilter() { return findFracParam("filter"); }

    private int readIntParam(String name, int fallback) {
        for (axoloti.patch.object.parameter.ParameterInstanceInt32 p : getAllIntParams()) {
            if (p.getName() != null && p.getName().equalsIgnoreCase(name)) {
                Object v = p.getValue();
                if (v instanceof Number) return ((Number) v).intValue();
            }
        }
        return fallback;
    }

    private void updateFromMouse(int mx, int my) {
        double nx = Math.max(0.0, Math.min(0.98, (mx - 6.0) / Math.max(10.0, getWidth() - 12.0)));
        double ny = Math.max(0.02, Math.min(1.0, 1.0 - (my - 6.0) / Math.max(10.0, getHeight() - 12.0)));
        setNorm(pStart(), nx);
        setNorm(pWindow(), ny);
        repaint();
    }

    @Override
    public boolean tick(double dtSeconds) {
        int mode = Math.max(0, Math.min(4, readIntParam("mode", 0)));
        double speedNorm = getNorm(pSpeed(), 0.5) * 2.0 - 1.0;
        double speed = Math.abs(speedNorm) < 0.03 ? 1.0 : Math.pow(2.0, speedNorm);
        boolean rev = getBoolParam("reverse");
        boolean frz = getBoolParam("freeze");
        double chaos = getNorm(pChaos(), 0.3);
        double win = Math.max(0.04, getNorm(pWindow(), 1.0));

        if (!frz) {
            double step = dtSeconds * 0.42 * speed / win;
            if (mode == 4) { // PingPong
                head1 += step * ppDir1;
                if (head1 >= 1.0) { head1 = 1.0; ppDir1 = -1.0; }
                else if (head1 <= 0.0) { head1 = 0.0; ppDir1 = 1.0; }
                head2 += step * (1.0 + chaos * 0.12) * ppDir2;
                if (head2 >= 1.0) { head2 = 1.0; ppDir2 = -1.0; }
                else if (head2 <= 0.0) { head2 = 0.0; ppDir2 = 1.0; }
            } else {
                head1 = (head1 + (rev ? -step : step) + 1.0) % 1.0;
                double ratio = (chaos > 0.72) ? 1.5 : 2.0;
                head2 = (head2 + (rev ? -step : step) * ratio + 1.0) % 1.0;
            }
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
        int mode = Math.max(0, Math.min(4, readIntParam("mode", 0)));
        double start = getNorm(pStart(), 0.0);
        double win = Math.max(0.02, getNorm(pWindow(), 1.0));
        double chaos = getNorm(pChaos(), 0.3);
        double filt = getNorm(pFilter(), 0.5) * 2.0 - 1.0;
        boolean frz = getBoolParam("freeze");
        boolean rev = getBoolParam("reverse");

        Color modeCol = MODE_COLORS[mode];
        float midY = y + h * 0.54f;

        // Pseudo-waveform backdrop
        g2.setStroke(STROKE_CURVE_THIN);
        g2.setColor(withAlpha(theme.getGraphGridColor(), 150));
        int bars = Math.max(24, (int) (w / 3));
        for (int i = 0; i < bars; i++) {
            float u = (float) i / (bars - 1);
            float bx = x + u * w;
            float amp = (float) (0.18 + 0.55 * Math.abs(Math.sin(u * 13.7 + 0.4) * Math.cos(u * 5.3)));
            float bh = amp * (h * 0.36f);
            g2.draw(new Line2D.Float(bx, midY - bh, bx, midY + bh));
        }

        // Active loop window highlight
        float wx = x + (float) start * w;
        float ww = Math.min(w - (wx - x), (float) win * w);
        g2.setColor(withAlpha(modeCol, 42));
        g2.fill(new Rectangle2D.Float(wx, y + 12f, ww, h - 14f));
        g2.setColor(withAlpha(modeCol, 180));
        g2.draw(new Rectangle2D.Float(wx, y + 12f, ww, h - 14f));

        // Slice grid markers in Slice/Glitch mode
        if ((mode == 2 || mode == 3) && chaos > 0.04) {
            int nSlices = (chaos > 0.55) ? 16 : 8;
            g2.setStroke(STROKE_GRID);
            g2.setColor(withAlpha(modeCol, 95));
            for (int s = 1; s < nSlices; s++) {
                float sx = wx + ((float) s / nSlices) * ww;
                g2.draw(new Line2D.Float(sx, y + 14f, sx, y + h - 3f));
            }
        }

        // Secondary playhead (Shimmer or PingPong R)
        if ((mode == 1 && chaos > 0.02) || mode == 4) {
            float hx2 = wx + (float) head2 * ww;
            g2.setStroke(STROKE_DASHED);
            g2.setColor(withAlpha(modeCol, 200));
            g2.draw(new Line2D.Float(hx2, y + 13f, hx2, y + h - 2f));
        }

        // Primary playhead
        float hx1 = wx + (float) head1 * ww;
        g2.setStroke(STROKE_CURVE);
        g2.setColor(frz ? new Color(0x60, 0xD5, 0xFF) : modeCol);
        g2.draw(new Line2D.Float(hx1, y + 12f, hx1, y + h - 2f));

        // Filter tilt indicator bar along bottom
        if (Math.abs(filt) > 0.04) {
            float cx = x + w * 0.5f;
            float fw = (float) Math.abs(filt) * (w * 0.48f);
            g2.setColor(filt < 0 ? new Color(0xE8, 0x8B, 0x35, 190) : new Color(0x5B, 0xC0, 0xEB, 190));
            g2.fill(new Rectangle2D.Float(filt < 0 ? cx - fw : cx, y + h - 3.5f, fw, 2.5f));
        }

        // Top status strip: mode badge + REV / FRZ tags
        g2.setFont(FONT_TINY);
        g2.setColor(modeCol);
        String badge = MODE_LABELS[mode] + (rev ? " · REV" : "") + (frz ? " · FRZ" : "");
        g2.drawString(badge, x + 3f, y + 9f);
    }
}
