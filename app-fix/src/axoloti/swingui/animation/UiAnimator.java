package axoloti.swingui.animation;

import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.Timer;

/**
 * Centralized 60 Hz Swing animation driver for fluid host-side UI graphs and
 * meters. Runs exclusively on the host computer (zero impact on the STM32H7
 * Akso Core) and automatically pauses whenever no registered component is
 * showing on screen.
 */
public final class UiAnimator {

    public interface Animated {
        /** Advance animation by dtSeconds; return true if repaint is needed. */
        boolean tick(double dtSeconds);
        Component getComponent();
    }

    private static final int INTERVAL_MS = 16; // ~60 fps
    private static final List<WeakReference<Animated>> ITEMS = new CopyOnWriteArrayList<>();
    private static long lastNanos = System.nanoTime();

    private static final Timer TIMER = new Timer(INTERVAL_MS, new ActionListener() {
        @Override
        public void actionPerformed(ActionEvent e) {
            long now = System.nanoTime();
            double dt = (now - lastNanos) * 1e-9;
            lastNanos = now;
            if (dt <= 0.0 || dt > 0.2) {
                dt = 1.0 / 60.0;
            }
            int active = 0;
            for (Iterator<WeakReference<Animated>> it = ITEMS.iterator(); it.hasNext(); ) {
                WeakReference<Animated> ref = it.next();
                Animated a = ref.get();
                if (a == null) {
                    ITEMS.remove(ref);
                    continue;
                }
                Component c = a.getComponent();
                if (c != null && c.isShowing()) {
                    active++;
                    if (a.tick(dt)) {
                        c.repaint();
                    }
                }
            }
            if (active == 0 && ITEMS.isEmpty()) {
                TIMER.stop();
            }
        }
    });

    private UiAnimator() {
    }

    public static void register(Animated animated) {
        if (animated == null) {
            return;
        }
        for (WeakReference<Animated> ref : ITEMS) {
            if (ref.get() == animated) {
                ensureRunning();
                return;
            }
        }
        ITEMS.add(new WeakReference<>(animated));
        ensureRunning();
    }

    public static void unregister(Animated animated) {
        for (WeakReference<Animated> ref : ITEMS) {
            Animated a = ref.get();
            if (a == null || a == animated) {
                ITEMS.remove(ref);
            }
        }
        if (ITEMS.isEmpty() && TIMER.isRunning()) {
            TIMER.stop();
        }
    }

    private static void ensureRunning() {
        if (!TIMER.isRunning()) {
            lastNanos = System.nanoTime();
            TIMER.start();
        }
    }
}
