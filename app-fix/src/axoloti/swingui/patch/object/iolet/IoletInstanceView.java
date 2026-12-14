package axoloti.swingui.patch.object.iolet;

import axoloti.abstractui.IAxoObjectInstanceView;
import axoloti.abstractui.IInletInstanceView;
import axoloti.abstractui.IOutletInstanceView;
import axoloti.abstractui.PatchView;
import axoloti.datatypes.DataType;
import axoloti.mvc.FocusEdit;
import axoloti.patch.PatchController;
import axoloti.patch.net.Net;
import axoloti.patch.net.NetController;
import axoloti.patch.net.NetDrag;
import axoloti.patch.object.inlet.InletInstance;
import axoloti.patch.object.iolet.IoletInstance;
import axoloti.patch.object.outlet.OutletInstance;
import axoloti.swingui.components.LabelComponent;
import axoloti.swingui.mvc.ViewPanel;
import axoloti.swingui.patch.PatchViewSwing;
import axoloti.swingui.patch.net.NetDragging;
import axoloti.swingui.patch.object.AxoObjectInstanceViewAbstract;
import axoloti.swingui.patch.object.inlet.InletInstanceView;
import axoloti.swingui.patch.object.outlet.OutletInstanceView;
import java.awt.Component;
import java.awt.IllegalComponentStateException;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.beans.PropertyChangeEvent;
import javax.swing.JComponent;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

/**
 * Akso Patcher Reborn — Reliable magnetic-snap cable connections with widened
 * hit zones, live target highlighting, and ghost-cable prevention.
 */
public abstract class IoletInstanceView<T extends IoletInstance> extends ViewPanel<T> {

    private static final double SNAP_RADIUS = 20.0;
    private static final double DISCONNECT_MIN_DRAG = 14.0;

    protected final AxoObjectInstanceViewAbstract axoObj;
    protected LabelComponent label = new LabelComponent("");
    protected JComponent jack;

    private boolean saved_connected_state;
    private Point dragStartCanvas;

    public IoletInstanceView(T iolet, AxoObjectInstanceViewAbstract axoObj) {
        super(iolet);
        this.axoObj = axoObj;
        initComponents();
    }

    private void cleanupDragVisuals(PatchViewSwing pv) {
        if (dragtarget != null) {
            dragtarget.setHighlighted(false);
            dragtarget = null;
        }
        setHighlighted(false);
        if (dragnet != null) {
            dragnet.repaint();
            if (pv != null) {
                pv.selectionRectLayerPanel.remove(dragnet);
                pv.selectionRectLayerPanel.repaint();
            }
            dragnet = null;
        }
        dragStartCanvas = null;
    }

    private boolean isValidSnapTarget(PatchViewSwing pv, IoletInstanceView<?> candidate) {
        if (candidate == null || candidate == this) {
            return false;
        }
        boolean thisIsOutlet = (this instanceof OutletInstanceView);
        boolean candIsOutlet = (candidate instanceof OutletInstanceView);
        // Never connect outlet to outlet
        if (thisIsOutlet && candIsOutlet) {
            return false;
        }
        // For inlet-to-inlet fan-out, require that at least one inlet already has
        // a valid source outlet (prevents sourceless "ghost" nets).
        if (!thisIsOutlet && !candIsOutlet) {
            PatchController pc = pv.getDModel().getController();
            Net n1 = pc.getNetFromIolet(getDModel());
            Net n2 = pc.getNetFromIolet(candidate.getDModel());
            boolean n1HasSrc = (n1 != null && n1.getSources() != null && !n1.getSources().isEmpty());
            boolean n2HasSrc = (n2 != null && n2.getSources() != null && !n2.getSources().isEmpty());
            if (!n1HasSrc && !n2HasSrc) {
                return false;
            }
            // If both already belong to different nets, PatchController rejects it
            if (n1 != null && n2 != null) {
                return false;
            }
        }
        return true;
    }

    private boolean isTypeCompatible(IoletInstanceView<?> candidate) {
        try {
            DataType srcType;
            DataType dstType;
            if (this instanceof OutletInstanceView && candidate instanceof InletInstanceView) {
                srcType = getDModel().getDataType();
                dstType = candidate.getDModel().getDataType();
            } else if (this instanceof InletInstanceView && candidate instanceof OutletInstanceView) {
                srcType = candidate.getDModel().getDataType();
                dstType = getDModel().getDataType();
            } else {
                return true;
            }
            return srcType != null && dstType != null && srcType.isConvertableToType(dstType);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private IoletInstanceView<?> findSnapTarget(PatchViewSwing pv, Point pInCanvas) {
        if (pv == null || pInCanvas == null) {
            return null;
        }
        // 1. Direct component hit on an iolet row (jack + icon + label)
        Component c = pv.objectLayerPanel.findComponentAt(pInCanvas);
        while (c != null && !(c instanceof IoletInstanceView)) {
            c = c.getParent();
        }
        if (c instanceof IoletInstanceView) {
            IoletInstanceView<?> direct = (IoletInstanceView<?>) c;
            if (isValidSnapTarget(pv, direct)) {
                return direct;
            }
        }

        // 2. Magnetic proximity search within SNAP_RADIUS around all valid jacks
        IoletInstanceView<?> best = null;
        double bestScore = Double.MAX_VALUE;
        for (IAxoObjectInstanceView objView : pv.getObjectInstanceViews()) {
            if (objView == null) {
                continue;
            }
            // Check inlets
            if (objView.getInletInstanceViews() != null) {
                for (IInletInstanceView iv : objView.getInletInstanceViews()) {
                    if (iv instanceof IoletInstanceView) {
                        IoletInstanceView<?> cand = (IoletInstanceView<?>) iv;
                        if (!isValidSnapTarget(pv, cand)) {
                            continue;
                        }
                        Point jp = cand.getJackLocInCanvas();
                        double dist = jp.distance(pInCanvas);
                        if (dist <= SNAP_RADIUS) {
                            double score = dist - (isTypeCompatible(cand) ? 3.0 : 0.0);
                            if (score < bestScore) {
                                bestScore = score;
                                best = cand;
                            }
                        }
                    }
                }
            }
            // Check outlets (only useful when dragging from an inlet)
            if (this instanceof InletInstanceView && objView.getOutletInstanceViews() != null) {
                for (IOutletInstanceView ov : objView.getOutletInstanceViews()) {
                    if (ov instanceof IoletInstanceView) {
                        IoletInstanceView<?> cand = (IoletInstanceView<?>) ov;
                        if (!isValidSnapTarget(pv, cand)) {
                            continue;
                        }
                        Point jp = cand.getJackLocInCanvas();
                        double dist = jp.distance(pInCanvas);
                        if (dist <= SNAP_RADIUS) {
                            double score = dist - (isTypeCompatible(cand) ? 3.0 : 0.0);
                            if (score < bestScore) {
                                bestScore = score;
                                best = cand;
                            }
                        }
                    }
                }
            }
        }
        return best;
    }

    private void initComponents() {

        MouseAdapter mouseAdapter = new MouseAdapter() {

            @Override
            public void mousePressed(MouseEvent e) {
                PatchViewSwing pv = getPatchView();
                if (pv == null) {
                    // probably in object selector
                    e.consume();
                    return;
                }
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    cleanupDragVisuals(pv);
                    getPopup().show(IoletInstanceView.this, 0, getHeight() - 1);
                    e.consume();
                    return;
                }
                if (!SwingUtilities.isLeftMouseButton(e)) {
                    e.consume();
                    return;
                }

                cleanupDragVisuals(pv);
                setHighlighted(true);
                dragStartCanvas = getJackLocInCanvas();

                Net dnet = new NetDrag();
                NetController dragNetController = dnet.getController();
                dragtarget = null;
                saved_connected_state = model.getConnected();
                if (IoletInstanceView.this instanceof InletInstanceView) {
                    dragNetController.connectInlet((InletInstance) getDModel());
                } else {
                    dragNetController.connectOutlet((OutletInstance) getDModel());
                }
                dragnet = new NetDragging(dnet, pv);
                dragNetController.addView(dragnet);
                dragnet.setVisible(true);
                pv.selectionRectLayerPanel.removeAll();
                pv.selectionRectLayerPanel.add(dragnet);
                e.consume();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                PatchViewSwing pv = getPatchView();
                if (pv == null) {
                    e.consume();
                    return;
                }
                if (e.isPopupTrigger()) {
                    cleanupDragVisuals(pv);
                    getPopup().show(IoletInstanceView.this, 0, getHeight() - 1);
                    e.consume();
                    return;
                }
                if (dragnet == null) {
                    return;
                }

                Point pCanvas = SwingUtilities.convertPoint(IoletInstanceView.this, e.getPoint(), pv.objectLayerPanel);
                IoletInstanceView<?> target = findSnapTarget(pv, pCanvas);
                if (target == null && dragtarget != null && isValidSnapTarget(pv, dragtarget)) {
                    // Keep magnetic target if release was still near it
                    if (dragtarget.getJackLocInCanvas().distance(pCanvas) <= SNAP_RADIUS + 4.0) {
                        target = dragtarget;
                    }
                }
                Point startPt = dragStartCanvas;
                boolean savedState = saved_connected_state;

                try {
                    cleanupDragVisuals(pv);
                    getDModel().getController().changeConnected(savedState);
                    PatchController pc = pv.getDModel().getController();

                    if (target == null) {
                        // Only disconnect if the user actually dragged away from this jack
                        double moved = (startPt != null) ? startPt.distance(pCanvas) : DISCONNECT_MIN_DRAG;
                        Component c = pv.objectLayerPanel.findComponentAt(pCanvas);
                        while (c != null && !(c instanceof IoletInstanceView)) {
                            c = c.getParent();
                        }
                        if (IoletInstanceView.this != c && moved >= DISCONNECT_MIN_DRAG) {
                            if (IoletInstanceView.this instanceof InletInstanceView) {
                                pc.addMetaUndo("disconnect inlet", focusEdit);
                                pc.disconnect((InletInstance) getDModel());
                            } else {
                                pc.addMetaUndo("disconnect outlet", focusEdit);
                                pc.disconnect((OutletInstance) getDModel());
                            }
                            pv.updateAllNetBounds();
                        }
                    } else {
                        Net created = null;
                        if (IoletInstanceView.this instanceof InletInstanceView) {
                            if (target instanceof InletInstanceView) {
                                pc.addMetaUndo("connect", focusEdit);
                                created = pc.addConnection(
                                        (InletInstance) getDModel(),
                                        ((InletInstanceView) target).getDModel());
                            } else if (target instanceof OutletInstanceView) {
                                pc.addMetaUndo("connect", focusEdit);
                                created = pc.addConnection(
                                        (InletInstance) getDModel(),
                                        ((OutletInstanceView) target).getDModel());
                            }
                        } else if (IoletInstanceView.this instanceof OutletInstanceView) {
                            if (target instanceof InletInstanceView) {
                                pc.addMetaUndo("connect", focusEdit);
                                created = pc.addConnection(
                                        ((InletInstanceView) target).getDModel(),
                                        ((OutletInstanceView) IoletInstanceView.this).getDModel());
                            }
                        }
                        // Clean up any accidental sourceless net
                        if (created != null && (created.getSources() == null || created.getSources().isEmpty())) {
                            pc.delete(created);
                        }
                        pc.promoteOverloading(false);
                        pv.updateAllNetBounds();
                    }
                } finally {
                    cleanupDragVisuals(pv);
                    e.consume();
                }
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                setHighlighted(true);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (dragnet == null) {
                    setHighlighted(false);
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                PatchViewSwing pv = getPatchView();
                if (pv == null || dragnet == null) {
                    e.consume();
                    return;
                }
                Point p = SwingUtilities.convertPoint(IoletInstanceView.this, e.getPoint(), pv.objectLayerPanel);
                IoletInstanceView<?> target = findSnapTarget(pv, p);
                if (target != dragtarget) {
                    if (dragtarget != null) {
                        dragtarget.setHighlighted(false);
                    }
                    dragtarget = target;
                    if (dragtarget != null) {
                        dragtarget.setHighlighted(true);
                    }
                }
                if (dragtarget != null) {
                    dragnet.setDragPoint(dragtarget.getJackLocInCanvas());
                } else {
                    dragnet.setDragPoint(p);
                }
                e.consume();
            }

        };
        addMouseListener(mouseAdapter);
        addMouseMotionListener(mouseAdapter);
    }

    @Override
    public void removeNotify() {
        cleanupDragVisuals(getPatchView());
        super.removeNotify();
    }

    public AxoObjectInstanceViewAbstract getObjectInstanceView() {
        return axoObj;
    }

    private Point getJackCenterOffset() {
        if (jack == null) {
            return new Point(7, 7);
        }
        int w = jack.getWidth();
        int h = jack.getHeight();
        return new Point(w > 0 ? w / 2 : 7, h > 0 ? h / 2 : 7);
    }

    private Point getJackLocInCanvasHidden() {
        Point p1 = getJackCenterOffset();
        Component p = jack;
        while (p != null) {
            p1.x += p.getX();
            p1.y += p.getY();
            if (p == axoObj) {
                break;
            }
            p = p.getParent();
        }
        return p1;
    }

    public Point getJackLocInCanvas() {
        try {
            PatchViewSwing pv = getPatchView();
            if (pv == null) {
                return getJackLocInCanvasHidden();
            }
            if (!axoObj.isValid()) {
                axoObj.validate();
            }
            Point c = getJackCenterOffset();
            return SwingUtilities.convertPoint(jack, c.x, c.y, pv.layers);
        } catch (IllegalComponentStateException e) {
            return getJackLocInCanvasHidden();
        } catch (NullPointerException e) {
            return getJackLocInCanvasHidden();
        }
    }

    abstract protected JPopupMenu getPopup();

    public PatchViewSwing getPatchView() {
        return axoObj != null ? axoObj.getPatchView() : null;
    }

    private void scrollTo() {
        if (axoObj == null) {
            return;
        }
        PatchView pv = axoObj.getPatchView();
        if (pv == null) {
            return;
        }
        pv.scrollTo(this);
    }

    protected FocusEdit focusEdit = new FocusEdit() {

        @Override
        protected void focus() {
            scrollTo();
        }

    };

    protected NetDragging dragnet = null;
    protected IoletInstanceView dragtarget = null;

    @Override
    public void modelPropertyChange(PropertyChangeEvent evt) {
        if (InletInstance.NAME.is(evt)) {
            label.setText((String) evt.getNewValue());
            doLayout();
            axoObj.doLayout();
        } else if (InletInstance.DESCRIPTION.is(evt)) {
            String s = (String) evt.getNewValue();
            if ((s != null) && (s.isEmpty())) {
                s = null;
            }
            setToolTipText(s);
        }
    }

    public abstract void setHighlighted(boolean highlighted);

    @Override
    public T getDModel() {
        return model;
    }
}
