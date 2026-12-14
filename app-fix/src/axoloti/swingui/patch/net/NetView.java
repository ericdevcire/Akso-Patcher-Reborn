package axoloti.swingui.patch.net;

import axoloti.abstractui.IAxoObjectInstanceView;
import axoloti.abstractui.IInletInstanceView;
import axoloti.abstractui.INetView;
import axoloti.abstractui.IOutletInstanceView;
import axoloti.patch.net.Net;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.inlet.InletInstance;
import axoloti.patch.object.outlet.OutletInstance;
import axoloti.preferences.Theme;
import axoloti.swingui.patch.PatchViewSwing;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.CubicCurve2D;
import java.beans.PropertyChangeEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;

/**
 * Akso Patcher Reborn — Smooth cubic Bezier patch cables with subtle glow on
 * selection/hover and refined semantic signal colors.
 */
public class NetView extends JComponent implements INetView {

    protected List<IOutletInstanceView> source = new ArrayList<>();
    protected List<IInletInstanceView> dest = new ArrayList<>();
    private boolean selected = false;

    private final Net net;
    private final PatchViewSwing patchView;

    public NetView(Net net, PatchViewSwing patchView) {
        this.patchView = patchView;
        this.net = net;
        initComponent();
    }

    private void initComponent() {
        setOpaque(false);
        updateSources();
        updateDests();
        updateBounds();
        if (!(this instanceof NetDragging)) {
            SwingUtilities.invokeLater(() -> {
                if (getParent() != null) {
                    updateBounds();
                    repaint();
                }
            });
        }
    }

    private void updateSources() {
        source.clear();
        for (OutletInstance i : net.getSources()) {
            IAxoObjectInstance o = i.getParent();
            if (o == null) {
                continue;
            }
            IAxoObjectInstanceView ov = patchView.findObjectInstanceView(o);
            if (ov == null) {
                continue;
            }
            for (IOutletInstanceView o2 : ov.getOutletInstanceViews()) {
                if (o2.getDModel() == i) {
                    source.add(o2);
                    break;
                }
            }
        }
    }

    private void updateDests() {
        dest.clear();
        for (InletInstance i : getDModel().getDestinations()) {
            IAxoObjectInstance o = i.getParent();
            if (o == null) {
                continue;
            }
            IAxoObjectInstanceView ov = patchView.findObjectInstanceView(o);
            if (ov == null) {
                continue;
            }
            for (IInletInstanceView o2 : ov.getInletInstanceViews()) {
                if (o2.getDModel() == i) {
                    dest.add(o2);
                    break;
                }
            }
        }
    }

    @Override
    public void setSelected(boolean selected) {
        if (this.selected == selected) {
            return;
        }
        this.selected = selected;
        for (IOutletInstanceView i : source) {
            i.setHighlighted(selected);
        }
        for (IInletInstanceView i : dest) {
            i.setHighlighted(selected);
        }
        repaint();
    }

    @Override
    public boolean getSelected() {
        return selected;
    }

    PatchViewSwing getPatchView() {
        return patchView;
    }

    private static final float[] DASH = {3.f, 4.f};
    private static final Stroke STROKE_GLOW = new BasicStroke(5.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke STROKE_VALID_SELECTED = new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke STROKE_VALID_DESELECTED = new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke STROKE_BROKEN_SELECTED = new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 0, DASH, 0.f);
    private static final Stroke STROKE_BROKEN_DESELECTED = new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 0, DASH, 0.f);

    private final CubicCurve2D.Float curve = new CubicCurve2D.Float();

    private void configureCurve(float x1, float y1, float x2, float y2) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dist = (float) Math.hypot(dx, dy);
        float tangent = Math.min(120f, Math.max(28f, dist * 0.38f));
        // Gentle downward sag when cable loops backwards (right-to-left)
        float sag = dx < 0 ? Math.min(48f, Math.abs(dx) * 0.14f + 16f) : Math.min(12f, dist * 0.03f);
        float cx1 = x1 + tangent;
        float cy1 = y1 + sag;
        float cx2 = x2 - tangent;
        float cy2 = y2 + sag;
        curve.setCurve(x1, y1, cx1, cy1, cx2, cy2, x2, y2);
    }

    @Override
    public void updateBounds() {
        int min_y = Integer.MAX_VALUE;
        int min_x = Integer.MAX_VALUE;
        int max_y = Integer.MIN_VALUE;
        int max_x = Integer.MIN_VALUE;

        for (IInletInstanceView i : dest) {
            if (i == null) {
                throw new Error("IIoletInstanceView");
            }
            Point p1 = i.getJackLocInCanvas();
            min_x = Math.min(min_x, p1.x);
            min_y = Math.min(min_y, p1.y);
            max_x = Math.max(max_x, p1.x);
            max_y = Math.max(max_y, p1.y);
        }
        for (IOutletInstanceView i : source) {
            if (i == null) {
                throw new Error("IIoletInstanceView");
            }
            Point p1 = i.getJackLocInCanvas();
            min_x = Math.min(min_x, p1.x);
            min_y = Math.min(min_y, p1.y);
            max_x = Math.max(max_x, p1.x);
            max_y = Math.max(max_y, p1.y);
        }
        if (min_x == Integer.MAX_VALUE) {
            return;
        }
        int padX = 100;
        int padTop = 18;
        int padBottom = 64;
        Rectangle pbounds = getBounds();
        setBounds(min_x - padX, min_y - padTop,
                Math.max(1, (max_x - min_x) + padX * 2),
                Math.max(1, (max_y - min_y) + padTop + padBottom));
        Rectangle b2 = pbounds.union(getBounds());
        if (getParent() != null) {
            getParent().repaint(5, b2.x, b2.y, b2.width, b2.height);
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        paint1(g);
    }

    void paint1(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            Point p0;
            Color baseColor;
            boolean valid = getDModel().isValidNet();
            if (valid) {
                baseColor = getDModel().getDataType().getColor();
                p0 = source.isEmpty() ? new Point(10, 10) : source.get(0).getJackLocInCanvas();
            } else {
                baseColor = getDModel().getDataType() != null
                        ? getDModel().getDataType().getColor()
                        : Theme.getCurrentTheme().Cable_Default;
                if (!source.isEmpty()) {
                    p0 = source.get(0).getJackLocInCanvas();
                } else if (!dest.isEmpty()) {
                    p0 = dest.get(0).getJackLocInCanvas();
                } else {
                    p0 = new Point(0, 0);
                }
            }

            Color lineColor = selected
                    ? baseColor
                    : new Color(baseColor.getRed(), baseColor.getGreen(), baseColor.getBlue(), 205);
            Color glowColor = new Color(baseColor.getRed(), baseColor.getGreen(), baseColor.getBlue(), 52);

            Point from = SwingUtilities.convertPoint(patchView.layers, p0, this);
            for (IInletInstanceView i : dest) {
                Point to = SwingUtilities.convertPoint(patchView.layers, i.getJackLocInCanvas(), this);
                drawStyledWire(g2, from.x, from.y, to.x, to.y, valid, lineColor, glowColor);
            }
            for (IOutletInstanceView i : source) {
                Point to = SwingUtilities.convertPoint(patchView.layers, i.getJackLocInCanvas(), this);
                if (to.x != from.x || to.y != from.y) {
                    drawStyledWire(g2, from.x, from.y, to.x, to.y, valid, lineColor, glowColor);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    void drawStyledWire(Graphics2D g2, float x1, float y1, float x2, float y2,
            boolean valid, Color lineColor, Color glowColor) {
        configureCurve(x1, y1, x2, y2);
        if (selected) {
            g2.setStroke(STROKE_GLOW);
            g2.setColor(glowColor);
            g2.draw(curve);
        }
        if (valid) {
            g2.setStroke(selected ? STROKE_VALID_SELECTED : STROKE_VALID_DESELECTED);
        } else {
            g2.setStroke(selected ? STROKE_BROKEN_SELECTED : STROKE_BROKEN_DESELECTED);
        }
        g2.setColor(lineColor);
        g2.draw(curve);
    }

    @Override
    public List<IInletInstanceView> getInletViews() {
        return Collections.unmodifiableList(dest);
    }

    @Override
    public List<IOutletInstanceView> getOutletViews() {
        return Collections.unmodifiableList(source);
    }

    @Override
    public void modelPropertyChange(PropertyChangeEvent evt) {
        if (Net.NET_SOURCES.is(evt)) {
            updateSources();
            updateBounds();
            repaint();
            if (!(this instanceof NetDragging)) {
                SwingUtilities.invokeLater(() -> {
                    if (getParent() != null) {
                        updateBounds();
                        repaint();
                    }
                });
            }
        } else if (Net.NET_DESTINATIONS.is(evt)) {
            updateDests();
            updateBounds();
            repaint();
            if (!(this instanceof NetDragging)) {
                SwingUtilities.invokeLater(() -> {
                    if (getParent() != null) {
                        updateBounds();
                        repaint();
                    }
                });
            }
        }
    }

    @Override
    public Net getDModel() {
        return net;
    }

    @Override
    public void dispose() {
    }
}
