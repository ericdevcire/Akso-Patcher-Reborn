package axoloti.swingui.patch.net;

import axoloti.abstractui.IInletInstanceView;
import axoloti.abstractui.IIoletInstanceView;
import axoloti.abstractui.IOutletInstanceView;
import axoloti.patch.net.Net;
import axoloti.preferences.Theme;
import axoloti.swingui.patch.PatchViewSwing;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import javax.swing.SwingUtilities;

/**
 * Akso Patcher Reborn — Smooth cubic Bezier cable dragging with glowing cursor tip.
 */
public class NetDragging extends NetView {

    public NetDragging(Net net, PatchViewSwing patchView) {
        super(net, patchView);
    }

    private Point p0;

    public void setDragPoint(Point p0) {
        this.p0 = p0;
        PatchViewSwing pv = getPatchView();
        if (pv != null) {
            Rectangle r = new Rectangle(p0.x, p0.y, 1, 1);
            pv.scrollTo(r);
        }
        updateBounds();
        repaint();
    }

    @Override
    void paint1(Graphics g) {
        if (p0 == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            Color c = getDModel().getDataType() != null
                    ? getDModel().getDataType().getColor()
                    : Theme.getCurrentTheme().Component_Illuminated;
            Color glow = new Color(c.getRed(), c.getGreen(), c.getBlue(), 60);

            Point drag = SwingUtilities.convertPoint(getPatchView().layers, p0, this);
            for (IIoletInstanceView i : getOutletViews()) {
                Point p1 = SwingUtilities.convertPoint(getPatchView().layers, i.getJackLocInCanvas(), this);
                drawStyledWire(g2, p1.x, p1.y, drag.x, drag.y, true, c, glow);
            }
            for (IIoletInstanceView i : getInletViews()) {
                Point p1 = SwingUtilities.convertPoint(getPatchView().layers, i.getJackLocInCanvas(), this);
                drawStyledWire(g2, drag.x, drag.y, p1.x, p1.y, true, c, glow);
            }

            // Crisp cursor endpoint dot
            g2.setColor(glow);
            g2.fill(new Ellipse2D.Float(drag.x - 5.5f, drag.y - 5.5f, 11f, 11f));
            g2.setColor(c);
            g2.fill(new Ellipse2D.Float(drag.x - 2.6f, drag.y - 2.6f, 5.2f, 5.2f));
        } finally {
            g2.dispose();
        }
    }

    @Override
    public void removeNotify() {
        java.awt.Container parent = getParent();
        Rectangle oldBounds = getBounds();
        super.removeNotify();
        if (parent != null && oldBounds.width > 0 && oldBounds.height > 0) {
            parent.repaint(oldBounds.x, oldBounds.y, oldBounds.width, oldBounds.height);
        }
    }

    @Override
    public void updateBounds() {
        int min_y = Integer.MAX_VALUE;
        int min_x = Integer.MAX_VALUE;
        int max_y = Integer.MIN_VALUE;
        int max_x = Integer.MIN_VALUE;

        if (p0 != null) {
            min_x = p0.x;
            max_x = p0.x;
            min_y = p0.y;
            max_y = p0.y;
        }
        for (IInletInstanceView i : getInletViews()) {
            Point p1 = i.getJackLocInCanvas();
            min_x = Math.min(min_x, p1.x);
            min_y = Math.min(min_y, p1.y);
            max_x = Math.max(max_x, p1.x);
            max_y = Math.max(max_y, p1.y);
        }
        for (IOutletInstanceView i : getOutletViews()) {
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
        int padTop = 24;
        int padBottom = 64;
        Rectangle pbounds = getBounds();
        setBounds(min_x - padX, min_y - padTop,
                Math.max(1, (max_x - min_x) + padX * 2),
                Math.max(1, (max_y - min_y) + padTop + padBottom));
        java.awt.Container parent = getParent();
        if (parent != null) {
            Rectangle b2 = (pbounds.width > 0 && pbounds.height > 0)
                    ? pbounds.union(getBounds())
                    : getBounds();
            parent.repaint(b2.x, b2.y, b2.width, b2.height);
        }
    }
}
