package axoloti.swingui.patch.object.graph;

import axoloti.connection.CConnection;
import axoloti.connection.IConnection;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.preferences.Theme;
import axoloti.utils.Constants;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;

/**
 * Retractable 2-octave playable MIDI piano keyboard embedded inside
 * midi/in/keyb* nodes. Sends live MIDI Note On/Off directly to the Akso Core
 * via CConnection (same path as Akso's Keyboard window; 0% extra Core DSP).
 */
public final class KeyboardMicroGraph extends MicroGraphPanel {

    private static final int NUM_OCTAVES = 2;
    private static final int WHITE_COUNT = NUM_OCTAVES * 7; // 14 white keys
    private static final int[] WHITE_OFFSETS = {0, 2, 4, 5, 7, 9, 11};
    private static final int[] BLACK_AFTER_WHITE = {0, 1, 3, 4, 5}; // C#, D#, F#, G#, A#
    private static final int[] BLACK_OFFSETS = {1, 3, 6, 8, 10};
    private static final String[] NOTE_NAMES = {
        "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
    };
    private static final float BAR_H = 14f;

    private int baseOctave = 3; // C3 = MIDI 48
    private int activeNote = -1;
    private final Rectangle2D.Float octDownRect = new Rectangle2D.Float();
    private final Rectangle2D.Float octUpRect = new Rectangle2D.Float();

    public KeyboardMicroGraph(IAxoObjectInstance obj) {
        super(obj, 178, 56);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText("Play MIDI notes live · Drag to glissando · Click ◀/▶ to shift octave");

        MouseAdapter ma = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() != MouseEvent.BUTTON1) {
                    return;
                }
                int mx = e.getX();
                int my = e.getY();
                if (octDownRect.contains(mx, my)) {
                    releaseActiveNote();
                    baseOctave = Math.max(0, baseOctave - 1);
                    repaint();
                    e.consume();
                    return;
                }
                if (octUpRect.contains(mx, my)) {
                    releaseActiveNote();
                    baseOctave = Math.min(7, baseOctave + 1);
                    repaint();
                    e.consume();
                    return;
                }
                int note = hitTestNote(mx, my);
                if (note >= 0) {
                    int vel = velocityFromY(my);
                    triggerNote(note, vel);
                    e.consume();
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                int note = hitTestNote(e.getX(), e.getY());
                if (note >= 0 && note != activeNote) {
                    triggerNote(note, velocityFromY(e.getY()));
                    e.consume();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                releaseActiveNote();
            }
        };
        addMouseListener(ma);
        addMouseMotionListener(ma);
    }

    private int getChannel() {
        try {
            if (obj != null && obj.getParent() != null) {
                int ch = obj.getParent().getMidiChannel();
                if (ch >= 1 && ch <= 16) {
                    return ch - 1;
                }
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private void triggerNote(int note, int velocity) {
        if (activeNote >= 0 && activeNote != note) {
            sendMidiOff(activeNote);
        }
        activeNote = note;
        sendMidiOn(note, velocity);
        repaint();
    }

    private void releaseActiveNote() {
        if (activeNote >= 0) {
            sendMidiOff(activeNote);
            activeNote = -1;
            repaint();
        }
    }

    private void sendMidiOn(int note, int vel) {
        try {
            int status = 0x90 | (getChannel() & 0x0F);
            IConnection conn = CConnection.getConnection();
            if (conn != null && conn.isConnected()) {
                conn.sendMidi(0, (byte) status, (byte) (note & 0x7F), (byte) (vel & 0x7F));
            } else {
                axoloti.live.host.HostLiveSession.injectMidiIfActive(status, note & 0x7F, vel & 0x7F);
            }
        } catch (IOException | RuntimeException ignored) {
        }
    }

    private void sendMidiOff(int note) {
        try {
            int status = 0x80 | (getChannel() & 0x0F);
            IConnection conn = CConnection.getConnection();
            if (conn != null && conn.isConnected()) {
                conn.sendMidi(0, (byte) status, (byte) (note & 0x7F), (byte) 64);
            } else {
                axoloti.live.host.HostLiveSession.injectMidiIfActive(status, note & 0x7F, 64);
            }
        } catch (IOException | RuntimeException ignored) {
        }
    }

    private int velocityFromY(int my) {
        float keyTop = 3f + BAR_H;
        float keyH = Math.max(10f, getHeight() - 6f - BAR_H);
        double rel = Math.max(0.15, Math.min(1.0, (my - keyTop) / keyH));
        return Math.max(24, Math.min(127, (int) Math.round(rel * 120.0)));
    }

    private int hitTestNote(int mx, int my) {
        float x = 5f;
        float y = 3f + BAR_H;
        float w = Math.max(10f, getWidth() - 10f);
        float h = Math.max(10f, getHeight() - 6f - BAR_H);
        if (mx < x || mx > x + w || my < y || my > y + h) {
            return -1;
        }
        float whiteW = w / WHITE_COUNT;
        float blackW = whiteW * 0.62f;
        float blackH = h * 0.60f;
        int baseMidi = (baseOctave + 1) * 12;

        // Check black keys first (they sit on top)
        if (my <= y + blackH) {
            for (int oct = 0; oct < NUM_OCTAVES; oct++) {
                for (int b = 0; b < BLACK_AFTER_WHITE.length; b++) {
                    int wIdx = oct * 7 + BLACK_AFTER_WHITE[b];
                    float bx = x + (wIdx + 1) * whiteW - blackW * 0.5f;
                    if (mx >= bx && mx <= bx + blackW) {
                        int n = baseMidi + oct * 12 + BLACK_OFFSETS[b];
                        return (n <= 127) ? n : -1;
                    }
                }
            }
        }

        // White keys
        int wIdx = Math.max(0, Math.min(WHITE_COUNT - 1, (int) ((mx - x) / whiteW)));
        int oct = wIdx / 7;
        int deg = wIdx % 7;
        int n = baseMidi + oct * 12 + WHITE_OFFSETS[deg];
        return (n <= 127) ? n : -1;
    }

    @Override
    public void dispose() {
        releaseActiveNote();
        super.dispose();
    }

    @Override
    protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
        // Slim top octave bar
        float keyY = y + BAR_H;
        float keyH = Math.max(12f, h - BAR_H);

        octDownRect.setRect(x + 2f, y + 1.5f, 16f, BAR_H - 3f);
        octUpRect.setRect(x + w - 18f, y + 1.5f, 16f, BAR_H - 3f);

        g2.setFont(Constants.FONT_MONO.deriveFont(8.0f));
        FontMetrics fm = g2.getFontMetrics();
        int ty = Math.round(y + (BAR_H - fm.getHeight()) * 0.5f + fm.getAscent());

        paintMiniArrow(g2, octDownRect, "◀", theme);
        paintMiniArrow(g2, octUpRect, "▶", theme);

        String centerLbl;
        if (activeNote >= 0) {
            int oct = (activeNote / 12) - 1;
            centerLbl = NOTE_NAMES[activeNote % 12] + oct + " (" + activeNote + ")";
            g2.setColor(theme.Component_Illuminated);
        } else {
            centerLbl = "C" + baseOctave + "–B" + (baseOctave + NUM_OCTAVES - 1);
            g2.setColor(theme.getMutedTextColor());
        }
        g2.drawString(centerLbl, x + (w - fm.stringWidth(centerLbl)) * 0.5f, ty);

        // Draw white keys
        float whiteW = w / WHITE_COUNT;
        int baseMidi = (baseOctave + 1) * 12;
        Color whiteFill = theme.isDark() ? new Color(0xDC, 0xE1, 0xEA) : Color.WHITE;
        Color blackFill = theme.isDark() ? new Color(0x16, 0x19, 0x20) : new Color(0x26, 0x2C, 0x36);

        for (int i = 0; i < WHITE_COUNT; i++) {
            int oct = i / 7;
            int deg = i % 7;
            int midi = baseMidi + oct * 12 + WHITE_OFFSETS[deg];
            float kx = x + i * whiteW;
            Rectangle2D.Float r = new Rectangle2D.Float(kx, keyY, whiteW, keyH);
            g2.setColor(midi == activeNote ? theme.Component_Illuminated : whiteFill);
            g2.fill(r);
            g2.setStroke(STROKE_GRID);
            g2.setColor(theme.Object_Border_Unselected);
            g2.draw(r);
        }

        // Draw black keys on top
        float blackW = whiteW * 0.62f;
        float blackH = keyH * 0.60f;
        for (int oct = 0; oct < NUM_OCTAVES; oct++) {
            for (int b = 0; b < BLACK_AFTER_WHITE.length; b++) {
                int wIdx = oct * 7 + BLACK_AFTER_WHITE[b];
                int midi = baseMidi + oct * 12 + BLACK_OFFSETS[b];
                float bx = x + (wIdx + 1) * whiteW - blackW * 0.5f;
                RoundRectangle2D.Float r = new RoundRectangle2D.Float(bx, keyY, blackW, blackH, 2f, 2f);
                g2.setColor(midi == activeNote ? theme.Component_Illuminated : blackFill);
                g2.fill(r);
            }
        }
    }

    private static void paintMiniArrow(Graphics2D g2, Rectangle2D.Float r, String txt, Theme theme) {
        g2.setColor(theme.Object_TitleBar_Background);
        g2.fill(new RoundRectangle2D.Float(r.x, r.y, r.width, r.height, 2.5f, 2.5f));
        g2.setColor(theme.getMutedTextColor());
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(txt, r.x + (r.width - fm.stringWidth(txt)) * 0.5f,
                r.y + (r.height - fm.getHeight()) * 0.5f + fm.getAscent());
    }
}
