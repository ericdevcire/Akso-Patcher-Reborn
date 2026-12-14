package axoloti.live.host;

import axoloti.connection.CConnection;
import axoloti.connection.ConnectionStatusListener;
import axoloti.patch.PatchModel;
import axoloti.preferences.Preferences;
import axoloti.preferences.Theme;
import axoloti.swingui.patch.PatchFrame;
import java.awt.Component;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.WeakHashMap;
import javax.swing.JCheckBox;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.SwingUtilities;

/**
 * Keeps the PatchFrame's Live checkbox and menu item enabled when no Akso Core
 * is connected (displaying "Live (Host)"), and stops any active HostLiveSession
 * when the patch window closes.
 */
public final class HostLivePatchBinder {

    private static final Map<PatchFrame, Component> BOUND = new WeakHashMap<>();

    private HostLivePatchBinder() {
    }

    public static void attach(Component component) {
        if (component == null) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            Window w = SwingUtilities.getWindowAncestor(component);
            if (!(w instanceof PatchFrame)) {
                return;
            }
            PatchFrame frame = (PatchFrame) w;
            boolean isNew;
            synchronized (BOUND) {
                isNew = !BOUND.containsKey(frame);
                BOUND.put(frame, component);
            }
            if (isNew) {
                bindFrame(frame);
            }
            refreshCanvasBackground(frame, component);
        });
    }

    private static void bindFrame(final PatchFrame frame) {
        File openedFile = frame.getFile();
        if (openedFile != null && openedFile.isFile()) {
            Preferences.getPreferences().addRecentFile(openedFile.getAbsolutePath());
        }
        final JCheckBox cbLive = getField(frame, "jCheckBoxLive", JCheckBox.class);
        final JCheckBoxMenuItem miLive = getField(frame, "jCheckBoxMenuItemLive", JCheckBoxMenuItem.class);
        final JCheckBoxMenuItem miCordsBg = getField(frame, "jCheckBoxMenuItemCordsInBackground", JCheckBoxMenuItem.class);
        if (miCordsBg != null) {
            miCordsBg.setSelected(true);
        }

        final Runnable refreshLiveUI = () -> {
            boolean coreConnected = CConnection.getConnection().isConnected();
            if (cbLive != null) {
                cbLive.setEnabled(true);
                cbLive.setText(coreConnected ? "Live" : "Live (Host)");
                cbLive.setToolTipText(coreConnected
                        ? "Compile and run live on connected Akso Core"
                        : "Run patch live on Host Audio/MIDI (no Akso Core connected)");
            }
            if (miLive != null) {
                miLive.setEnabled(true);
                miLive.setText(coreConnected ? "Live" : "Live (Host)");
            }
        };

        // Initial state
        refreshLiveUI.run();
        axoloti.ai.AiPatcherMenuBinder.attachToPatchFrame(frame);

        // Keep enabled whenever connection state changes (run after PatchFrame's own showConnect1)
        final ConnectionStatusListener listener = new ConnectionStatusListener() {
            @Override
            public void showConnect() {
                SwingUtilities.invokeLater(refreshLiveUI);
            }

            @Override
            public void showDisconnect() {
                SwingUtilities.invokeLater(refreshLiveUI);
            }
        };
        CConnection.getConnection().addConnectionStatusListener(listener);

        // Stop Host Live cleanly if the patch window is closed
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                stopIfOwned(frame);
            }

            @Override
            public void windowClosed(WindowEvent e) {
                stopIfOwned(frame);
                CConnection.getConnection().removeConnectionStatusListener(listener);
            }
        });
    }

    public static void syncLiveSelection(PatchModel model, boolean live) {
        if (model == null) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            synchronized (BOUND) {
                for (Map.Entry<PatchFrame, Component> entry : BOUND.entrySet()) {
                    PatchFrame frame = entry.getKey();
                    Component canvas = entry.getValue();
                    if (frame != null && frame.getDModel() == model) {
                        JCheckBox cb = getField(frame, "jCheckBoxLive", JCheckBox.class);
                        JCheckBoxMenuItem mi = getField(frame, "jCheckBoxMenuItemLive", JCheckBoxMenuItem.class);
                        if (cb != null && cb.isSelected() != live) {
                            cb.setSelected(live);
                        }
                        if (mi != null && mi.isSelected() != live) {
                            mi.setSelected(live);
                        }
                        if (canvas != null) {
                            Theme t = Theme.getCurrentTheme();
                            boolean isLive = live || Boolean.TRUE.equals(model.getLocked());
                            canvas.setBackground(isLive ? t.Patch_Locked_Background : t.Patch_Unlocked_Background);
                            canvas.repaint();
                        }
                    }
                }
            }
        });
    }

    private static void refreshCanvasBackground(PatchFrame frame, Component canvas) {
        if (frame == null || canvas == null) {
            return;
        }
        PatchModel pm = frame.getDModel();
        boolean isLive = pm != null && (Boolean.TRUE.equals(pm.getLocked()) || HostLiveSession.isActiveFor(pm));
        Theme t = Theme.getCurrentTheme();
        canvas.setBackground(isLive ? t.Patch_Locked_Background : t.Patch_Unlocked_Background);
        canvas.repaint();
    }

    private static void stopIfOwned(PatchFrame frame) {
        try {
            PatchModel pm = frame.getDModel();
            if (pm != null && HostLiveSession.isActiveFor(pm)) {
                HostLiveSession.stopActive();
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T getField(Object target, String name, Class<T> type) {
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                Object v = f.get(target);
                if (type.isInstance(v)) {
                    return (T) v;
                }
                return null;
            } catch (NoSuchFieldException ex) {
                c = c.getSuperclass();
            } catch (IllegalAccessException ex) {
                return null;
            }
        }
        return null;
    }
}
