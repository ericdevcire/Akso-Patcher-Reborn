package axoloti.swingui.components;

import axoloti.preferences.Theme;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import javax.swing.JComponent;

/**
 * Akso Patcher Reborn — Crisp 3-line hamburger menu icon in the node header.
 */
public class PopupIcon extends JComponent {

    public interface PopupIconListener {
        void showPopup();
    }

    private PopupIconListener pl;
    private boolean hovered = false;

    private static final Dimension DIM = new Dimension(14, 14);
    private static final Stroke STROKE = new BasicStroke(1.25f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    public PopupIcon() {
        setMinimumSize(DIM);
        setPreferredSize(DIM);
        setMaximumSize(DIM);
        setSize(DIM);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (pl != null) {
                    pl.showPopup();
                }
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                hovered = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hovered = false;
                repaint();
            }
        });
    }

    public void setPopupIconListener(PopupIconListener pl) {
        this.pl = pl;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Theme t = Theme.getCurrentTheme();
            g2.setColor(hovered ? t.Component_Illuminated : t.getMutedTextColor());
            g2.setStroke(STROKE);
            float x0 = 3.0f;
            float x1 = getWidth() - 3.0f;
            float cy = getHeight() * 0.5f;
            g2.draw(new Line2D.Float(x0, cy - 3.0f, x1, cy - 3.0f));
            g2.draw(new Line2D.Float(x0, cy, x1, cy));
            g2.draw(new Line2D.Float(x0, cy + 3.0f, x1, cy + 3.0f));
        } finally {
            g2.dispose();
        }
    }
}
