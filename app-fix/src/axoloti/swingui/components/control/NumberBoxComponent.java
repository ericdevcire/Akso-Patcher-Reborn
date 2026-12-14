package axoloti.swingui.components.control;

import axoloti.preferences.Theme;
import axoloti.realunits.NativeToReal;
import axoloti.utils.Constants;
import axoloti.utils.KeyUtils;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

/**
 * Akso Patcher Reborn — Clean rounded NumberBox readable in both Light & Dark themes.
 */
public class NumberBoxComponent extends ACtrlComponent {

    private double value;
    private double max;
    private double min;
    private double tick;
    private List<NativeToReal> convs;
    private String keybBuffer = "";
    private boolean dragging = false;
    private int dragStartY = 0;
    private double dragStartValue = 0.0;
    final int layoutTick = 3;

    public void setNative(List<NativeToReal> convs) {
        this.convs = convs;
    }

    public NumberBoxComponent(double value, double min, double max, double tick) {
        this(value, min, max, tick, 52, 17);
    }

    public NumberBoxComponent(double value, double min, double max, double tick, int hsize, int vsize) {
        super();
        this.value = value;
        this.min = min;
        this.max = max;
        this.tick = tick;
        setInheritsPopupMenu(true);
        Dimension d = new Dimension(hsize, Math.max(17, vsize));
        setSize(d);
        setPreferredSize(d);
        setMaximumSize(d);
        setMinimumSize(d);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR));
        addFocusListener(new FocusListener() {
            @Override
            public void focusGained(FocusEvent e) {
                keybBuffer = "";
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                keybBuffer = "";
                repaint();
            }
        });
        setupTransferHandler();
    }

    @Override
    protected void mouseDragged(MouseEvent e) {
        if (!isEnabled() || !dragging) {
            return;
        }
        double step = tick > 0 ? tick : 1.0;
        int dy = (dragStartY - e.getYOnScreen()) / 4;
        fireValue(dragStartValue + dy * step);
    }

    @Override
    protected void mousePressed(MouseEvent e) {
        if (!e.isPopupTrigger() && isEnabled()) {
            grabFocus();
            if (e.getButton() == 1) {
                fireEventAdjustmentBegin();
                int x = e.getX();
                if (x >= getWidth() - 12) {
                    double step = tick > 0 ? tick : 1.0;
                    fireValue(e.getY() < getHeight() / 2 ? value + step : value - step);
                    dragging = false;
                } else {
                    dragging = true;
                    dragStartY = e.getYOnScreen();
                    dragStartValue = value;
                }
            }
        }
    }

    @Override
    protected void mouseReleased(MouseEvent e) {
        if (!e.isPopupTrigger() && isEnabled()) {
            dragging = false;
            fireEventAdjustmentFinished();
        }
    }

    @Override
    public void keyPressed(KeyEvent ke) {
        if (!isEnabled() || KeyUtils.isIgnoreModifierDown(ke)) {
            return;
        }
        double step = tick > 0 ? tick : 1.0;
        switch (ke.getKeyCode()) {
            case KeyEvent.VK_UP:
            case KeyEvent.VK_RIGHT:
                fireEventAdjustmentBegin();
                fireValue(value + step);
                ke.consume();
                break;
            case KeyEvent.VK_DOWN:
            case KeyEvent.VK_LEFT:
                fireEventAdjustmentBegin();
                fireValue(value - step);
                ke.consume();
                break;
            case KeyEvent.VK_ENTER:
                if (!keybBuffer.isEmpty()) {
                    try {
                        fireEventAdjustmentBegin();
                        fireValue(Double.parseDouble(keybBuffer));
                        fireEventAdjustmentFinished();
                    } catch (NumberFormatException ignored) {
                    }
                    keybBuffer = "";
                    repaint();
                }
                ke.consume();
                break;
            case KeyEvent.VK_BACK_SPACE:
                if (!keybBuffer.isEmpty()) {
                    keybBuffer = keybBuffer.substring(0, keybBuffer.length() - 1);
                    repaint();
                }
                ke.consume();
                break;
            case KeyEvent.VK_ESCAPE:
                keybBuffer = "";
                repaint();
                ke.consume();
                break;
            default:
                char ch = ke.getKeyChar();
                if ((ch >= '0' && ch <= '9') || ch == '-') {
                    keybBuffer += ch;
                    repaint();
                    ke.consume();
                }
        }
    }

    @Override
    void keyReleased(KeyEvent ke) {
        if (isEnabled()) {
            switch (ke.getKeyCode()) {
                case KeyEvent.VK_UP:
                case KeyEvent.VK_RIGHT:
                case KeyEvent.VK_DOWN:
                case KeyEvent.VK_LEFT:
                    fireEventAdjustmentFinished();
                    ke.consume();
                    break;
                default:
            }
        }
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
            RoundRectangle2D.Float box = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, 4f, 4f);
            g2.setColor(t.getGraphBackground());
            g2.fill(box);
            g2.setStroke(new BasicStroke(isFocusOwner() ? 1.4f : 1.0f));
            g2.setColor(isFocusOwner() ? t.Component_Illuminated : t.Object_Border_Unselected);
            g2.draw(box);

            String txt = keybBuffer.isEmpty() ? String.format("%d", (int) Math.round(value)) : keybBuffer;
            g2.setFont(Constants.FONT_MONO.deriveFont(9.5f));
            g2.setColor(keybBuffer.isEmpty() ? t.Component_Primary : t.Error_Text);
            FontMetrics fm = g2.getFontMetrics();
            int ty = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(txt, 6, ty);

            // Subtle up/down stepper arrows on the right
            float ax = w - 6.5f;
            float cy = h * 0.5f;
            g2.setColor(t.getMutedTextColor());
            Path2D.Float up = new Path2D.Float();
            up.moveTo(ax - 2.2f, cy - 1.5f);
            up.lineTo(ax, cy - 4.0f);
            up.lineTo(ax + 2.2f, cy - 1.5f);
            up.closePath();
            g2.fill(up);

            Path2D.Float down = new Path2D.Float();
            down.moveTo(ax - 2.2f, cy + 1.5f);
            down.lineTo(ax, cy + 4.0f);
            down.lineTo(ax + 2.2f, cy + 1.5f);
            down.closePath();
            g2.fill(down);
        } finally {
            g2.dispose();
        }
    }

    @Override
    public void setValue(double value) {
        value = Math.max(min, Math.min(max, value));
        if (this.value != value) {
            this.value = value;
            repaint();
        }
    }

    public void fireValue(double value) {
        setValue(value);
        fireEvent();
    }

    @Override
    public double getValue() {
        return value;
    }

    public double getMax() {
        return max;
    }

    public void setMax(double max) {
        this.max = max;
    }

    public double getMin() {
        return min;
    }

    public void setMin(double min) {
        this.min = min;
    }

    public double getTick() {
        return tick;
    }

    public void setTick(double tick) {
        this.tick = tick;
    }

    @Override
    public void robotMoveToCenter() {
    }
}
