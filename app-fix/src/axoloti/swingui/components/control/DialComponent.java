/**
 * Copyright (C) 2013, 2014 Johannes Taelman
 *
 * This file is part of Axoloti.
 *
 * Axoloti is free software: you can redistribute it and/or modify it under the
 * terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * Axoloti is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR
 * A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * Axoloti. If not, see <http://www.gnu.org/licenses/>.
 */
package axoloti.swingui.components.control;

import axoloti.datatypes.ValueFrac32;
import axoloti.preferences.Preferences;
import axoloti.preferences.Theme;
import axoloti.realunits.NativeToReal;
import axoloti.swingui.TransparentCursor;
import axoloti.utils.Constants;
import axoloti.utils.KeyUtils;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Robot;
import java.awt.Stroke;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.text.ParseException;
import java.util.List;

/**
 *
 * @author Johannes Taelman
 */
public class DialComponent extends ACtrlComponent {

    private double value;
    private final double initialValue;
    private double max;
    private double min;
    private double tick;
    private List<NativeToReal> convs;
    private String keybBuffer = "";
    private Robot robot;

    public void setNative(List<NativeToReal> convs) {
        this.convs = convs;
    }

    public DialComponent(double value, double min, double max, double tick) {
        super();
        this.value = value;
        this.initialValue = Math.max(min, Math.min(max, value));
        this.min = min;
        this.max = max;
        this.tick = tick;
        initComponent();
    }

    private void initComponent() {
        setInheritsPopupMenu(true);
        Dimension d = new Dimension(28, 32);
        setPreferredSize(d);
        setMaximumSize(d);
        setMinimumSize(d);
        addFocusListener(new FocusListener() {
            @Override
            public void focusGained(FocusEvent e) {
                keybBuffer = "";
            }

            @Override
            public void focusLost(FocusEvent e) {
                keybBuffer = "";
            }
        });

        setupTransferHandler();
    }
    final int layoutTick = 3;

    @Override
    protected void mouseDragged(MouseEvent e) {
        if (isEnabled()) {
            double v;
            if ((mousePressedBtn == MouseEvent.BUTTON1)) {
                if (Preferences.getPreferences().getMouseDialAngular()) {
                    int y = e.getY();
                    int x = e.getX();
                    int radius = Math.min(getSize().width, getSize().height) / 2 - layoutTick;
                    double th = Math.atan2(x - radius, radius - y);
                    v = min + (max - min) * (th + 0.75 * Math.PI) / (1.5 * Math.PI);
                    if (!e.isShiftDown()) {
                        v = Math.round(v / tick) * tick;
                    }
                } else {
                    // Akso fix: smooth drag. The whole range takes DRAG_RANGE_PIXELS of
                    // vertical movement (shift or cmd: 10x finer, both: 100x). The
                    // movement accumulates unrounded, so slow moves are not lost to
                    // rounding; the value is rounded to the tick unless fine-tuning.
                    double perPixel = (max - min) / DRAG_RANGE_PIXELS;
                    boolean fine = false;
                    if (KeyUtils.isControlOrCommandDown(e)) {
                        perPixel *= 0.1;
                        fine = true;
                    }
                    if (e.isShiftDown()) {
                        perPixel *= 0.1;
                        fine = true;
                    }
                    int y = e.getYOnScreen();
                    dragValue += perPixel * (mousePressedCoordY - y);
                    mousePressedCoordY = y;
                    if (dragValue < min) {
                        dragValue = min;
                    } else if (dragValue > max) {
                        dragValue = max;
                    }
                    v = fine ? dragValue : Math.round(dragValue / tick) * tick;
                }
                fireValue(v);
                e.consume();
            }
        }
    }

    /** Akso fix: vertical movement, in points, that sweeps the whole range. */
    static final double DRAG_RANGE_PIXELS = 400.0;
    private double dragValue = 0;

    private int mousePressedCoordX = 0;
    private int mousePressedCoordY = 0;
    private int mousePressedBtn = MouseEvent.NOBUTTON;

    @Override
    protected void mousePressed(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            if (isEnabled()) {
                if (e.getButton() == MouseEvent.BUTTON1 && e.getClickCount() == 2) {
                    grabFocus();
                    mousePressedBtn = MouseEvent.NOBUTTON;
                    getRootPane().setCursor(Cursor.getDefaultCursor());
                    fireEventAdjustmentBegin();
                    fireValue(initialValue);
                    fireEventAdjustmentFinished();
                    e.consume();
                    return;
                }
                robot = createRobot();
                grabFocus();
                mousePressedCoordX = e.getXOnScreen();
                mousePressedCoordY = e.getYOnScreen();
                dragValue = value;

                int lastBtn = mousePressedBtn;
                mousePressedBtn = e.getButton();

                if (lastBtn != MouseEvent.NOBUTTON) {
                    if (lastBtn == MouseEvent.BUTTON1) {
                        // now have both mouse buttons pressed...
                        getRootPane().setCursor(Cursor.getDefaultCursor());
                    }
                }

                if (mousePressedBtn == MouseEvent.BUTTON1) {
                    if (!Preferences.getPreferences().getMouseDoNotRecenterWhenAdjustingControls()) {
                        getRootPane().setCursor(TransparentCursor.get());
                    }
                    fireEventAdjustmentBegin();
                } else {
                    getRootPane().setCursor(Cursor.getDefaultCursor());
                }
            }
            e.consume();
        }
    }

    @Override
    protected void mouseReleased(MouseEvent e) {
        getRootPane().setCursor(Cursor.getDefaultCursor());
        if (isEnabled() && !e.isPopupTrigger()) {
            mousePressedBtn = MouseEvent.NOBUTTON;
            fireEventAdjustmentFinished();
            e.consume();
        }
        robot = null;
    }

    @Override
    public void keyPressed(KeyEvent ke) {
        if (isEnabled()) {
            double steps = tick;
            if (ke.isShiftDown()) {
                steps *= 0.1; // mini steps!
                if (KeyUtils.isControlOrCommandDown(ke)) {
                    steps *= 0.1; // micro steps!
                }
            } else if (KeyUtils.isControlOrCommandDown(ke)) {
                steps *= 10.0; //accelerate!
            }
            switch (ke.getKeyCode()) {
                case KeyEvent.VK_UP:
                case KeyEvent.VK_RIGHT:
                    fireEventAdjustmentBegin();
                    fireValue(getValue() + steps);
                    ke.consume();
                    break;
                case KeyEvent.VK_DOWN:
                case KeyEvent.VK_LEFT:
                    fireEventAdjustmentBegin();
                    fireValue(getValue() - steps);
                    ke.consume();
                    break;
                case KeyEvent.VK_PAGE_UP:
                    fireEventAdjustmentBegin();
                    fireValue(getValue() + 5 * steps);
                    ke.consume();
                    break;
                case KeyEvent.VK_PAGE_DOWN:
                    fireEventAdjustmentBegin();
                    fireValue(getValue() - 5 * steps);
                    ke.consume();
                    break;
                case KeyEvent.VK_HOME:
                    fireEventAdjustmentBegin();
                    fireValue(getMin());
                    fireEventAdjustmentFinished();
                    ke.consume();
                    break;
                case KeyEvent.VK_END:
                    fireEventAdjustmentBegin();
                    fireValue(getMax());
                    fireEventAdjustmentFinished();
                    ke.consume();
                    break;
                case KeyEvent.VK_ENTER:
                    fireEventAdjustmentBegin();
                    boolean converted = false;
                    // parseFloat accepts d & f - try the convs first
                    if (convs != null) {
                        for (NativeToReal c : convs) {
                            try {
                                fireValue(c.convertFromReal(keybBuffer));
                                converted = true;
                                break;
                            } catch (ParseException ex2) {
                            }
                        }
                    }
                    if (!converted) {
                        // otherwise, try parsing
                        try {
                            fireValue(Float.parseFloat(keybBuffer));
                        } catch (java.lang.NumberFormatException ex) {
                        }
                    }
                    fireEventAdjustmentFinished();
                    keybBuffer = "";
                    ke.consume();
                    repaint();
                    break;
                case KeyEvent.VK_BACK_SPACE:
                    if (keybBuffer.length() > 0) {
                        keybBuffer = keybBuffer.substring(0, keybBuffer.length() - 1);
                    }
                    ke.consume();
                    repaint();
                    break;
                case KeyEvent.VK_ESCAPE:
                    keybBuffer = "";
                    ke.consume();
                    repaint();
                    break;
                default:
            }
            switch (ke.getKeyChar()) {
                case '-':
                case '1':
                case '2':
                case '3':
                case '4':
                case '5':
                case '6':
                case '7':
                case '8':
                case '9':
                case '0':
                case '.':
                case ' ':
                case '+':
                case '*':
                case '/':
                case '#':
                case 'a':
                case 'A':
                case 'b':
                case 'B':
                case 'c':
                case 'C':
                case 'd':
                case 'D':
                case 'e':
                case 'E':
                case 'f':
                case 'F':
                case 'g':
                case 'G':
                case 'h':
                case 'H':
                case 'i':
                case 'I':
                case 'k':
                case 'K':
                case 'm':
                case 'M':
                case 'n':
                case 'N':
                case 'q':
                case 'Q':
                case 's':
                case 'S':
                case 'x':
                case 'X':
                case 'z':
                case 'Z':
                    if (!KeyUtils.isControlOrCommandDown(ke)) {
                        keybBuffer += ke.getKeyChar();
                        ke.consume();
                    }
                    break;
                default:
            }
            repaint();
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
                case KeyEvent.VK_PAGE_UP:
                case KeyEvent.VK_PAGE_DOWN:
                    fireEventAdjustmentFinished();
                    ke.consume();
                    break;
                default:
            }
        }
    }

    private static final Stroke STROKE_TRACK = new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke STROKE_ARC = new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke STROKE_POINTER = new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            Theme theme = Theme.getCurrentTheme();
            int w = getWidth();
            int h = getHeight();
            int dialSize = Math.min(w - 6, h - 11);
            if (dialSize < 14) {
                dialSize = 14;
            }
            float cx = w * 0.5f;
            float cy = dialSize * 0.5f + 2.0f;
            float r = dialSize * 0.5f - 1.5f;

            // Subtle inner disc
            if (this.customBackgroundColor != null && isEnabled()) {
                g2.setColor(this.customBackgroundColor);
                g2.fill(new java.awt.geom.Ellipse2D.Float(cx - r + 1.5f, cy - r + 1.5f, (r - 1.5f) * 2f, (r - 1.5f) * 2f));
            }

            // 270-degree thin background track (from 225 deg to -45 deg in Java2D)
            java.awt.geom.Arc2D.Float track = new java.awt.geom.Arc2D.Float(
                    cx - r, cy - r, r * 2f, r * 2f, 225f, -270f, java.awt.geom.Arc2D.OPEN);
            g2.setStroke(STROKE_TRACK);
            g2.setColor(theme.Component_Mid_Light);
            g2.draw(track);

            double norm = (max > min) ? (value - min) / (max - min) : 0.0;
            norm = Math.max(0.0, Math.min(1.0, norm));
            boolean bipolar = (min < 0.0 && max > 0.0);

            // Live automation ring (green animated arc/dot = playing loop, red = armed/recording)
            Object autoState = getClientProperty("akso.auto.state");
            if (autoState != null) {
                boolean isRec = "REC".equals(autoState) || "ARM".equals(autoState);
                java.awt.Color ringCol = isRec ? theme.Cable_Frac32Buffer : theme.Cable_Int32;
                float rr = r + 1.8f;
                Object modObj = getClientProperty("akso.auto.modNorm");
                if (!isRec && modObj instanceof Number) {
                    double modNorm = Math.max(0.0, Math.min(1.0, ((Number) modObj).doubleValue()));
                    // Subtle full green guide track
                    g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.setColor(new java.awt.Color(ringCol.getRed(), ringCol.getGreen(), ringCol.getBlue(), 55));
                    g2.draw(new java.awt.geom.Arc2D.Float(
                            cx - rr, cy - rr, rr * 2f, rr * 2f, 225f, -270f, java.awt.geom.Arc2D.OPEN));
                    // Animated green modulation arc from stationary knob norm -> live modNorm
                    float startAng = (float) (225.0 - norm * 270.0);
                    float extent = (float) ((norm - modNorm) * 270.0);
                    g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.setColor(new java.awt.Color(ringCol.getRed(), ringCol.getGreen(), ringCol.getBlue(), 230));
                    if (Math.abs(extent) > 0.5f) {
                        g2.draw(new java.awt.geom.Arc2D.Float(
                                cx - rr, cy - rr, rr * 2f, rr * 2f, startAng, extent, java.awt.geom.Arc2D.OPEN));
                    }
                    // Bright green live position dot on the outer ring
                    double modTh = 0.75 * Math.PI + modNorm * (1.5 * Math.PI);
                    float dx = cx + (float) (Math.cos(modTh) * rr);
                    float dy = cy + (float) (Math.sin(modTh) * rr);
                    g2.fill(new java.awt.geom.Ellipse2D.Float(dx - 2.2f, dy - 2.2f, 4.4f, 4.4f));
                } else {
                    g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.setColor(new java.awt.Color(ringCol.getRed(), ringCol.getGreen(), ringCol.getBlue(),
                            "ARM".equals(autoState) ? 130 : 220));
                    g2.draw(new java.awt.geom.Ellipse2D.Float(cx - rr, cy - rr, rr * 2f, rr * 2f));
                }
            }

            // Active value arc
            if (isEnabled()) {
                java.awt.Color accent = isFocusOwner() ? theme.Component_Illuminated : theme.Component_Primary;
                g2.setStroke(STROKE_ARC);
                g2.setColor(accent);
                if (bipolar) {
                    double zeroNorm = (0.0 - min) / (max - min);
                    float startAngle = (float) (225.0 - zeroNorm * 270.0);
                    float extent = (float) ((zeroNorm - norm) * 270.0);
                    if (Math.abs(extent) > 0.5f) {
                        g2.draw(new java.awt.geom.Arc2D.Float(
                                cx - r, cy - r, r * 2f, r * 2f, startAngle, extent, java.awt.geom.Arc2D.OPEN));
                    }
                } else {
                    float extent = (float) (-norm * 270.0);
                    if (Math.abs(extent) > 0.5f) {
                        g2.draw(new java.awt.geom.Arc2D.Float(
                                cx - r, cy - r, r * 2f, r * 2f, 225f, extent, java.awt.geom.Arc2D.OPEN));
                    }
                }

                // Crisp minimalist needle
                double th = 0.75 * Math.PI + norm * (1.5 * Math.PI);
                float x0 = cx + (float) (Math.cos(th) * (r * 0.18f));
                float y0 = cy + (float) (Math.sin(th) * (r * 0.18f));
                float x1 = cx + (float) (Math.cos(th) * (r - 1.5f));
                float y1 = cy + (float) (Math.sin(th) * (r - 1.5f));
                g2.setStroke(STROKE_POINTER);
                g2.setColor(accent);
                g2.draw(new java.awt.geom.Line2D.Float(x0, y0, x1, y1));

                // Compact centered value text
                String s = keybBuffer.isEmpty() ? String.format("%.1f", value) : keybBuffer;
                g2.setFont(Constants.FONT_MONO);
                g2.setColor(keybBuffer.isEmpty() ? theme.getMutedTextColor() : theme.Error_Text);
                java.awt.FontMetrics fm = g2.getFontMetrics();
                int tx = (w - fm.stringWidth(s)) / 2;
                g2.drawString(s, Math.max(0, tx), h - 1);
            }
        } finally {
            g2.dispose();
        }
    }

    @Override
    public void setValue(double value) {
        if (value < min) {
            value = min;
        }
        if (value > max) {
            value = max;
        }
        this.value = value;

        if (convs != null) {
            // Akso fix: one plain-text line, and no tooltip when there is nothing to show
            // (an empty HTML tooltip showed as a thin pale bar over the knob).
            StringBuilder sb = new StringBuilder();
            for (NativeToReal c : convs) {
                String t = c.convertToReal(new ValueFrac32(value));
                if (t != null && !t.trim().isEmpty()) {
                    if (sb.length() > 0) {
                        sb.append("   ");
                    }
                    sb.append(t.trim());
                }
            }
            this.setToolTipText(sb.length() > 0 ? sb.toString() : null);
        }
        repaint();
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
        //getRootPane().setCursor(MainFrame.transparentCursor);
        if (robot != null) {
            robot.mouseMove(mousePressedCoordX, mousePressedCoordY);
        }
    }
}
