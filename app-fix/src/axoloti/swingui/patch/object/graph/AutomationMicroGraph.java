package axoloti.swingui.patch.object.graph;

import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.parameter.ParameterInstance;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.preferences.Theme;
import axoloti.swingui.animation.UiAnimator;
import axoloti.swingui.components.control.ACtrlComponent;
import axoloti.swingui.patch.object.AxoObjectInstanceViewAbstract;
import axoloti.swingui.patch.object.parameter.ParameterInstanceView;
import axoloti.utils.Constants;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Stroke;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;

/**
 * Host-side multi-target parameter automation recorder & looper for
 * aksofix/ctrl/automation (0% extra STM32H7 Core RAM/CPU).
 *
 * - Drag the "+ Target" pill onto any knob in the patch to add a track row.
 * - Click the red dot on a row to Arm; moving the target control starts Recording;
 *   clicking the red dot again stops Recording and starts Looping.
 * - A green ring around the target knob shows live playback (red while armed/rec).
 * - Moving the target knob during playback smoothly shifts its delta/base value.
 * - Two compact mini-knobs (Amp & Offset) per row shape the loop in real time.
 */
public final class AutomationMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private static final int WIDTH = 224;
    private static final float TOP_BAR_H = 22f;
    private static final float ROW_H = 28f;
    private static final int MAX_SAMPLES = 1800; // ~30s at 60 Hz
    private static final Stroke STROKE_MINI_ARC = new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    private enum TrackState { IDLE, ARMED, RECORDING, PLAYING }

    private static final class AutoTrack {
        final ParameterInstanceFrac32 param;
        final ACtrlComponent ctrl;
        final String label;

        TrackState state = TrackState.IDLE;
        final List<Double> deltas = new ArrayList<>(); // normalized delta relative to baseNorm
        double baseNorm = 0.0;
        double lastObservedNorm = 0.0;
        double lastWrittenNorm = Double.NaN;
        double playPos = 0.0; // index in deltas

        double amp = 1.0;    // 0.0 .. 2.0
        double offset = 0.0; // -0.5 .. +0.5

        final Rectangle2D.Float recRect = new Rectangle2D.Float();
        final Rectangle2D.Float ampRect = new Rectangle2D.Float();
        final Rectangle2D.Float offRect = new Rectangle2D.Float();
        final Rectangle2D.Float delRect = new Rectangle2D.Float();

        AutoTrack(ParameterInstanceFrac32 param, ACtrlComponent ctrl, String label) {
            this.param = param;
            this.ctrl = ctrl;
            this.label = label;
            this.baseNorm = getNorm(param, 0.0);
            this.lastObservedNorm = this.baseNorm;
        }

        void updateRing() {
            if (ctrl == null) {
                return;
            }
            if (state == TrackState.PLAYING) {
                ctrl.putClientProperty("akso.auto.state", "PLAY");
            } else if (state == TrackState.RECORDING) {
                ctrl.putClientProperty("akso.auto.state", "REC");
            } else if (state == TrackState.ARMED) {
                ctrl.putClientProperty("akso.auto.state", "ARM");
            } else {
                ctrl.putClientProperty("akso.auto.state", null);
            }
            ctrl.repaint();
        }

        void clearRing() {
            if (ctrl != null) {
                ctrl.putClientProperty("akso.auto.state", null);
                ctrl.repaint();
            }
        }
    }

    private final List<AutoTrack> tracks = new ArrayList<>();
    private final Rectangle2D.Float targetBtnRect = new Rectangle2D.Float();
    private boolean draggingTarget = false;
    private ACtrlComponent hoveredTargetCtrl = null;
    private int dragTrackIdx = -1;
    private int dragKnobKind = 0; // 1 = amp, 2 = offset
    private int dragStartY = 0;
    private double dragStartVal = 0.0;
    private double pulseClock = 0.0;

    public AutomationMicroGraph(IAxoObjectInstance obj) {
        super(obj, WIDTH, 54);
        setToolTipText("Drag '+ Target' onto any knob · Click red dot to Arm/Rec/Loop · Drag A/O mini-knobs");

        MouseAdapter ma = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() != MouseEvent.BUTTON1) {
                    return;
                }
                int mx = e.getX();
                int my = e.getY();

                if (targetBtnRect.contains(mx, my)) {
                    draggingTarget = true;
                    setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
                    repaint();
                    e.consume();
                    return;
                }

                for (int i = 0; i < tracks.size(); i++) {
                    AutoTrack tr = tracks.get(i);
                    if (tr.recRect.contains(mx, my)) {
                        toggleTrackRecord(tr);
                        e.consume();
                        return;
                    }
                    if (tr.delRect.contains(mx, my)) {
                        removeTrack(i);
                        e.consume();
                        return;
                    }
                    if (tr.ampRect.contains(mx, my)) {
                        if (e.getClickCount() == 2) {
                            tr.amp = 1.0;
                            repaint();
                        } else {
                            dragTrackIdx = i;
                            dragKnobKind = 1;
                            dragStartY = e.getYOnScreen();
                            dragStartVal = tr.amp;
                        }
                        e.consume();
                        return;
                    }
                    if (tr.offRect.contains(mx, my)) {
                        if (e.getClickCount() == 2) {
                            tr.offset = 0.0;
                            repaint();
                        } else {
                            dragTrackIdx = i;
                            dragKnobKind = 2;
                            dragStartY = e.getYOnScreen();
                            dragStartVal = tr.offset;
                        }
                        e.consume();
                        return;
                    }
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (draggingTarget) {
                    ParameterInstanceView piv = findParamViewAt(e.getLocationOnScreen());
                    ACtrlComponent nextCtrl = (piv != null && piv.getDModel() instanceof ParameterInstanceFrac32)
                            ? piv.getControlComponent()
                            : null;
                    if (nextCtrl != hoveredTargetCtrl) {
                        clearHoverHighlight();
                        hoveredTargetCtrl = nextCtrl;
                        if (hoveredTargetCtrl != null && hoveredTargetCtrl.getClientProperty("akso.auto.state") == null) {
                            hoveredTargetCtrl.putClientProperty("akso.auto.state", "PLAY");
                            hoveredTargetCtrl.repaint();
                        }
                    }
                    e.consume();
                    return;
                }
                if (dragTrackIdx >= 0 && dragTrackIdx < tracks.size()) {
                    AutoTrack tr = tracks.get(dragTrackIdx);
                    double dy = (dragStartY - e.getYOnScreen()) / 80.0;
                    if (dragKnobKind == 1) {
                        tr.amp = Math.max(0.0, Math.min(2.0, dragStartVal + dy * 2.0));
                    } else if (dragKnobKind == 2) {
                        tr.offset = Math.max(-0.5, Math.min(0.5, dragStartVal + dy));
                    }
                    repaint();
                    e.consume();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (draggingTarget) {
                    clearHoverHighlight();
                    draggingTarget = false;
                    setCursor(Cursor.getDefaultCursor());
                    ParameterInstanceView piv = findParamViewAt(e.getLocationOnScreen());
                    if (piv != null && piv.getDModel() instanceof ParameterInstanceFrac32) {
                        addTarget((ParameterInstanceFrac32) piv.getDModel(), piv.getControlComponent());
                    }
                    repaint();
                    e.consume();
                }
                dragTrackIdx = -1;
                dragKnobKind = 0;
            }
        };
        addMouseListener(ma);
        addMouseMotionListener(ma);
        UiAnimator.register(this);
    }

    private void clearHoverHighlight() {
        if (hoveredTargetCtrl != null) {
            // Only clear if not owned by an active track
            boolean owned = false;
            for (AutoTrack tr : tracks) {
                if (tr.ctrl == hoveredTargetCtrl) {
                    owned = true;
                    tr.updateRing();
                    break;
                }
            }
            if (!owned) {
                hoveredTargetCtrl.putClientProperty("akso.auto.state", null);
                hoveredTargetCtrl.repaint();
            }
            hoveredTargetCtrl = null;
        }
    }

    private ParameterInstanceView findParamViewAt(Point screenPt) {
        Window win = SwingUtilities.getWindowAncestor(this);
        if (win == null) {
            return null;
        }
        Container content = (win instanceof javax.swing.RootPaneContainer)
                ? ((javax.swing.RootPaneContainer) win).getContentPane()
                : win;
        Point pt = new Point(screenPt);
        SwingUtilities.convertPointFromScreen(pt, content);
        Component c = SwingUtilities.getDeepestComponentAt(content, pt.x, pt.y);
        if (c == null) {
            return null;
        }
        ParameterInstanceView piv = (ParameterInstanceView) SwingUtilities.getAncestorOfClass(
                ParameterInstanceView.class, c);
        if (piv == null || piv.getDModel() == null) {
            return null;
        }
        // Prevent targeting the automation module's own parameters
        if (piv.getDModel().getObjectInstance() == obj) {
            return null;
        }
        return piv;
    }

    private void addTarget(ParameterInstanceFrac32 param, ACtrlComponent ctrl) {
        for (AutoTrack tr : tracks) {
            if (tr.param == param) {
                return;
            }
        }
        String objName = param.getObjectInstance() != null && param.getObjectInstance().getInstanceName() != null
                ? param.getObjectInstance().getInstanceName()
                : "obj";
        String pName = param.getName() != null ? param.getName() : "p";
        String label = objName + "." + pName;
        AutoTrack tr = new AutoTrack(param, ctrl, label);
        tracks.add(tr);
        updatePreferredHeight();
    }

    private void removeTrack(int idx) {
        if (idx < 0 || idx >= tracks.size()) {
            return;
        }
        AutoTrack tr = tracks.remove(idx);
        tr.clearRing();
        updatePreferredHeight();
    }

    private void updatePreferredHeight() {
        int h = (int) (TOP_BAR_H + Math.max(1, tracks.size()) * ROW_H + 6);
        Dimension d = new Dimension(WIDTH, h);
        setPreferredSize(d);
        setMinimumSize(d);
        setMaximumSize(new Dimension(Short.MAX_VALUE, h));
        revalidate();
        AxoObjectInstanceViewAbstract node = (AxoObjectInstanceViewAbstract) SwingUtilities.getAncestorOfClass(
                AxoObjectInstanceViewAbstract.class, this);
        if (node != null) {
            node.resizeToGrid();
        }
        repaint();
    }

    private void toggleTrackRecord(AutoTrack tr) {
        if (tr.state == TrackState.IDLE || tr.state == TrackState.PLAYING) {
            // Arm for recording
            tr.state = TrackState.ARMED;
            tr.deltas.clear();
            tr.baseNorm = getNorm(tr.param, 0.0);
            tr.lastObservedNorm = tr.baseNorm;
            tr.lastWrittenNorm = Double.NaN;
            tr.playPos = 0.0;
        } else if (tr.state == TrackState.ARMED) {
            // Cancel arm -> back to idle (or play if existing)
            tr.state = tr.deltas.size() > 2 ? TrackState.PLAYING : TrackState.IDLE;
        } else if (tr.state == TrackState.RECORDING) {
            // Stop recording -> immediately loop!
            if (tr.deltas.size() > 2) {
                tr.state = TrackState.PLAYING;
                tr.playPos = 0.0;
                tr.lastWrittenNorm = getNorm(tr.param, tr.baseNorm);
                if (!getBoolParam("run")) {
                    setBoolParam(true, "run");
                }
            } else {
                tr.state = TrackState.IDLE;
            }
        }
        tr.updateRing();
        repaint();
    }

    @Override
    public boolean tick(double dtSeconds) {
        pulseClock += dtSeconds * 5.0;
        if (tracks.isEmpty()) {
            return draggingTarget;
        }

        boolean running = getBoolParam("run");
        double speedNorm = getNorm(findFracParam("speed"), 0.5); // 0.5 = 1.0x
        double speedMult = Math.pow(4.0, (speedNorm - 0.5) * 2.0); // 0.25x .. 4.0x
        boolean dirty = draggingTarget;

        for (AutoTrack tr : tracks) {
            double curNorm = getNorm(tr.param, tr.baseNorm);

            if (tr.state == TrackState.ARMED) {
                dirty = true;
                if (Math.abs(curNorm - tr.lastObservedNorm) > 0.0025) {
                    tr.state = TrackState.RECORDING;
                    tr.baseNorm = tr.lastObservedNorm;
                    tr.deltas.clear();
                    tr.deltas.add(0.0);
                    tr.deltas.add(curNorm - tr.baseNorm);
                    tr.updateRing();
                }
            } else if (tr.state == TrackState.RECORDING) {
                dirty = true;
                if (tr.deltas.size() < MAX_SAMPLES) {
                    tr.deltas.add(curNorm - tr.baseNorm);
                } else {
                    // Auto-loop at max length
                    tr.state = TrackState.PLAYING;
                    tr.playPos = 0.0;
                    tr.lastWrittenNorm = curNorm;
                    tr.updateRing();
                }
            } else if (tr.state == TrackState.PLAYING && !tr.deltas.isEmpty()) {
                // Detect live manual user delta adjustment on the target knob!
                if (!Double.isNaN(tr.lastWrittenNorm) && Math.abs(curNorm - tr.lastWrittenNorm) > 0.003) {
                    tr.baseNorm += (curNorm - tr.lastWrittenNorm);
                    tr.baseNorm = Math.max(-0.5, Math.min(1.5, tr.baseNorm));
                }
                if (running) {
                    dirty = true;
                    tr.playPos = (tr.playPos + dtSeconds * 60.0 * speedMult) % tr.deltas.size();
                    int idx = (int) tr.playPos;
                    int next = (idx + 1) % tr.deltas.size();
                    double frac = tr.playPos - idx;
                    double d = tr.deltas.get(idx) * (1.0 - frac) + tr.deltas.get(next) * frac;
                    double targetNorm = Math.max(0.0, Math.min(1.0, tr.baseNorm + tr.offset + d * tr.amp));
                    tr.lastWrittenNorm = targetNorm;
                    setNorm(tr.param, targetNorm);
                } else {
                    tr.lastWrittenNorm = curNorm;
                }
            }
            tr.lastObservedNorm = curNorm;
        }
        return dirty;
    }

    @Override
    public Component getComponent() {
        return this;
    }

    @Override
    public void dispose() {
        clearHoverHighlight();
        for (AutoTrack tr : tracks) {
            tr.clearRing();
        }
        tracks.clear();
        UiAnimator.unregister(this);
        super.dispose();
    }

    @Override
    protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
        // Top header bar with "+ Target" drag pill
        targetBtnRect.setRect(x + 4f, y + 3f, 92f, TOP_BAR_H - 6f);
        RoundRectangle2D.Float pill = new RoundRectangle2D.Float(
                targetBtnRect.x, targetBtnRect.y, targetBtnRect.width, targetBtnRect.height, 4f, 4f);
        g2.setColor(draggingTarget
                ? withAlpha(theme.Cable_Int32, 55)
                : theme.Object_TitleBar_Background);
        g2.fill(pill);
        g2.setStroke(STROKE_GRID);
        g2.setColor(draggingTarget ? theme.Cable_Int32 : theme.Object_Border_Unselected);
        g2.draw(pill);

        g2.setFont(Constants.FONT.deriveFont(9.0f));
        FontMetrics fm = g2.getFontMetrics();
        String btnTxt = draggingTarget ? "Drop on knob…" : "⊕ Drag Target";
        g2.setColor(draggingTarget ? theme.Cable_Int32 : theme.Object_TitleBar_Foreground);
        g2.drawString(btnTxt,
                targetBtnRect.x + (targetBtnRect.width - fm.stringWidth(btnTxt)) * 0.5f,
                targetBtnRect.y + (targetBtnRect.height - fm.getHeight()) * 0.5f + fm.getAscent());

        // Track count badge on top-right
        g2.setFont(Constants.FONT_MONO);
        FontMetrics fmMono = g2.getFontMetrics();
        String cntLbl = tracks.size() + (tracks.size() <= 1 ? " track" : " tracks");
        g2.setColor(theme.getMutedTextColor());
        g2.drawString(cntLbl, x + w - fmMono.stringWidth(cntLbl) - 5f,
                y + (TOP_BAR_H - fmMono.getHeight()) * 0.5f + fmMono.getAscent());

        float listY = y + TOP_BAR_H;
        g2.setStroke(STROKE_GRID);
        g2.setColor(theme.getGraphGridColor());
        g2.draw(new Line2D.Float(x, listY, x + w, listY));

        if (tracks.isEmpty()) {
            String hint = "Drag ⊕ onto any knob to automate";
            g2.setFont(Constants.FONT.deriveFont(8.5f));
            FontMetrics fh = g2.getFontMetrics();
            g2.setColor(theme.getMutedTextColor());
            g2.drawString(hint, x + (w - fh.stringWidth(hint)) * 0.5f,
                    listY + (h - TOP_BAR_H - fh.getHeight()) * 0.5f + fh.getAscent());
            return;
        }

        for (int i = 0; i < tracks.size(); i++) {
            AutoTrack tr = tracks.get(i);
            float ry = listY + i * ROW_H;
            if (i > 0) {
                g2.setStroke(STROKE_GRID);
                g2.setColor(theme.getGraphGridColor());
                g2.draw(new Line2D.Float(x + 2f, ry, x + w - 2f, ry));
            }
            paintTrackRow(g2, tr, x, ry, w, ROW_H, theme);
        }
    }

    private void paintTrackRow(Graphics2D g2, AutoTrack tr, float x, float y, float w, float h, Theme theme) {
        // 1. Red Rec / Arm button on the left
        float recCx = x + 11f;
        float recCy = y + h * 0.5f;
        tr.recRect.setRect(recCx - 7f, recCy - 7f, 14f, 14f);
        Color red = theme.Cable_Frac32Buffer;
        Color green = theme.Cable_Int32;

        if (tr.state == TrackState.ARMED) {
            int pulseA = (int) (90 + 110 * (0.5 + 0.5 * Math.sin(pulseClock * 2.0)));
            g2.setColor(withAlpha(red, pulseA));
            g2.fill(new Ellipse2D.Float(recCx - 5.5f, recCy - 5.5f, 11f, 11f));
            g2.setStroke(STROKE_CURVE_THIN);
            g2.setColor(red);
            g2.draw(new Ellipse2D.Float(recCx - 5.5f, recCy - 5.5f, 11f, 11f));
        } else if (tr.state == TrackState.RECORDING) {
            g2.setColor(withAlpha(red, 70));
            g2.fill(new Ellipse2D.Float(recCx - 6.5f, recCy - 6.5f, 13f, 13f));
            g2.setColor(red);
            g2.fill(new Ellipse2D.Float(recCx - 4.2f, recCy - 4.2f, 8.4f, 8.4f));
        } else if (tr.state == TrackState.PLAYING) {
            // Looping indicator: green outer ring + small red inner dot (click to re-arm)
            g2.setStroke(STROKE_CURVE);
            g2.setColor(green);
            g2.draw(new Ellipse2D.Float(recCx - 5.2f, recCy - 5.2f, 10.4f, 10.4f));
            g2.setColor(withAlpha(red, 175));
            g2.fill(new Ellipse2D.Float(recCx - 2.3f, recCy - 2.3f, 4.6f, 4.6f));
        } else {
            g2.setStroke(STROKE_CURVE_THIN);
            g2.setColor(withAlpha(red, 160));
            g2.draw(new Ellipse2D.Float(recCx - 4.5f, recCy - 4.5f, 9f, 9f));
            g2.setColor(withAlpha(red, 110));
            g2.fill(new Ellipse2D.Float(recCx - 2.2f, recCy - 2.2f, 4.4f, 4.4f));
        }

        // 2. Mini recorded curve + target name in the middle
        float curveX = x + 22f;
        float curveW = w - 22f - 58f;
        float curveY = y + 3f;
        float curveH = h - 6f;

        if (tr.deltas.size() > 2) {
            Path2D.Float path = new Path2D.Float();
            int n = tr.deltas.size();
            int steps = Math.min(n, 48);
            for (int i = 0; i < steps; i++) {
                int idx = (int) ((double) i / (steps - 1) * (n - 1));
                double v = Math.max(0.0, Math.min(1.0, tr.baseNorm + tr.offset + tr.deltas.get(idx) * tr.amp));
                float px = curveX + (float) ((double) i / (steps - 1) * curveW);
                float py = curveY + curveH - (float) (v * curveH);
                if (i == 0) { path.moveTo(px, py); } else { path.lineTo(px, py); }
            }
            g2.setStroke(STROKE_CURVE_THIN);
            g2.setColor(withAlpha(tr.state == TrackState.RECORDING ? red : green, 145));
            g2.draw(path);

            if (tr.state == TrackState.PLAYING) {
                float headX = curveX + (float) ((tr.playPos / n) * curveW);
                g2.setStroke(STROKE_GRID);
                g2.setColor(green);
                g2.draw(new Line2D.Float(headX, curveY, headX, curveY + curveH));
            }
        }

        // Target label
        g2.setFont(Constants.FONT_MONO.deriveFont(8.5f));
        FontMetrics fm = g2.getFontMetrics();
        String lbl = tr.label;
        while (lbl.length() > 4 && fm.stringWidth(lbl) > curveW - 2f) {
            lbl = lbl.substring(0, lbl.length() - 1);
        }
        g2.setColor(theme.Component_Primary);
        g2.drawString(lbl, curveX + 2f, y + fm.getAscent() + 2f);

        // 3. Two mini-knobs: Amp (A) & Offset (O)
        float ampX = x + w - 54f;
        float offX = x + w - 33f;
        tr.ampRect.setRect(ampX, y + 2f, 19f, h - 4f);
        tr.offRect.setRect(offX, y + 2f, 19f, h - 4f);
        paintMiniKnob(g2, tr.ampRect, tr.amp / 2.0, false, "A", theme);
        paintMiniKnob(g2, tr.offRect, tr.offset + 0.5, true, "O", theme);

        // 4. Delete '×' button
        float delX = x + w - 13f;
        tr.delRect.setRect(delX, y + 5f, 11f, h - 10f);
        g2.setFont(Constants.FONT.deriveFont(9.5f));
        g2.setColor(theme.getMutedTextColor());
        g2.drawString("×", delX + 2f, y + h * 0.5f + 3f);
    }

    private static void paintMiniKnob(Graphics2D g2, Rectangle2D.Float r, double norm,
            boolean bipolar, String tag, Theme theme) {
        double n = Math.max(0.0, Math.min(1.0, norm));
        float cx = r.x + r.width * 0.5f;
        float rad = 6.2f;
        float cy = r.y + rad + 1.5f;

        g2.setStroke(STROKE_MINI_ARC);
        g2.setColor(theme.Component_Mid_Light);
        g2.draw(new Arc2D.Float(cx - rad, cy - rad, rad * 2f, rad * 2f, 225f, -270f, Arc2D.OPEN));

        g2.setColor(theme.Component_Primary);
        if (bipolar) {
            float extent = (float) ((0.5 - n) * 270.0);
            if (Math.abs(extent) > 0.5f) {
                g2.draw(new Arc2D.Float(cx - rad, cy - rad, rad * 2f, rad * 2f, 90f, extent, Arc2D.OPEN));
            }
        } else {
            float extent = (float) (-n * 270.0);
            if (Math.abs(extent) > 0.5f) {
                g2.draw(new Arc2D.Float(cx - rad, cy - rad, rad * 2f, rad * 2f, 225f, extent, Arc2D.OPEN));
            }
        }

        g2.setFont(FONT_TINY);
        FontMetrics fm = g2.getFontMetrics();
        g2.setColor(theme.getMutedTextColor());
        g2.drawString(tag, cx - fm.stringWidth(tag) * 0.5f, r.y + r.height - 0.5f);
    }
}
