package axoloti.swingui.patch.object.graph;

import axoloti.live.host.nodes.FxNodes;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.parameter.ParameterInstance;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.patch.object.parameter.ParameterInstanceInt32;
import axoloti.preferences.Theme;
import axoloti.swingui.animation.UiAnimator;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import javax.swing.SwingUtilities;

/**
 * Interactive 4-track creative looper timeline for REBORN/fx/creative_looper.
 * Memorizes all 13 per-track controls independently and recalls them onto the
 * UI knobs/toggles automatically whenever Track 1..4 is switched.
 * Click lane: select Track 1-4 · Click S/F: Sync/Free · Right-click: Mute · Drag: start/window.
 */
public final class CreativeLooperMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private static final String[] MODE_SHORT = { "TAPE", "SHIM", "SLIC", "GLTC", "PONG" };
    private static final Color[] MODE_COLORS = {
        new Color(0xD9, 0xA1, 0x36), // Tape amber
        new Color(0x8B, 0x5C, 0xF6), // Shimmer violet
        new Color(0x3A, 0xA6, 0x6E), // Slice emerald
        new Color(0xE0, 0x52, 0x63), // Glitch crimson
        new Color(0x3B, 0x82, 0xD6)  // PingPong blue
    };
    private static final Color COL_REC  = new Color(0xE8, 0x3B, 0x3B);
    private static final Color COL_ODUB = new Color(0xF5, 0x8A, 0x2A);
    private static final Color COL_ARM  = new Color(0xE6, 0xC2, 0x29);

    private static final class TrackMemory {
        int mode = 0;
        double chaos = 16.0;
        double speed = 0.0;
        boolean reverse = false;
        boolean freeze = false;
        boolean mute = false;
        boolean trkSync = true;
        double start = 0.0;
        double window = 64.0;
        double filter = 0.0;
        double feedback = 64.0;
        double level = 52.0;
        double pan = 0.0;
    }

    private final TrackMemory[] mem = new TrackMemory[4];
    private int currentTrack = 0;
    private boolean recalling = false;
    private boolean dragging = false;
    private int dragStartY = 0;

    public CreativeLooperMicroGraph(IAxoObjectInstance obj) {
        super(obj, 184, 92);
        for (int k = 0; k < 4; k++) {
            mem[k] = new TrackMemory();
        }
        currentTrack = Math.max(0, Math.min(3, readIntParam("track", 0)));
        captureCurrentUiToTrack(currentTrack);

        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText("Click lane: select Track 1-4 · Click S/F: Sync/Free · Right-click: Mute · Drag: start/window");

        MouseAdapter ma = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int lane = Math.max(0, Math.min(3, (e.getY() * 4) / Math.max(1, getHeight())));
                if (e.getButton() == MouseEvent.BUTTON3) {
                    mem[lane].mute = !mem[lane].mute;
                    FxNodes.toggleLooperTrackMute(obj, lane);
                    if (lane == currentTrack) {
                        recalling = true;
                        setBoolByName("mute", mem[lane].mute);
                        recalling = false;
                    }
                    repaint();
                    e.consume();
                    return;
                }
                if (e.getButton() == MouseEvent.BUTTON1) {
                    if (e.getX() >= 18 && e.getX() <= 40) {
                        mem[lane].trkSync = !mem[lane].trkSync;
                        FxNodes.toggleLooperTrackSync(obj, lane);
                        if (lane == currentTrack) {
                            recalling = true;
                            setBoolByName("trk_sync", mem[lane].trkSync);
                            recalling = false;
                        }
                    }
                    switchToTrack(lane, true);
                    dragging = (e.getX() > 40);
                    dragStartY = e.getY();
                    repaint();
                    e.consume();
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragging) {
                    double nx = Math.max(0.0, Math.min(0.98, (e.getX() - 42.0) / Math.max(20.0, getWidth() - 48.0)));
                    double ny = Math.max(0.02, Math.min(1.0, 1.0 - (e.getY() - 4.0) / Math.max(10.0, getHeight() - 8.0)));
                    setNorm(findFracParam("start"), nx);
                    mem[currentTrack].start = nx * 64.0;
                    if (Math.abs(e.getY() - dragStartY) > 6) {
                        setNorm(findFracParam("window"), ny);
                        mem[currentTrack].window = ny * 64.0;
                    }
                    repaint();
                    e.consume();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                dragging = false;
            }
        };
        addMouseListener(ma);
        addMouseMotionListener(ma);
        UiAnimator.register(this);
    }

    @Override
    protected void onParameterChanged(ParameterInstance param) {
        if (recalling || mem == null || mem[currentTrack] == null || param == null || param.getName() == null) {
            return;
        }
        String n = param.getName().toLowerCase();
        if (n.equals("track")) {
            int newTrack = Math.max(0, Math.min(3, readIntParam("track", 0)));
            if (newTrack != currentTrack) {
                // Recall on EDT after the track change event completes
                final int target = newTrack;
                SwingUtilities.invokeLater(() -> switchToTrack(target, false));
            }
            return;
        }
        // Save the edited control into the currently selected track's memory
        TrackMemory m = mem[currentTrack];
        if (n.equals("mode"))          m.mode = readIntParam("mode", m.mode);
        else if (n.equals("chaos"))    m.chaos = readFracVal("chaos", m.chaos);
        else if (n.equals("speed"))    m.speed = readFracVal("speed", m.speed);
        else if (n.equals("reverse"))  m.reverse = readBoolExact("reverse", m.reverse);
        else if (n.equals("freeze"))   m.freeze = readBoolExact("freeze", m.freeze);
        else if (n.equals("mute"))     m.mute = readBoolExact("mute", m.mute);
        else if (n.equals("trk_sync")) m.trkSync = readBoolExact("trk_sync", m.trkSync);
        else if (n.equals("start"))    m.start = readFracVal("start", m.start);
        else if (n.equals("window"))   m.window = readFracVal("window", m.window);
        else if (n.equals("filter"))   m.filter = readFracVal("filter", m.filter);
        else if (n.equals("feedback")) m.feedback = readFracVal("feedback", m.feedback);
        else if (n.equals("level"))    m.level = readFracVal("level", m.level);
        else if (n.equals("pan"))      m.pan = readFracVal("pan", m.pan);
    }

    private void switchToTrack(int newTrack, boolean updateTrackParam) {
        int target = Math.max(0, Math.min(3, newTrack));
        if (target == currentTrack && !updateTrackParam) {
            return;
        }
        recalling = true;
        try {
            currentTrack = target;
            FxNodes.setLooperSelectedTrack(obj, target);
            if (updateTrackParam) {
                setIntByName("track", target);
            }
            recallTrackToUi(target);
        } finally {
            recalling = false;
        }
        repaint();
    }

    private void captureCurrentUiToTrack(int k) {
        TrackMemory m = mem[k];
        m.mode     = readIntParam("mode", m.mode);
        m.chaos    = readFracVal("chaos", m.chaos);
        m.speed    = readFracVal("speed", m.speed);
        m.reverse  = readBoolExact("reverse", m.reverse);
        m.freeze   = readBoolExact("freeze", m.freeze);
        m.mute     = readBoolExact("mute", m.mute);
        m.trkSync  = readBoolExact("trk_sync", m.trkSync);
        m.start    = readFracVal("start", m.start);
        m.window   = readFracVal("window", m.window);
        m.filter   = readFracVal("filter", m.filter);
        m.feedback = readFracVal("feedback", m.feedback);
        m.level    = readFracVal("level", m.level);
        m.pan      = readFracVal("pan", m.pan);
    }

    private void recallTrackToUi(int k) {
        TrackMemory m = mem[k];
        setIntByName("mode", m.mode);
        setFracByName("chaos", m.chaos);
        setFracByName("speed", m.speed);
        setBoolByName("reverse", m.reverse);
        setBoolByName("freeze", m.freeze);
        setBoolByName("mute", m.mute);
        setBoolByName("trk_sync", m.trkSync);
        setFracByName("start", m.start);
        setFracByName("window", m.window);
        setFracByName("filter", m.filter);
        setFracByName("feedback", m.feedback);
        setFracByName("level", m.level);
        setFracByName("pan", m.pan);
    }

    private ParameterInstance findExactParam(String name) {
        List<ParameterInstance> params = obj.getParameterInstances();
        if (params == null) return null;
        for (ParameterInstance p : params) {
            if (p.getName() != null && p.getName().equalsIgnoreCase(name)) {
                return p;
            }
        }
        return null;
    }

    private int readIntParam(String name, int fallback) {
        ParameterInstance p = findExactParam(name);
        if (p != null) {
            Object v = p.getValue();
            if (v instanceof Number) return ((Number) v).intValue();
        }
        return fallback;
    }

    private double readFracVal(String name, double fallback) {
        ParameterInstance p = findExactParam(name);
        if (p instanceof ParameterInstanceFrac32) {
            Double v = ((ParameterInstanceFrac32) p).getValue();
            if (v != null) return v;
        }
        return fallback;
    }

    private boolean readBoolExact(String name, boolean fallback) {
        ParameterInstance p = findExactParam(name);
        if (p != null) {
            Object v = p.getValue();
            if (v instanceof Boolean) return (Boolean) v;
            if (v instanceof Number) return ((Number) v).intValue() != 0;
        }
        return fallback;
    }

    private void setIntByName(String name, int val) {
        ParameterInstance p = findExactParam(name);
        if (p instanceof ParameterInstanceInt32) {
            try {
                p.getController().changeValue(Integer.valueOf(val));
            } catch (Throwable ignored) {
                p.setValue(Integer.valueOf(val));
            }
        }
    }

    private void setFracByName(String name, double val) {
        ParameterInstance p = findExactParam(name);
        if (p instanceof ParameterInstanceFrac32) {
            try {
                p.getController().changeValue(Double.valueOf(val));
            } catch (Throwable ignored) {
                p.setValue(Double.valueOf(val));
            }
        }
    }

    private void setBoolByName(String name, boolean val) {
        ParameterInstance p = findExactParam(name);
        if (p != null) {
            Object cur = p.getValue();
            Object next = (cur instanceof Boolean) ? Boolean.valueOf(val) : Integer.valueOf(val ? 1 : 0);
            try {
                p.getController().changeValue(next);
            } catch (Throwable ignored) {
                p.setValue(next);
            }
        }
    }

    @Override
    public boolean tick(double dtSeconds) {
        return true;
    }

    @Override
    public Component getComponent() {
        return this;
    }

    @Override
    public void dispose() {
        UiAnimator.unregister(this);
        super.dispose();
    }

    @Override
    protected void paintGraph(Graphics2D g2, float x, float y, float w, float h, Theme theme) {
        int sel = currentTrack;
        FxNodes.LooperTrackSnapshot[] snaps = FxNodes.getLooperSnapshots(obj);
        float laneH = h / 4.0f;
        float labelW = 40.0f;
        float barX = x + labelW;
        float barW = Math.max(20.0f, w - labelW - 2.0f);

        g2.setFont(FONT_TINY);

        for (int k = 0; k < 4; k++) {
            float ly = y + k * laneH;
            boolean isSel = (k == sel);
            FxNodes.LooperTrackSnapshot s = (snaps != null && k < snaps.length) ? snaps[k] : null;
            TrackMemory m = mem[k];

            int st = (s != null) ? s.state : 0;
            int md = Math.max(0, Math.min(4, (s != null) ? s.mode : m.mode));
            boolean synced = (s != null) ? s.synced : m.trkSync;
            boolean muted = (s != null) ? s.muted : m.mute;
            float phase = (s != null) ? s.phase : 0f;
            float startF = (s != null) ? s.startFrac : (float) (m.start / 64.0);
            float winF = Math.max(0.02f, (s != null) ? s.winFrac : (float) (m.window / 64.0));

            Color modeCol = MODE_COLORS[md];
            Color laneCol = muted ? Color.GRAY
                    : (st == 2 ? COL_REC : (st == 4 ? COL_ODUB : (st == 1 ? COL_ARM : modeCol)));

            if (isSel) {
                g2.setColor(withAlpha(laneCol, 34));
                g2.fill(new Rectangle2D.Float(x, ly + 0.5f, w, laneH - 1f));
                g2.setColor(withAlpha(laneCol, 190));
                g2.fill(new Rectangle2D.Float(x, ly + 1f, 2.5f, laneH - 2f));
            }

            if (k > 0) {
                g2.setStroke(STROKE_GRID);
                g2.setColor(withAlpha(theme.getGraphGridColor(), 110));
                g2.draw(new Line2D.Float(x, ly, x + w, ly));
            }

            g2.setColor(isSel ? laneCol : withAlpha(theme.getGraphGridColor(), 220));
            String tag = "T" + (k + 1) + (synced ? " S" : " F");
            g2.drawString(tag, x + 4.5f, ly + laneH * 0.65f);

            float ty = ly + 2.5f;
            float th = Math.max(6f, laneH - 5f);
            g2.setColor(withAlpha(theme.getGraphGridColor(), 65));
            g2.fill(new Rectangle2D.Float(barX, ty, barW, th));

            if (st > 0) {
                float wx = barX + startF * barW;
                float ww = Math.min(barW - (wx - barX), winF * barW);
                g2.setColor(withAlpha(laneCol, st == 5 ? 40 : 85));
                g2.fill(new Rectangle2D.Float(wx, ty, ww, th));
                g2.setStroke(STROKE_GRID);
                g2.setColor(withAlpha(laneCol, 190));
                g2.draw(new Rectangle2D.Float(wx, ty, ww, th));

                float px = wx + phase * ww;
                g2.setStroke(STROKE_CURVE);
                g2.setColor(st == 2 ? COL_REC : (st == 4 ? COL_ODUB : Color.WHITE));
                g2.draw(new Line2D.Float(px, ty, px, ty + th));
            }

            String info = muted ? "MUTE"
                    : (st == 2 ? "REC" : (st == 4 ? "ODUB" : (st == 1 ? "ARM" : (st == 5 ? "STOP"
                    : (st == 3 ? MODE_SHORT[md] : MODE_SHORT[md])))));
            g2.setColor(withAlpha(laneCol, st == 0 ? 110 : 230));
            g2.drawString(info, barX + barW - 22f, ly + laneH * 0.66f);
        }
    }
}
