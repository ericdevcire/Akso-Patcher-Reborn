package axoloti.swingui.patch.object.graph;

import axoloti.live.host.AutomationModulator;
import axoloti.live.patch.PatchViewLive;
import axoloti.patch.PatchModel;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.attribute.AttributeInstance;
import axoloti.patch.object.attribute.AttributeInstanceString;
import axoloti.patch.object.parameter.ParameterInstance;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.preferences.Theme;
import axoloti.swingui.animation.UiAnimator;
import axoloti.swingui.components.control.ACtrlComponent;
import axoloti.swingui.patch.object.AxoObjectInstanceViewAbstract;
import axoloti.swingui.patch.object.parameter.ParameterInstanceView;
import axoloti.utils.Constants;
import java.awt.AWTEvent;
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
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.JComponent;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;

/**
 * Host-side multi-target parameter automation recorder & looper for
 * REBORN/ctrl/automation (0% extra STM32H7 Core RAM/CPU).
 *
 * - Drag the "+ Target" pill onto any knob in the patch to add a track row.
 * - Click the red dot on a row to Arm; moving the target control starts Recording;
 *   releasing the control (or clicking the red dot again) stops Recording and starts Looping.
 * - A green ring around the target knob shows live playback (red while armed/rec).
 * - Moving the target knob during playback smoothly shifts its delta/base value.
 * - Two compact mini-knobs (Amp & Offset) per row shape the loop in real time.
 */
public final class AutomationMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private static final int WIDTH = 246;
    private static final float TOP_BAR_H = 22f;
    private static final float ROW_H = 28f;
    private static final int MAX_SAMPLES = 1800; // ~30s at 60 Hz
    private static final Stroke STROKE_MINI_ARC = new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    private enum TrackState { IDLE, ARMED, RECORDING, PLAYING }

    private static final class AutoTrack {
        final ParameterInstanceFrac32 param;
        ACtrlComponent ctrl;
        final String label;

        TrackState state = TrackState.IDLE;
        final List<Double> deltas = new ArrayList<>(); // normalized delta relative to baseNorm
        double baseNorm = 0.0;
        double lastObservedNorm = 0.0;
        double playPos = 0.0; // index in deltas

        double speed = 0.5;  // 0.0 .. 1.0 (0.5 = 1.0x, range 0.25x .. 4.0x)
        double amp = 1.0;    // 0.0 .. 2.0
        double offset = 0.0; // -0.5 .. +0.5

        final Rectangle2D.Float recRect = new Rectangle2D.Float();
        final Rectangle2D.Float spdRect = new Rectangle2D.Float();
        final Rectangle2D.Float ampRect = new Rectangle2D.Float();
        final Rectangle2D.Float offRect = new Rectangle2D.Float();
        final Rectangle2D.Float delRect = new Rectangle2D.Float();
        PropertyChangeListener adjEndListener;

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
                ctrl.putClientProperty("akso.auto.modNorm", null);
            } else if (state == TrackState.ARMED) {
                ctrl.putClientProperty("akso.auto.state", "ARM");
                ctrl.putClientProperty("akso.auto.modNorm", null);
            } else {
                ctrl.putClientProperty("akso.auto.state", null);
                ctrl.putClientProperty("akso.auto.modNorm", null);
            }
            ctrl.repaint();
        }

        void clearRing() {
            AutomationModulator.clear(param);
            if (ctrl != null) {
                if (adjEndListener != null) {
                    ctrl.removePropertyChangeListener(ACtrlComponent.PROP_VALUE_ADJ_END, adjEndListener);
                    adjEndListener = null;
                }
                ctrl.putClientProperty("akso.auto.state", null);
                ctrl.putClientProperty("akso.auto.modNorm", null);
                ctrl.repaint();
            }
        }
    }

    private final List<AutoTrack> tracks = new ArrayList<>();
    private final Rectangle2D.Float targetBtnRect = new Rectangle2D.Float();
    private boolean draggingTarget = false;
    private boolean pickingTarget = false;
    private AWTEventListener pickListener = null;
    private AWTEventListener releaseListener = null;
    private ACtrlComponent hoveredTargetCtrl = null;
    private int dragTrackIdx = -1;
    private int dragKnobKind = 0; // 1 = amp, 2 = offset, 3 = speed
    private int dragStartY = 0;
    private double dragStartVal = 0.0;
    private double pulseClock = 0.0;
    private double bindRetryAccum = 0.0;
    private boolean restoredFromAttr = false;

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
                    if (pickingTarget) {
                        cancelPickMode();
                    } else {
                        draggingTarget = true;
                        setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
                    }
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
                    if (tr.spdRect.contains(mx, my)) {
                        if (e.getClickCount() == 2) {
                            tr.speed = 0.5;
                            saveToAttribute();
                            repaint();
                        } else {
                            dragTrackIdx = i;
                            dragKnobKind = 3;
                            dragStartY = e.getYOnScreen();
                            dragStartVal = tr.speed;
                        }
                        e.consume();
                        return;
                    }
                    if (tr.ampRect.contains(mx, my)) {
                        if (e.getClickCount() == 2) {
                            tr.amp = 1.0;
                            saveToAttribute();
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
                            saveToAttribute();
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
                    } else if (dragKnobKind == 3) {
                        tr.speed = Math.max(0.0, Math.min(1.0, dragStartVal + dy));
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
                    } else if (targetBtnRect.contains(e.getX(), e.getY())) {
                        // Clicked without dragging onto a knob -> enter Click-to-Pick mode
                        enterPickMode();
                    }
                    repaint();
                    e.consume();
                }
                if (dragTrackIdx >= 0) {
                    saveToAttribute();
                }
                dragTrackIdx = -1;
                dragKnobKind = 0;
            }
        };
        addMouseListener(ma);
        addMouseMotionListener(ma);
        releaseListener = event -> {
            if (!(event instanceof MouseEvent)) {
                return;
            }
            MouseEvent me = (MouseEvent) event;
            if (me.getID() != MouseEvent.MOUSE_RELEASED || draggingTarget || pickingTarget) {
                return;
            }
            boolean anyRecording = false;
            for (AutoTrack tr : tracks) {
                if (tr.state == TrackState.RECORDING) {
                    anyRecording = true;
                    break;
                }
            }
            if (!anyRecording) {
                return;
            }
            SwingUtilities.invokeLater(() -> {
                for (AutoTrack tr : tracks) {
                    if (tr.state == TrackState.RECORDING) {
                        finishRecording(tr);
                    }
                }
            });
        };
        Toolkit.getDefaultToolkit().addAWTEventListener(releaseListener, AWTEvent.MOUSE_EVENT_MASK);
        UiAnimator.register(this);
        SwingUtilities.invokeLater(this::loadFromAttribute);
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

    private void enterPickMode() {
        cancelPickMode();
        pickingTarget = true;
        Window win = SwingUtilities.getWindowAncestor(this);
        if (win != null) {
            win.setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        }
        pickListener = new AWTEventListener() {
            @Override
            public void eventDispatched(AWTEvent event) {
                if (!pickingTarget) {
                    return;
                }
                if (event instanceof KeyEvent) {
                    KeyEvent ke = (KeyEvent) event;
                    if (ke.getID() == KeyEvent.KEY_PRESSED && ke.getKeyCode() == KeyEvent.VK_ESCAPE) {
                        cancelPickMode();
                        repaint();
                    }
                    return;
                }
                if (event instanceof MouseEvent) {
                    MouseEvent me = (MouseEvent) event;
                    if (me.getID() == MouseEvent.MOUSE_MOVED) {
                        ParameterInstanceView piv = findParamViewAt(me.getLocationOnScreen());
                        ACtrlComponent nextCtrl = (piv != null && piv.getDModel() instanceof ParameterInstanceFrac32)
                                ? piv.getControlComponent() : null;
                        if (nextCtrl != hoveredTargetCtrl) {
                            clearHoverHighlight();
                            hoveredTargetCtrl = nextCtrl;
                            if (hoveredTargetCtrl != null && hoveredTargetCtrl.getClientProperty("akso.auto.state") == null) {
                                hoveredTargetCtrl.putClientProperty("akso.auto.state", "PLAY");
                                hoveredTargetCtrl.repaint();
                            }
                        }
                    } else if (me.getID() == MouseEvent.MOUSE_PRESSED && me.getButton() == MouseEvent.BUTTON1) {
                        Point sp = me.getLocationOnScreen();
                        // Ignore clicks back on our own button (handled by mousePressed)
                        if (isShowing()) {
                            Point local = new Point(sp);
                            SwingUtilities.convertPointFromScreen(local, AutomationMicroGraph.this);
                            if (targetBtnRect.contains(local.x, local.y)) {
                                return;
                            }
                        }
                        ParameterInstanceView piv = findParamViewAt(sp);
                        cancelPickMode();
                        if (piv != null && piv.getDModel() instanceof ParameterInstanceFrac32) {
                            addTarget((ParameterInstanceFrac32) piv.getDModel(), piv.getControlComponent());
                            me.consume();
                        }
                        repaint();
                    }
                }
            }
        };
        Toolkit.getDefaultToolkit().addAWTEventListener(
                pickListener,
                AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK | AWTEvent.KEY_EVENT_MASK);
        repaint();
    }

    private void cancelPickMode() {
        pickingTarget = false;
        clearHoverHighlight();
        if (pickListener != null) {
            try {
                Toolkit.getDefaultToolkit().removeAWTEventListener(pickListener);
            } catch (Throwable ignored) {
            }
            pickListener = null;
        }
        Window win = SwingUtilities.getWindowAncestor(this);
        if (win != null) {
            win.setCursor(Cursor.getDefaultCursor());
        }
    }

    /**
     * Recursively searches all visible ParameterInstanceViews in the patch window
     * by screen coordinates. Unlike SwingUtilities.getDeepestComponentAt(), this
     * bypasses transparent overlay layers (cables / selection) in PatchLayeredPane.
     */
    private ParameterInstanceView findParamViewAt(Point screenPt) {
        Window win = SwingUtilities.getWindowAncestor(this);
        if (win == null || screenPt == null) {
            return null;
        }
        Container root = (win instanceof javax.swing.RootPaneContainer)
                ? ((javax.swing.RootPaneContainer) win).getContentPane()
                : win;
        return searchParamView(root, screenPt);
    }

    private ParameterInstanceView searchParamView(Container container, Point screenPt) {
        if (container == null || !container.isShowing()) {
            return null;
        }
        Component[] children = container.getComponents();
        for (int i = 0; i < children.length; i++) {
            Component c = children[i];
            if (!c.isVisible() || !c.isShowing()) {
                continue;
            }
            if (c instanceof ParameterInstanceView) {
                ParameterInstanceView piv = (ParameterInstanceView) c;
                if (containsScreenPoint(piv, screenPt)
                        && piv.getDModel() != null
                        && piv.getDModel().getObjectInstance() != obj
                        && piv.getDModel() instanceof ParameterInstanceFrac32) {
                    return piv;
                }
                continue;
            }
            if (c instanceof Container) {
                if (!containsScreenPoint(c, screenPt)) {
                    continue;
                }
                ParameterInstanceView found = searchParamView((Container) c, screenPt);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean containsScreenPoint(Component c, Point screenPt) {
        try {
            Point loc = c.getLocationOnScreen();
            int x = screenPt.x - loc.x;
            int y = screenPt.y - loc.y;
            return x >= 0 && y >= 0 && x < c.getWidth() && y < c.getHeight();
        } catch (Throwable ex) {
            return false;
        }
    }

    private void attachControl(AutoTrack tr, ACtrlComponent ctrl) {
        if (ctrl == null || tr.ctrl == ctrl) {
            return;
        }
        tr.ctrl = ctrl;
        tr.adjEndListener = evt -> {
            if (tr.state == TrackState.RECORDING) {
                SwingUtilities.invokeLater(() -> {
                    if (tr.state == TrackState.RECORDING) {
                        finishRecording(tr);
                    }
                });
            } else if (tr.state == TrackState.ARMED) {
                double cur = getNorm(tr.param, tr.baseNorm);
                tr.baseNorm = cur;
                tr.lastObservedNorm = cur;
            }
        };
        ctrl.addPropertyChangeListener(ACtrlComponent.PROP_VALUE_ADJ_END, tr.adjEndListener);
        tr.updateRing();
    }

    private ACtrlComponent findControlForParam(ParameterInstanceFrac32 targetParam) {
        Window win = SwingUtilities.getWindowAncestor(this);
        if (win == null || targetParam == null) {
            return null;
        }
        Container root = (win instanceof javax.swing.RootPaneContainer)
                ? ((javax.swing.RootPaneContainer) win).getContentPane()
                : win;
        return searchControlForParam(root, targetParam);
    }

    private ACtrlComponent searchControlForParam(Container container, ParameterInstanceFrac32 targetParam) {
        if (container == null) {
            return null;
        }
        Component[] children = container.getComponents();
        for (int i = 0; i < children.length; i++) {
            Component c = children[i];
            if (c instanceof ParameterInstanceView) {
                ParameterInstanceView piv = (ParameterInstanceView) c;
                if (piv.getDModel() == targetParam) {
                    return piv.getControlComponent();
                }
                continue;
            }
            if (c instanceof Container) {
                ACtrlComponent found = searchControlForParam((Container) c, targetParam);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void bindMissingControls() {
        for (AutoTrack tr : tracks) {
            if (tr.ctrl == null) {
                ACtrlComponent c = findControlForParam(tr.param);
                if (c != null) {
                    attachControl(tr, c);
                }
            }
        }
    }

    private AttributeInstanceString<?> findDataAttribute() {
        if (obj == null || obj.getAttributeInstances() == null) {
            return null;
        }
        for (AttributeInstance<?> a : obj.getAttributeInstances()) {
            if ("data".equals(a.getName()) && a instanceof AttributeInstanceString) {
                return (AttributeInstanceString<?>) a;
            }
        }
        return null;
    }

    private static String encodeToken(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '%' || ch == '|' || ch == '\n' || ch == '\r') {
                sb.append('%');
                String hex = Integer.toHexString(ch).toUpperCase(Locale.US);
                if (hex.length() < 2) {
                    sb.append('0');
                }
                sb.append(hex);
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static String decodeToken(String s) {
        if (s == null || s.indexOf('%') < 0) {
            return s == null ? "" : s;
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '%' && i + 2 < s.length()) {
                try {
                    int code = Integer.parseInt(s.substring(i + 1, i + 3), 16);
                    sb.append((char) code);
                    i += 2;
                    continue;
                } catch (NumberFormatException ignored) {
                }
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    private void saveToAttribute() {
        AttributeInstanceString<?> attr = findDataAttribute();
        if (attr == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        if (!tracks.isEmpty()) {
            sb.append("v1");
            for (AutoTrack tr : tracks) {
                String objName = tr.param.getObjectInstance() != null
                        && tr.param.getObjectInstance().getInstanceName() != null
                        ? tr.param.getObjectInstance().getInstanceName()
                        : "";
                String pName = tr.param.getName() != null ? tr.param.getName() : "";
                sb.append('\n')
                        .append(encodeToken(objName)).append('|')
                        .append(encodeToken(pName)).append('|')
                        .append(String.format(Locale.US, "%.4f", tr.speed)).append('|')
                        .append(String.format(Locale.US, "%.4f", tr.amp)).append('|')
                        .append(String.format(Locale.US, "%.4f", tr.offset)).append('|')
                        .append(tr.state == TrackState.PLAYING ? '1' : '0').append('|');
                for (int i = 0; i < tr.deltas.size(); i++) {
                    if (i > 0) {
                        sb.append(',');
                    }
                    sb.append(Math.round(tr.deltas.get(i) * 10000.0));
                }
            }
        }
        String serialized = sb.toString();
        String existing = attr.getValue();
        if (serialized.equals(existing == null ? "" : existing)) {
            return;
        }
        try {
            attr.getController().changeValue(serialized);
        } catch (Throwable ex) {
            attr.setValue(serialized);
        }
    }

    private void loadFromAttribute() {
        if (restoredFromAttr) {
            return;
        }
        AttributeInstanceString<?> attr = findDataAttribute();
        if (attr == null) {
            restoredFromAttr = true;
            return;
        }
        String raw = attr.getValue();
        if (raw == null || raw.trim().isEmpty()) {
            restoredFromAttr = true;
            return;
        }
        PatchModel patch = obj != null ? obj.getParent() : null;
        if (patch == null || patch.getObjectInstances() == null) {
            return;
        }
        restoredFromAttr = true;
        String[] lines = raw.split("\\r?\\n");
        if (lines.length < 2 || !"v1".equals(lines[0].trim())) {
            return;
        }
        boolean addedAny = false;
        for (int li = 1; li < lines.length; li++) {
            String line = lines[li].trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = line.split("\\|", -1);
            if (parts.length < 7) {
                continue;
            }
            String objName = decodeToken(parts[0]);
            String pName = decodeToken(parts[1]);
            ParameterInstanceFrac32 param = findParamInPatch(patch, objName, pName);
            if (param == null) {
                continue;
            }
            boolean exists = false;
            for (AutoTrack existing : tracks) {
                if (existing.param == param) {
                    exists = true;
                    break;
                }
            }
            if (exists) {
                continue;
            }
            AutoTrack tr = new AutoTrack(param, null, objName + "." + pName);
            try {
                tr.speed = Math.max(0.0, Math.min(1.0, Double.parseDouble(parts[2])));
                tr.amp = Math.max(0.0, Math.min(2.0, Double.parseDouble(parts[3])));
                tr.offset = Math.max(-0.5, Math.min(0.5, Double.parseDouble(parts[4])));
            } catch (NumberFormatException ignored) {
            }
            boolean wasPlaying = "1".equals(parts[5]);
            if (!parts[6].isEmpty()) {
                String[] vals = parts[6].split(",");
                int lim = Math.min(vals.length, MAX_SAMPLES);
                for (int vi = 0; vi < lim; vi++) {
                    try {
                        tr.deltas.add(Integer.parseInt(vals[vi]) / 10000.0);
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            tr.state = (wasPlaying && tr.deltas.size() > 2) ? TrackState.PLAYING : TrackState.IDLE;
            ACtrlComponent ctrl = findControlForParam(param);
            if (ctrl != null) {
                attachControl(tr, ctrl);
            }
            tracks.add(tr);
            addedAny = true;
        }
        if (addedAny) {
            updatePreferredHeight();
        }
    }

    private ParameterInstanceFrac32 findParamInPatch(PatchModel patch, String objName, String pName) {
        for (IAxoObjectInstance inst : patch.getObjectInstances()) {
            if (inst == null || inst == obj) {
                continue;
            }
            if (objName.equals(inst.getInstanceName()) && inst.getParameterInstances() != null) {
                for (ParameterInstance pi : inst.getParameterInstances()) {
                    if (pi instanceof ParameterInstanceFrac32 && pName.equals(pi.getName())) {
                        return (ParameterInstanceFrac32) pi;
                    }
                }
            }
        }
        return null;
    }

    private void addTarget(ParameterInstanceFrac32 param, ACtrlComponent ctrl) {
        for (AutoTrack tr : tracks) {
            if (tr.param == param) {
                if (tr.state == TrackState.IDLE || tr.state == TrackState.PLAYING) {
                    toggleTrackRecord(tr);
                }
                return;
            }
        }
        String objName = param.getObjectInstance() != null && param.getObjectInstance().getInstanceName() != null
                ? param.getObjectInstance().getInstanceName()
                : "obj";
        String pName = param.getName() != null ? param.getName() : "p";
        String label = objName + "." + pName;
        AutoTrack tr = new AutoTrack(param, null, label);
        tr.state = TrackState.ARMED;
        attachControl(tr, ctrl);
        tracks.add(tr);
        updatePreferredHeight();
        saveToAttribute();
    }

    private void removeTrack(int idx) {
        if (idx < 0 || idx >= tracks.size()) {
            return;
        }
        AutoTrack tr = tracks.remove(idx);
        tr.clearRing();
        updatePreferredHeight();
        saveToAttribute();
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
            AutomationModulator.clear(tr.param);
            tr.state = TrackState.ARMED;
            tr.deltas.clear();
            tr.baseNorm = getNorm(tr.param, 0.0);
            tr.lastObservedNorm = tr.baseNorm;
            tr.playPos = 0.0;
        } else if (tr.state == TrackState.ARMED) {
            // Cancel arm -> back to idle (or play if existing)
            tr.state = tr.deltas.size() > 2 ? TrackState.PLAYING : TrackState.IDLE;
        } else if (tr.state == TrackState.RECORDING) {
            finishRecording(tr);
            return;
        }
        tr.updateRing();
        repaint();
    }

    private void finishRecording(AutoTrack tr) {
        double curNorm = getNorm(tr.param, tr.baseNorm);
        if (tr.deltas.size() < MAX_SAMPLES) {
            tr.deltas.add(curNorm - tr.baseNorm);
        }
        // Stop recording -> restore knob to baseNorm once, then animate green ring only!
        if (tr.deltas.size() > 2) {
            setNorm(tr.param, tr.baseNorm);
            tr.state = TrackState.PLAYING;
            tr.playPos = 0.0;
            tr.lastObservedNorm = tr.baseNorm;
            if (!getBoolParam("run")) {
                setBoolParam(true, "run");
            }
        } else {
            tr.state = TrackState.IDLE;
        }
        tr.updateRing();
        saveToAttribute();
        repaint();
    }

    @Override
    public boolean tick(double dtSeconds) {
        pulseClock += dtSeconds * 5.0;
        if (!restoredFromAttr) {
            loadFromAttribute();
        }
        if (tracks.isEmpty()) {
            return draggingTarget || pickingTarget;
        }

        boolean anyMissingCtrl = false;
        for (AutoTrack tr : tracks) {
            if (tr.ctrl == null) {
                anyMissingCtrl = true;
                break;
            }
        }
        if (anyMissingCtrl) {
            bindRetryAccum += dtSeconds;
            if (bindRetryAccum >= 0.25) {
                bindRetryAccum = 0.0;
                bindMissingControls();
            }
        }

        boolean running = getBoolParam("run");
        double globalSpeedNorm = getNorm(findFracParam("speed"), 0.5); // 0.5 = 1.0x
        double globalSpeedMult = Math.pow(4.0, (globalSpeedNorm - 0.5) * 2.0); // 0.25x .. 4.0x
        boolean dirty = draggingTarget || pickingTarget;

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
                    finishRecording(tr);
                }
            } else if (tr.state == TrackState.PLAYING && !tr.deltas.isEmpty()) {
                // Keep the knob stationary under full user control; baseNorm always tracks user's knob!
                tr.baseNorm = curNorm;
                if (running) {
                    dirty = true;
                    double trackSpeedMult = Math.pow(4.0, (tr.speed - 0.5) * 2.0);
                    tr.playPos = (tr.playPos + dtSeconds * 60.0 * globalSpeedMult * trackSpeedMult) % tr.deltas.size();
                    int idx = (int) tr.playPos;
                    int next = (idx + 1) % tr.deltas.size();
                    double frac = tr.playPos - idx;
                    double d = tr.deltas.get(idx) * (1.0 - frac) + tr.deltas.get(next) * frac;
                    double modNorm = Math.max(0.0, Math.min(1.0, curNorm + tr.offset + d * tr.amp));

                    // Animate ONLY the green modulation overlay on the target control
                    if (tr.ctrl != null) {
                        tr.ctrl.putClientProperty("akso.auto.state", "PLAY");
                        tr.ctrl.putClientProperty("akso.auto.modNorm", modNorm);
                        tr.ctrl.repaint();
                    }

                    // Apply live modulation to DSP (Host Live + Core Live) without moving the UI knob
                    double min = tr.param.getMin();
                    double max = tr.param.getMax();
                    double modAkso = min + modNorm * (max - min);
                    AutomationModulator.setModulatedAkso(tr.param, modAkso);
                    PatchViewLive.sendModulatedParam(tr.param, modAkso);
                } else {
                    AutomationModulator.clear(tr.param);
                    if (tr.ctrl != null && tr.ctrl.getClientProperty("akso.auto.modNorm") != null) {
                        tr.ctrl.putClientProperty("akso.auto.modNorm", null);
                        tr.ctrl.repaint();
                    }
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
        cancelPickMode();
        if (releaseListener != null) {
            try {
                Toolkit.getDefaultToolkit().removeAWTEventListener(releaseListener);
            } catch (Throwable ignored) {
            }
            releaseListener = null;
        }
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
        boolean activeTarget = draggingTarget || pickingTarget;
        g2.setColor(activeTarget
                ? withAlpha(theme.Cable_Int32, 55)
                : theme.Object_TitleBar_Background);
        g2.fill(pill);
        g2.setStroke(STROKE_GRID);
        g2.setColor(activeTarget ? theme.Cable_Int32 : theme.Object_Border_Unselected);
        g2.draw(pill);

        g2.setFont(Constants.FONT.deriveFont(9.0f));
        FontMetrics fm = g2.getFontMetrics();
        String btnTxt = draggingTarget ? "Drop on knob…" : (pickingTarget ? "Click a knob…" : "⊕ Target");
        g2.setColor(activeTarget ? theme.Cable_Int32 : theme.Object_TitleBar_Foreground);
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
        float curveW = w - 22f - 78f;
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

        // 3. Three mini-knobs: Speed (S), Amp (A) & Offset (O)
        float spdX = x + w - 74f;
        float ampX = x + w - 54f;
        float offX = x + w - 34f;
        tr.spdRect.setRect(spdX, y + 2f, 19f, h - 4f);
        tr.ampRect.setRect(ampX, y + 2f, 19f, h - 4f);
        tr.offRect.setRect(offX, y + 2f, 19f, h - 4f);
        paintMiniKnob(g2, tr.spdRect, tr.speed, true, "S", theme);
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
