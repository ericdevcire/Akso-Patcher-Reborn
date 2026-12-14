package axoloti.ai;

import axoloti.preferences.Preferences;
import axoloti.swingui.MainFrame;
import axoloti.swingui.patch.PatchFrame;
import axoloti.swingui.preferences.PreferencesFrame;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Injects the "AI" menu into PatchFrame and MainFrame and starts the local
 * Patcher HTTP API server according to Preferences.
 */
public final class AiPatcherMenuBinder {

    private static volatile boolean initialized = false;
    private static volatile boolean mainFrameBound = false;

    private AiPatcherMenuBinder() {
    }

    public static void ensureStarted() {
        if (!initialized) {
            initialized = true;
            // Start local HTTP API server in background if enabled in Preferences
            Thread t = new Thread(() -> {
                AiAgentDetector.getCachedOrDetect();
                PatcherHttpApiServer.syncWithPreferences();
            }, "AksoAiInit");
            t.setDaemon(true);
            t.start();
        }
        bindMainFrameOnce();
    }

    public static void attachToPatchFrame(final PatchFrame frame) {
        ensureStarted();
        if (frame == null) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            JMenuBar bar = frame.getJMenuBar();
            if (bar == null || hasAiMenu(bar)) {
                return;
            }
            bar.add(buildAiMenu(frame));
            bar.revalidate();
            bar.repaint();
        });
    }

    private static void bindMainFrameOnce() {
        if (mainFrameBound) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            if (mainFrameBound || MainFrame.mainframe == null) {
                return;
            }
            JMenuBar bar = MainFrame.mainframe.getJMenuBar();
            if (bar != null && !hasAiMenu(bar)) {
                bar.add(buildAiMenu(null));
                bar.revalidate();
                bar.repaint();
                mainFrameBound = true;
            }
        });
    }

    private static boolean hasAiMenu(JMenuBar bar) {
        for (int i = 0; i < bar.getMenuCount(); i++) {
            JMenu m = bar.getMenu(i);
            if (m != null && "AI".equals(m.getText())) {
                return true;
            }
        }
        return false;
    }

    private static JMenu buildAiMenu(final PatchFrame frame) {
        JMenu menu = new JMenu("AI");
        int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMask();

        JMenuItem miOpen = new JMenuItem("AI Assistant...");
        miOpen.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_I, mask | KeyEvent.SHIFT_DOWN_MASK));
        miOpen.addActionListener(e -> AiAssistantDialog.showFor(
                frame != null ? frame : PatcherApi.getActivePatchFrame(),
                frame != null ? AiPromptBuilder.Mode.CURRENT_PATCH : AiPromptBuilder.Mode.NEW_PATCH));
        menu.add(miOpen);

        JMenuItem miNewPatch = new JMenuItem("New Patch with AI...");
        miNewPatch.addActionListener(e -> AiAssistantDialog.showFor(
                frame != null ? frame : PatcherApi.getActivePatchFrame(),
                AiPromptBuilder.Mode.NEW_PATCH));
        menu.add(miNewPatch);

        JMenuItem miNewObj = new JMenuItem("Create Custom Object (.axo) with AI...");
        miNewObj.addActionListener(e -> AiAssistantDialog.showFor(
                frame != null ? frame : PatcherApi.getActivePatchFrame(),
                AiPromptBuilder.Mode.CUSTOM_OBJECT));
        menu.add(miNewObj);

        menu.addSeparator();

        JMenuItem miPrefs = new JMenuItem("AI Agent Preferences...");
        miPrefs.addActionListener(e -> new PreferencesFrame());
        menu.add(miPrefs);

        JMenuItem miCopyApi = new JMenuItem("Copy Local Patcher API URL");
        miCopyApi.addActionListener(e -> {
            int port = PatcherHttpApiServer.isRunning()
                    ? PatcherHttpApiServer.getBoundPort()
                    : Preferences.getPreferences().getAiApiServerPort();
            String url = "http://127.0.0.1:" + port + "/api/status";
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(url), null);
            JOptionPane.showMessageDialog(frame,
                    "Copied to clipboard:\n" + url
                            + "\n\nEndpoints: /api/status, /api/patches, /api/patch, /api/patch/new, "
                            + "/api/patch/apply, /api/patch/object, /api/patch/connect, /api/patch/param, "
                            + "/api/objects/search, /api/objects/info, /api/objects/create, /api/ai/prompt",
                    "Local Patcher API",
                    JOptionPane.INFORMATION_MESSAGE);
        });
        menu.add(miCopyApi);

        return menu;
    }
}
