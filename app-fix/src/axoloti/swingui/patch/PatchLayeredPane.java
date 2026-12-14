package axoloti.swingui.patch;

import axoloti.abstractui.PatchViewportView;
import axoloti.preferences.Theme;
import axoloti.utils.Constants;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JScrollPane;

/**
 * Akso Patcher Reborn — Minimalist architectural dot-grid canvas.
 */
public class PatchLayeredPane extends JLayeredPane implements PatchViewportView {

    public PatchLayeredPane() {
        super();
        setOpaque(true);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        axoloti.live.host.HostLivePatchBinder.attach(this);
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
        return new JScrollPane();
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
