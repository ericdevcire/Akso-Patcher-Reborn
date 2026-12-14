package axoloti.swingui.menus;

import axoloti.preferences.Preferences;
import axoloti.swingui.MainFrame;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.lang.ref.WeakReference;
import java.util.List;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;

/**
 * Open Recent submenu that always stays in sync with Preferences.
 */
public class RecentFileMenu extends JMenu {

    private Runnable prefsListener;

    public RecentFileMenu() {
        initComponent();
    }

    private void initComponent() {
        axoloti.ai.AiPatcherMenuBinder.ensureStarted();
        rebuild();
        addMenuListener(new MenuListener() {
            @Override
            public void menuSelected(MenuEvent e) {
                rebuild();
            }

            @Override
            public void menuDeselected(MenuEvent e) {
            }

            @Override
            public void menuCanceled(MenuEvent e) {
            }
        });

        final WeakReference<RecentFileMenu> ref = new WeakReference<>(this);
        prefsListener = new Runnable() {
            @Override
            public void run() {
                final RecentFileMenu menu = ref.get();
                if (menu == null) {
                    Preferences.removeRecentFilesListener(this);
                    return;
                }
                if (SwingUtilities.isEventDispatchThread()) {
                    menu.rebuild();
                } else {
                    SwingUtilities.invokeLater(menu::rebuild);
                }
            }
        };
        Preferences.addRecentFilesListener(prefsListener);
    }

    public void rebuild() {
        removeAll();
        List<String> recent = Preferences.getPreferences().getRecentFiles();
        if (recent == null || recent.isEmpty()) {
            JMenuItem empty = new JMenuItem("No recent files");
            empty.setEnabled(false);
            add(empty);
        } else {
            for (int i = recent.size() - 1; i >= 0; i--) {
                final String path = recent.get(i);
                if (path == null || path.isEmpty()) {
                    continue;
                }
                JMenuItem mi = new JMenuItem(path);
                mi.setActionCommand("open:" + path);
                mi.addActionListener(new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent e) {
                        Preferences.getPreferences().addRecentFile(path);
                        if (MainFrame.mainframe != null) {
                            MainFrame.mainframe.actionPerformed(e);
                        }
                    }
                });
                add(mi);
            }
        }
        revalidate();
        repaint();
    }
}
