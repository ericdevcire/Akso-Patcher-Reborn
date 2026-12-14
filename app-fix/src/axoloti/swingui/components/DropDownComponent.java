package axoloti.swingui.components;

import axoloti.preferences.Theme;
import axoloti.utils.Constants;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.LinkedList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;

/**
 * Akso Patcher Reborn — Clean pill-styled dropdown selector.
 */
public class DropDownComponent extends JComponent {

    public interface DDCListener {
        void selectionChanged();
    }

    private int selectedIndex;
    private List<String> items;
    private final List<DDCListener> listeners = new LinkedList<>();

    public DropDownComponent(List<String> items) {
        selectedIndex = 0;
        this.items = items;
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        initComponent(items);
    }

    private void initComponent(List<String> items) {
        setItems(items);
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (isEnabled()) {
                    doPopup();
                }
            }
        });
    }

    public void setItems(List<String> items) {
        this.items = items;
        FontRenderContext frc = new FontRenderContext(null, true, true);
        int maxWidth = 24;
        if (items != null) {
            for (String s : items) {
                if (s != null && !s.isEmpty()) {
                    TextLayout tl = new TextLayout(s, Constants.FONT, frc);
                    Rectangle2D r = tl.getBounds();
                    if (maxWidth < r.getWidth()) {
                        maxWidth = (int) Math.ceil(r.getWidth());
                    }
                }
            }
        }
        Dimension d = new Dimension(maxWidth + 18, 17);
        setSize(d);
        setPreferredSize(d);
        setMinimumSize(d);
        setMaximumSize(new Dimension(5000, 17));
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            Theme t = Theme.getCurrentTheme();
            float w = getWidth() - 1f;
            float h = getHeight() - 1f;
            RoundRectangle2D.Float pill = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, 4f, 4f);
            g2.setColor(isEnabled() ? t.getGraphBackground() : t.Object_Default_Background);
            g2.fill(pill);
            g2.setStroke(new BasicStroke(1.0f));
            g2.setColor(t.Object_Border_Unselected);
            g2.draw(pill);

            g2.setFont(Constants.FONT);
            g2.setColor(isEnabled() ? t.Component_Primary : t.getMutedTextColor());
            if (items != null && selectedIndex >= 0 && selectedIndex < items.size()) {
                String label = items.get(selectedIndex);
                FontMetrics fm = g2.getFontMetrics();
                int ty = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(label, 5, ty);
            }

            // Crisp small chevron on the right
            float cx = w - 7f;
            float cy = h * 0.5f;
            Path2D.Float chev = new Path2D.Float();
            chev.moveTo(cx - 2.4f, cy - 1.2f);
            chev.lineTo(cx, cy + 1.5f);
            chev.lineTo(cx + 2.4f, cy - 1.2f);
            g2.setColor(t.getMutedTextColor());
            g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(chev);
        } finally {
            g2.dispose();
        }
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public void setSelectedItem(String selection) {
        if (items == null) {
            return;
        }
        int index = items.indexOf(selection);
        if (index >= 0 && selectedIndex != index) {
            selectedIndex = index;
            repaint();
        }
    }

    public String getSelectedItem() {
        if (items != null && selectedIndex >= 0 && selectedIndex < items.size()) {
            return items.get(selectedIndex);
        }
        return null;
    }

    public int getItemCount() {
        return items != null ? items.size() : 0;
    }

    public String getItemAt(int i) {
        return items.get(i);
    }

    private void doPopup() {
        if (items == null) {
            return;
        }
        JPopupMenu p = new JPopupMenu();
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            JMenuItem mi = new JMenuItem(items.get(i));
            mi.setFont(Constants.FONT);
            mi.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    if (selectedIndex != idx) {
                        selectedIndex = idx;
                        repaint();
                        for (DDCListener l : listeners) {
                            l.selectionChanged();
                        }
                    }
                }
            });
            p.add(mi);
        }
        p.show(this, 0, getHeight());
    }

    public void addItemListener(DDCListener ddcl) {
        listeners.add(ddcl);
    }
}
