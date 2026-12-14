package axoloti.swingui.patch;

import axoloti.abstractui.PatchViewportView;
import axoloti.preferences.Theme;
import axoloti.utils.Constants;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;

/**
 * Akso Patcher Reborn — Minimalist architectural dot-grid canvas with smooth
 * XY trackpad / mouse-wheel scrolling and viewport pan helpers.
 */
public class PatchLayeredPane extends JLayeredPane implements PatchViewportView {

    private static final double WHEEL_UNIT_PIXELS = 18.0;
    private static final double WHEEL_BLOCK_PIXELS = 140.0;

    private double wheelAccumX = 0.0;
    private double wheelAccumY = 0.0;
    private Runnable onViewportResized;

    public void setOnViewportResized(Runnable r) {
        this.onViewportResized = r;
    }

    public PatchLayeredPane() {
        super();
        setOpaque(true);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        axoloti.live.host.HostLivePatchBinder.attach(this);
        if (onViewportResized != null) {
            SwingUtilities.invokeLater(onViewportResized);
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Rectangle clip = g2.getClipBounds();
            if (clip == null) {
                clip = new Rectangle(0, 0, getWidth(), getHeight());
            }
            Theme theme = Theme.getCurrentTheme();
            // Fill canvas background
            g2.setColor(getBackground());
            g2.fillRect(clip.x, clip.y, clip.width, clip.height);

            // Subtle architectural dot grid aligned to Akso's X/Y grid
            int stepX = Math.max(12, Constants.X_GRID);
            int stepY = Math.max(12, Constants.Y_GRID);
            int startX = (clip.x / stepX) * stepX;
            int startY = (clip.y / stepY) * stepY;
            int endX = clip.x + clip.width;
            int endY = clip.y + clip.height;

            g2.setColor(theme.getCanvasDotColor());
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            for (int y = startY; y <= endY; y += stepY) {
                for (int x = startX; x <= endX; x += stepX) {
                    g2.fillRect(x, y, 1, 1);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    public JViewport getEnclosingViewport() {
        return (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, this);
    }

    public boolean canPanX() {
        JViewport vp = getEnclosingViewport();
        if (vp == null) {
            return false;
        }
        return vp.getViewSize().width > vp.getExtentSize().width;
    }

    public boolean canPanY() {
        JViewport vp = getEnclosingViewport();
        if (vp == null) {
            return false;
        }
        return vp.getViewSize().height > vp.getExtentSize().height;
    }

    public boolean canPan() {
        return canPanX() || canPanY();
    }

    public Point getViewPosition() {
        JViewport vp = getEnclosingViewport();
        return vp != null ? vp.getViewPosition() : new Point(0, 0);
    }

    public void setViewPositionClamped(int x, int y) {
        JViewport vp = getEnclosingViewport();
        if (vp == null) {
            return;
        }
        Dimension viewSize = vp.getViewSize();
        Dimension extentSize = vp.getExtentSize();
        int maxX = Math.max(0, viewSize.width - extentSize.width);
        int maxY = Math.max(0, viewSize.height - extentSize.height);
        int cx = Math.max(0, Math.min(maxX, x));
        int cy = Math.max(0, Math.min(maxY, y));
        Point cur = vp.getViewPosition();
        if (cur.x != cx || cur.y != cy) {
            vp.setViewPosition(new Point(cx, cy));
        }
    }

    public void panBy(int dx, int dy) {
        if (dx == 0 && dy == 0) {
            return;
        }
        JViewport vp = getEnclosingViewport();
        if (vp == null) {
            return;
        }
        Point cur = vp.getViewPosition();
        setViewPositionClamped(cur.x + dx, cur.y + dy);
    }

    private void handleMouseWheel(MouseWheelEvent e) {
        double rotation = e.getPreciseWheelRotation();
        if (rotation == 0.0) {
            rotation = e.getWheelRotation();
        }
        if (rotation == 0.0) {
            return;
        }

        double pixels;
        if (e.getScrollType() == MouseWheelEvent.WHEEL_BLOCK_SCROLL) {
            pixels = rotation * WHEEL_BLOCK_PIXELS;
        } else {
            int units = Math.max(1, e.getScrollAmount());
            pixels = rotation * units * WHEEL_UNIT_PIXELS;
        }

        if (e.isShiftDown()) {
            if (!canPanX()) {
                wheelAccumX = 0.0;
                return;
            }
            wheelAccumX += pixels;
            int dx = (int) wheelAccumX;
            if (dx != 0) {
                wheelAccumX -= dx;
                panBy(dx, 0);
            }
        } else {
            if (!canPanY()) {
                wheelAccumY = 0.0;
                return;
            }
            wheelAccumY += pixels;
            int dy = (int) wheelAccumY;
            if (dy != 0) {
                wheelAccumY -= dy;
                panBy(0, dy);
            }
        }
        e.consume();
    }

    @Override
    public JComponent getComponent() {
        return this;
    }

    @Override
    public double getViewScale() {
        return 1.0f;
    }

    @Override
    public JScrollPane getScrollPane() {
        JScrollPane sp = new JScrollPane() {
            @Override
            public void setWheelScrollingEnabled(boolean handleWheel) {
                // Keep Swing's default BasicScrollPaneUI wheel handler disabled;
                // PatchLayeredPane handles smooth XY trackpad and wheel panning directly.
                super.setWheelScrollingEnabled(false);
            }
        };
        sp.setWheelScrollingEnabled(false);
        sp.getHorizontalScrollBar().setUnitIncrement(Constants.X_GRID * 2);
        sp.getHorizontalScrollBar().setBlockIncrement(Constants.X_GRID * 10);
        sp.getVerticalScrollBar().setUnitIncrement(Constants.Y_GRID * 2);
        sp.getVerticalScrollBar().setBlockIncrement(Constants.Y_GRID * 10);
        sp.addMouseWheelListener(new MouseWheelListener() {
            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                handleMouseWheel(e);
            }
        });
        sp.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (onViewportResized != null) {
                    onViewportResized.run();
                }
            }
        });
        return sp;
    }

    @Override
    public void zoomIn() {
        throw new RuntimeException("Zoom not supported in Swing GUI");
    }

    @Override
    public void zoomOut() {
        throw new RuntimeException("Zoom not supported in Swing GUI");
    }

    @Override
    public void zoomDefault() {
        throw new RuntimeException("Zoom not supported in Swing GUI");
    }
}
