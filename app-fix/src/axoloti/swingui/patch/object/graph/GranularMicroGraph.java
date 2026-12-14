package axoloti.swingui.patch.object.graph;

import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.preferences.Theme;
import axoloti.swingui.animation.UiAnimator;
import axoloti.utils.Constants;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * GRM-Atelier-inspired interactive multi-point granular cloud visualizer.
 *
 * - Each point owns its own complete set of granular settings (position, size,
 *   density, pitch, spray, spread, feedback, mix, freeze, reverse).
 * - Click / drag a point to select it and edit its controls live.
 * - Clean "+ Point" and "- Remove" buttons directly below the graph.
 * - Crisp micro-pixel grain particles animated at 60 fps per point (100% host-side).
 */
public final class GranularMicroGraph extends MicroGraphPanel implements UiAnimator.Animated {

    private static final int MAX_POINTS = 8;
    private static final int MAX_PARTICLES = 96;
    private static final float BAR_HEIGHT = 18f;
    private static final Stroke STROKE_DASH = new BasicStroke(
            0.85f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 0f, new float[]{2.5f, 3.0f}, 0f);
    private static final Stroke STROKE_SELECT = new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    private static final Color[] POINT_PALETTE = {
        new Color(0x3B, 0x82, 0xD6), // steel blue
        new Color(0xD9, 0x4E, 0x4E), // coral red
        new Color(0x3A, 0xA6, 0x6E), // sage green
        new Color(0xD9, 0xA1, 0x36), // warm amber
        new Color(0x8E, 0x5E, 0xC4), // muted violet
        new Color(0x2F, 0x9E, 0xA8), // slate teal
        new Color(0xC9, 0x67, 0x8B), // dusty rose
        new Color(0x6E, 0x7A, 0x8E)  // graphite blue
    };

    private static final class GrainPoint {
        int colorIdx;
        double position;
        double pitch;
        double size;
        double density;
        double spray;
        double spread;
        double feedback;
        double mix;
        boolean freeze;
        boolean reverse;
        double pulse;
        double spawnAccum;

        GrainPoint(int colorIdx) {
            this.colorIdx = colorIdx;
        }

        GrainPoint copyAt(int newColorIdx, double newPos, double newPitch) {
            GrainPoint p = new GrainPoint(newColorIdx);
            p.position = newPos;
            p.pitch = newPitch;
            p.size = this.size;
            p.density = this.density;
            p.spray = this.spray;
            p.spread = this.spread;
            p.feedback = this.feedback;
            p.mix = this.mix;
            p.freeze = this.freeze;
            p.reverse = this.reverse;
            p.pulse = 1.0;
            return p;
        }
    }

    private static final class GrainParticle {
        boolean active;
        double x, y;
        double vx, vy;
        double age, life;
        double feedback;
        int colorIdx;
        boolean frozen;
    }

    private final List<GrainPoint> points = new ArrayList<>();
    private final GrainParticle[] particles = new GrainParticle[MAX_PARTICLES];
    private final Random rng = new Random();
    private int selectedIdx = 0;
    private int draggingIdx = -1;
    private int nextColorSeq = 0;
    private boolean applyingToNode = false;
    private double waveScroll = 0.0;

    private final Rectangle2D.Float addBtnRect = new Rectangle2D.Float();
    private final Rectangle2D.Float remBtnRect = new Rectangle2D.Float();
    private int hoveredBtn = 0; // 0=none, 1=add, 2=remove

    public GranularMicroGraph(IAxoObjectInstance obj) {
        super(obj, 184, 98);
        for (int i = 0; i < MAX_PARTICLES; i++) {
            particles[i] = new GrainParticle();
        }

        GrainPoint first = new GrainPoint(nextColorSeq++);
        captureFromNode(first);
        points.add(first);
        selectedIdx = 0;

        setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        setToolTipText("Click/drag points to select & edit controls · Use + Point / - Remove below");

        MouseAdapter ma = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() != MouseEvent.BUTTON1) {
                    return;
                }
                int mx = e.getX();
                int my = e.getY();

                if (addBtnRect.contains(mx, my)) {
                    addNewPoint();
                    e.consume();
                    return;
                }
                if (remBtnRect.contains(mx, my)) {
                    removeSelectedPoint();
                    e.consume();
                    return;
                }

                // Only interact inside plot area above the button bar
                float plotBottom = getHeight() - 3f - BAR_HEIGHT;
                if (my > plotBottom) {
                    return;
                }

                int hit = findNearestPoint(mx, my, 10.0);
                if (hit >= 0) {
                    selectPoint(hit);
                    draggingIdx = hit;
                } else {
                    draggingIdx = selectedIdx;
                    movePoint(draggingIdx, toNormX(mx), toNormY(my));
                }
                e.consume();
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (draggingIdx >= 0 && draggingIdx < points.size()) {
                    movePoint(draggingIdx, toNormX(e.getX()), toNormY(e.getY()));
                    e.consume();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                draggingIdx = -1;
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                int h = 0;
                if (addBtnRect.contains(e.getX(), e.getY())) {
                    h = 1;
                } else if (remBtnRect.contains(e.getX(), e.getY())) {
                    h = 2;
                }
                if (h != hoveredBtn) {
                    hoveredBtn = h;
                    setCursor(Cursor.getPredefinedCursor(h != 0 ? Cursor.HAND_CURSOR : Cursor.CROSSHAIR_CURSOR));
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredBtn != 0) {
                    hoveredBtn = 0;
                    repaint();
                }
            }
        };
        addMouseListener(ma);
        addMouseMotionListener(ma);
        UiAnimator.register(this);
    }

    private void addNewPoint() {
        if (points.size() >= MAX_POINTS) {
            return;
        }
        GrainPoint base = points.get(selectedIdx);
        double offsetX = 0.14 + (points.size() % 3) * 0.08;
        double newX = clamp01((base.position + offsetX) % 0.88 + 0.06);
        double newY = clamp01(base.pitch + ((points.size() % 2 == 0) ? 0.14 : -0.14));
        GrainPoint added = base.copyAt(nextColorSeq++, newX, newY);
        points.add(added);
        selectedIdx = points.size() - 1;
        applyPointToNode(added);
        repaint();
    }

    private void removeSelectedPoint() {
        if (points.size() <= 1 || selectedIdx < 0 || selectedIdx >= points.size()) {
            return;
        }
        points.remove(selectedIdx);
        if (selectedIdx >= points.size()) {
            selectedIdx = points.size() - 1;
        }
        applyPointToNode(points.get(selectedIdx));
        repaint();
    }

    private void selectPoint(int idx) {
        if (idx < 0 || idx >= points.size()) {
            return;
        }
        selectedIdx = idx;
        GrainPoint p = points.get(idx);
        p.pulse = 1.0;
        applyPointToNode(p);
        repaint();
    }

    private void movePoint(int idx, double nx, double ny) {
        if (idx < 0 || idx >= points.size()) {
            return;
        }
        GrainPoint p = points.get(idx);
        p.position = nx;
        p.pitch = ny;
        p.pulse = 1.0;
        if (idx == selectedIdx) {
            applyingToNode = true;
            try {
                setNorm(pPosition(), nx);
                setNorm(pPitch(), ny);
            } finally {
                applyingToNode = false;
            }
        }
        repaint();
    }

    private void captureFromNode(GrainPoint p) {
        p.position = clamp01(getNorm(pPosition(), 0.42));
        p.pitch = clamp01(getNorm(pPitch(), 0.50));
        p.size = getNorm(pSize(), 0.42);
        p.density = getNorm(pDensity(), 0.48);
        p.spray = getNorm(pSpray(), 0.25);
        p.spread = getNorm(pSpread(), 0.35);
        p.feedback = getNorm(pFeedback(), 0.22);
        p.mix = getNorm(pMix(), 0.65);
        p.freeze = getBoolParam("freeze");
        p.reverse = getBoolParam("reverse");
    }

    private void applyPointToNode(GrainPoint p) {
        applyingToNode = true;
        try {
            setNorm(pPosition(), p.position);
            setNorm(pPitch(), p.pitch);
            setNorm(pSize(), p.size);
            setNorm(pDensity(), p.density);
            setNorm(pSpray(), p.spray);
            setNorm(pSpread(), p.spread);
            setNorm(pFeedback(), p.feedback);
            setNorm(pMix(), p.mix);
            setBoolParam(p.freeze, "freeze");
            setBoolParam(p.reverse, "reverse");
        } finally {
            applyingToNode = false;
        }
    }

    private static double clamp01(double v) {
        return Math.max(0.04, Math.min(0.96, v));
    }

    private float plotHeight() {
        return Math.max(20f, getHeight() - 6f - BAR_HEIGHT);
    }

    private double toNormX(int mx) {
        float w = Math.max(10f, getWidth() - 10f);
        return clamp01((mx - 5.0) / w);
    }

    private double toNormY(int my) {
        float h = plotHeight();
        return clamp01(1.0 - (my - 3.0) / h);
    }

    private int findNearestPoint(int mx, int my, double maxDist) {
        float w = Math.max(10f, getWidth() - 10f);
        float h = plotHeight();
        int best = -1;
        double bestD = maxDist;
        for (int i = 0; i < points.size(); i++) {
            GrainPoint p = points.get(i);
            double px = 5.0 + p.position * w;
            double py = 3.0 + (1.0 - p.pitch) * h;
            double d = Math.hypot(mx - px, my - py);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private ParameterInstanceFrac32 pPosition() { return findFracParam("position", "pos"); }
    private ParameterInstanceFrac32 pSize()     { return findFracParam("size", "dur", "len"); }
    private ParameterInstanceFrac32 pDensity()  { return findFracParam("density", "dens", "rate"); }
    private ParameterInstanceFrac32 pPitch()    { return findFracParam("pitch", "semi", "transp"); }
    private ParameterInstanceFrac32 pSpray()    { return findFracParam("spray", "jitter", "scatter", "texture"); }
    private ParameterInstanceFrac32 pSpread()   { return findFracParam("spread", "stereo", "pan"); }
    private ParameterInstanceFrac32 pFeedback() { return findFracParam("feedback", "fb"); }
    private ParameterInstanceFrac32 pMix()      { return findFracParam("mix", "wet"); }

    private static Color colorFor(GrainPoint p) {
        return POINT_PALETTE[Math.abs(p.colorIdx) % POINT_PALETTE.length];
    }

    @Override
    public boolean tick(double dtSeconds) {
        if (points.isEmpty()) {
            return false;
        }
        if (!applyingToNode && draggingIdx < 0 && selectedIdx >= 0 && selectedIdx < points.size()) {
            captureFromNode(points.get(selectedIdx));
        }

        GrainPoint sel = points.get(selectedIdx);
        if (!sel.freeze) {
            waveScroll = (waveScroll + dtSeconds * (sel.reverse ? -0.45 : 0.45)) % 1000.0;
        }

        for (GrainPoint p : points) {
            if (p.pulse > 0.0) {
                p.pulse = Math.max(0.0, p.pulse - dtSeconds * 2.8);
            }
            double rate = 2.5 + p.density * p.density * 26.0;
            p.spawnAccum += dtSeconds * rate;
            while (p.spawnAccum >= 1.0) {
                p.spawnAccum -= 1.0;
                emitParticleFrom(p);
            }
        }

        for (GrainParticle gp : particles) {
            if (!gp.active) {
                continue;
            }
            gp.age += dtSeconds;
            if (gp.age >= gp.life) {
                gp.active = false;
                continue;
            }
            gp.x += gp.vx * dtSeconds;
            gp.y += gp.vy * dtSeconds;
        }
        return true;
    }

    private void emitParticleFrom(GrainPoint src) {
        GrainParticle slot = null;
        for (GrainParticle gp : particles) {
            if (!gp.active) {
                slot = gp;
                break;
            }
        }
        if (slot == null) {
            return;
        }
        src.pulse = Math.max(src.pulse, 0.35);
        double pitchSigned = (src.pitch - 0.5) * 2.0;
        double dirX = src.reverse ? -1.0 : 1.0;

        slot.active = true;
        slot.colorIdx = src.colorIdx;
        slot.frozen = src.freeze;
        slot.feedback = src.feedback;
        slot.x = src.position + (rng.nextDouble() - 0.5) * (0.03 + src.spray * 0.28);
        slot.y = src.pitch + (rng.nextDouble() - 0.5) * (0.04 + src.spread * 0.26);
        slot.vx = dirX * (0.04 + (1.0 - src.size) * 0.14) * (0.7 + 0.6 * rng.nextDouble());
        slot.vy = pitchSigned * 0.16 + (rng.nextDouble() - 0.5) * src.spread * 0.12;
        slot.age = 0.0;
        slot.life = 0.30 + src.size * 1.15;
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
        if (points.isEmpty()) {
            return;
        }
        float plotH = Math.max(20f, h - BAR_HEIGHT);
        float barY = y + plotH;

        GrainPoint sel = points.get(selectedIdx);
        int selPitchSemi = (int) Math.round((sel.pitch - 0.5) * 48.0);
        float midY = y + plotH * 0.5f;

        // Subtle architectural grid
        g2.setStroke(STROKE_GRID);
        g2.setColor(theme.getGraphGridColor());
        for (double gx : new double[]{0.25, 0.5, 0.75}) {
            float px = x + (float) (gx * w);
            g2.draw(new Line2D.Float(px, y, px, barY));
        }
        g2.setColor(theme.getGraphAxisColor());
        g2.draw(new Line2D.Float(x, midY, x + w, midY));

        // Ambient buffer waveform contour
        Color waveColor = sel.freeze ? theme.Component_Illuminated : theme.Component_Mid_Dark;
        Path2D.Float wave = new Path2D.Float();
        int wSteps = Math.max(64, (int) w);
        for (int i = 0; i <= wSteps; i++) {
            double u = (double) i / wSteps;
            double s = Math.sin((u * 9.0 + waveScroll) * Math.PI * 2.0) * 0.45
                    + Math.sin((u * 23.0 - waveScroll * 1.3) * Math.PI * 2.0) * 0.30
                    + Math.cos((u * 4.0 + waveScroll * 0.5) * Math.PI * 2.0) * 0.25;
            float px = x + (float) (u * w);
            float py = midY - (float) (s * plotH * 0.24f);
            if (i == 0) { wave.moveTo(px, py); } else { wave.lineTo(px, py); }
        }
        g2.setStroke(STROKE_CURVE_THIN);
        g2.setColor(withAlpha(waveColor, sel.freeze ? 72 : 42));
        g2.draw(wave);

        // Micro-pixel grain particles (compact 1.5 - 2.2 px dust dots)
        for (GrainParticle gp : particles) {
            if (!gp.active) {
                continue;
            }
            double u = gp.age / gp.life;
            double env = Math.sin(u * Math.PI);
            float px = x + (float) (gp.x * w);
            float py = y + (float) ((1.0 - gp.y) * plotH);
            if (py >= barY - 1f || py <= y + 1f) {
                continue;
            }
            Color c = gp.frozen
                    ? theme.Component_Illuminated
                    : POINT_PALETTE[Math.abs(gp.colorIdx) % POINT_PALETTE.length];
            int alpha = (int) (env * 225);
            int sz = (env > 0.55) ? 2 : 1;
            g2.setColor(withAlpha(c, alpha));
            g2.fillRect(Math.round(px), Math.round(py), sz, sz);
            if (gp.feedback > 0.35 && env > 0.4) {
                g2.setColor(withAlpha(c, (int) (alpha * 0.45 * gp.feedback)));
                g2.fillRect(Math.round(px - 2f), Math.round(py), 1, 1);
            }
        }

        // Interactive multi-point anchor nodes
        for (int i = 0; i < points.size(); i++) {
            GrainPoint p = points.get(i);
            boolean isSel = (i == selectedIdx);
            float px = x + (float) (p.position * w);
            float py = y + (float) ((1.0 - p.pitch) * plotH);
            Color c = p.freeze ? theme.Component_Illuminated : colorFor(p);

            if (isSel && p.spray > 0.04) {
                float sr = (float) (5.0 + p.spray * w * 0.15);
                g2.setStroke(STROKE_DASH);
                g2.setColor(withAlpha(c, 95));
                g2.draw(new Ellipse2D.Float(px - sr, py - sr * 0.65f, sr * 2f, sr * 1.3f));
            }

            if (isSel) {
                g2.setStroke(STROKE_SELECT);
                g2.setColor(withAlpha(c, 190));
                g2.draw(new Ellipse2D.Float(px - 5.5f, py - 5.5f, 11.0f, 11.0f));
            }

            float nr = isSel ? 3.2f : 2.6f;
            g2.setColor(isSel ? c : theme.Object_Default_Background);
            g2.fill(new Ellipse2D.Float(px - nr, py - nr, nr * 2f, nr * 2f));
            g2.setStroke(STROKE_CURVE);
            g2.setColor(c);
            g2.draw(new Ellipse2D.Float(px - nr, py - nr, nr * 2f, nr * 2f));
        }

        // Compact corner HUD
        g2.setFont(Constants.FONT_MONO);
        FontMetrics fm = g2.getFontMetrics();
        g2.setColor(theme.getMutedTextColor());
        String leftLbl = "#" + (selectedIdx + 1) + "/" + points.size();
        g2.drawString(leftLbl, x + 4f, y + fm.getAscent() + 1f);

        String rightLbl = (sel.freeze ? "FRZ · " : "")
                + (sel.reverse ? "REV · " : "")
                + (selPitchSemi >= 0 ? "+" : "") + selPitchSemi + "st";
        g2.drawString(rightLbl, x + w - fm.stringWidth(rightLbl) - 4f, y + fm.getAscent() + 1f);

        // Bottom control bar with "+ Point" and "- Remove" buttons
        g2.setStroke(STROKE_GRID);
        g2.setColor(theme.Object_Border_Unselected);
        g2.draw(new Line2D.Float(x, barY, x + w, barY));

        float btnGap = 4f;
        float btnW = (w - btnGap * 3f) * 0.5f;
        float btnH = BAR_HEIGHT - 4f;
        float by = barY + 2f;
        addBtnRect.setRect(x + btnGap, by, btnW, btnH);
        remBtnRect.setRect(x + btnGap * 2f + btnW, by, btnW, btnH);

        paintMiniButton(g2, addBtnRect, "+ Point", points.size() < MAX_POINTS, hoveredBtn == 1, theme);
        paintMiniButton(g2, remBtnRect, "− Remove", points.size() > 1, hoveredBtn == 2, theme);
    }

    private static void paintMiniButton(Graphics2D g2, Rectangle2D.Float r, String text,
            boolean enabled, boolean hovered, Theme theme) {
        RoundRectangle2D.Float pill = new RoundRectangle2D.Float(r.x, r.y, r.width, r.height, 3f, 3f);
        if (enabled && hovered) {
            g2.setColor(withAlpha(theme.Component_Illuminated, 42));
        } else {
            g2.setColor(theme.Object_TitleBar_Background);
        }
        g2.fill(pill);
        g2.setStroke(STROKE_GRID);
        g2.setColor(enabled && hovered ? theme.Component_Illuminated : theme.Object_Border_Unselected);
        g2.draw(pill);

        g2.setFont(Constants.FONT.deriveFont(9.0f));
        FontMetrics fm = g2.getFontMetrics();
        g2.setColor(enabled ? theme.Object_TitleBar_Foreground : theme.getMutedTextColor());
        float tx = r.x + (r.width - fm.stringWidth(text)) * 0.5f;
        float ty = r.y + (r.height - fm.getHeight()) * 0.5f + fm.getAscent();
        g2.drawString(text, tx, ty);
    }
}
