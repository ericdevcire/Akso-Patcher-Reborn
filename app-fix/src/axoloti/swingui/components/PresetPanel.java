package axoloti.swingui.components;

import axoloti.abstractui.PatchView;
import axoloti.mvc.IView;
import axoloti.patch.PatchModel;
import axoloti.patch.PresetManager;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.beans.PropertyChangeEvent;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.SwingUtilities;
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;

/**
 * Akso fix: whole-patch presets in the patch window.
 *
 * Replaces the old Recall/Edit bar (presets holding only some parameters)
 * with a preset selector in the toolbar and a "Preset" menu in the patch
 * window's menu bar: list, favourites, add, save, rename, duplicate, delete,
 * reorder. Same class name and public API as before, so PatchFrame is
 * unchanged.
 */
public class PresetPanel extends JPanel implements IView<PatchModel> {

    private static final Logger LOG = Logger.getLogger(PresetPanel.class.getName());
    private static final String STAR = "★ ";

    private final PatchView patchView;
    private final PatchModel patchModel;
    private final PresetManager presets;

    private final JComboBox<String> combo = new JComboBox<>();
    private final JButton prevButton = new CompactIconButton("◀");
    private final JButton nextButton = new CompactIconButton("▶");
    private final JButton favButton = new CompactIconButton("☆");
    private final JMenu menu = new JMenu("Preset");

    /** Preset last recalled or saved, from 1; 0 = none. */
    private int current = 0;
    private boolean live = false;
    private int liveNPresets = 0;
    private int liveNEntries = 0;
    private boolean updatingCombo = false;
    private boolean menuInstalled = false;
    private javax.swing.Timer followTimer;

    public PresetPanel(PatchView patchView) {
        this.patchView = patchView;
        this.patchModel = patchView.getDModel();
        this.presets = new PresetManager(patchModel);
        initComponents();
        patchModel.getController().addView(this);
        refresh();
    }

    private void initComponents() {
        setAlignmentX(0.0F);
        setLayout(new BoxLayout(this, BoxLayout.LINE_AXIS));
        add(new JLabel("Preset "));
        combo.setToolTipText("Choose a preset: it is applied to the whole patch (and to the board when Live)");
        combo.setPrototypeDisplayValue("00 ★ a rather long preset name");
        combo.setMaximumSize(new Dimension(260, 28));
        combo.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (updatingCombo) {
                    return;
                }
                int i = combo.getSelectedIndex() + 1;
                if (i >= 1 && i <= presets.size()) {
                    recall(i);
                }
            }
        });
        add(combo);
        prevButton.setToolTipText("Previous preset");
        prevButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                step(-1);
            }
        });
        nextButton.setToolTipText("Next preset");
        nextButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                step(+1);
            }
        });
        favButton.setToolTipText("Add this preset to favourites / remove it");
        favButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (current > 0) {
                    presets.setFavourite(current, !presets.isFavourite(current));
                }
            }
        });
        JButton addButton = new CompactIconButton("+");
        addButton.setToolTipText("New preset from the current state of all controls");
        addButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                addPreset();
            }
        });
        final CompactIconButton graphsButton = new CompactIconButton("◈");
        graphsButton.setToolTipText("Expand / collapse all visual micro-graphs in this patch (0% Core DSP)");
        graphsButton.addActionListener(new ActionListener() {
            private boolean allExpanded = false;

            @Override
            public void actionPerformed(ActionEvent e) {
                allExpanded = !allExpanded;
                graphsButton.setAccentActive(allExpanded);
                graphsButton.repaint();
                if (patchView instanceof axoloti.swingui.patch.PatchViewSwing) {
                    axoloti.swingui.patch.PatchViewSwing pvs = (axoloti.swingui.patch.PatchViewSwing) patchView;
                    for (axoloti.abstractui.IAxoObjectInstanceView ov : pvs.getObjectInstanceViews()) {
                        if (ov instanceof axoloti.swingui.patch.object.AxoObjectInstanceView) {
                            try {
                                ((axoloti.swingui.patch.object.AxoObjectInstanceView) ov).setGraphExpanded(allExpanded);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    pvs.layers.revalidate();
                    pvs.layers.repaint();
                }
            }
        });
        final JButton themeButton = new CompactIconButton(axoloti.preferences.Theme.getCurrentTheme().isDark() ? "☀" : "☾");
        themeButton.setToolTipText("Switch Atelier Light / Atelier Dark theme");
        themeButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                axoloti.preferences.Theme.toggleLightDark();
                themeButton.setText(axoloti.preferences.Theme.getCurrentTheme().isDark() ? "☀" : "☾");
                if (patchView instanceof axoloti.swingui.patch.PatchViewSwing) {
                    axoloti.swingui.patch.PatchViewSwing pvs = (axoloti.swingui.patch.PatchViewSwing) patchView;
                    axoloti.preferences.Theme t = axoloti.preferences.Theme.getCurrentTheme();
                    boolean isLive = pvs.isLocked() || axoloti.live.host.HostLiveSession.isActiveFor(pvs.getDModel());
                    pvs.layers.setBackground(isLive ? t.Patch_Locked_Background : t.Patch_Unlocked_Background);
                    pvs.layers.repaint();
                }
                for (Window w : Window.getWindows()) {
                    if (w.isShowing()) {
                        w.repaint();
                    }
                }
            }
        });
        add(prevButton);
        add(javax.swing.Box.createHorizontalStrut(3));
        add(nextButton);
        add(javax.swing.Box.createHorizontalStrut(3));
        add(favButton);
        add(javax.swing.Box.createHorizontalStrut(3));
        add(addButton);
        add(javax.swing.Box.createHorizontalStrut(8));
        add(graphsButton);
        add(javax.swing.Box.createHorizontalStrut(3));
        add(themeButton);

        // Follow preset changes made elsewhere (MIDI, undo, knobs moved back):
        // show the preset whose values match all controls.
        followTimer = new javax.swing.Timer(500, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!isShowing()) {
                    return;
                }
                int m = presets.findMatching(current);
                if (m > 0 && m != current) {
                    current = m;
                    refresh();
                }
            }
        });
        followTimer.start();

        menu.addMenuListener(new MenuListener() {
            @Override
            public void menuSelected(MenuEvent e) {
                buildMenu();
            }

            @Override
            public void menuDeselected(MenuEvent e) {
            }

            @Override
            public void menuCanceled(MenuEvent e) {
            }
        });
    }

    // --------------------------------------------------------------- menu bar

    @Override
    public void addNotify() {
        super.addNotify();
        if (menuInstalled) {
            return;
        }
        Window w = SwingUtilities.getWindowAncestor(this);
        if (w instanceof JFrame) {
            JMenuBar bar = ((JFrame) w).getJMenuBar();
            if (bar != null) {
                int pos = bar.getMenuCount();
                for (int k = 0; k < bar.getMenuCount(); k++) {
                    JMenu m = bar.getMenu(k);
                    if (m != null && "Window".equals(m.getText())) {
                        pos = k;
                        break;
                    }
                }
                bar.add(menu, pos);
                bar.revalidate();
                menuInstalled = true;
            }
        }
    }

    private JMenuItem item(String text, boolean enabled, ActionListener l) {
        JMenuItem mi = new JMenuItem(text);
        mi.setEnabled(enabled);
        mi.addActionListener(l);
        return mi;
    }

    private String quoted(int i) {
        return "“" + presets.getName(i) + "”";
    }

    private void buildMenu() {
        menu.removeAll();
        final int n = presets.size();
        final boolean has = current >= 1 && current <= n;

        boolean anyFav = false;
        for (int i = 1; i <= n; i++) {
            if (presets.isFavourite(i)) {
                if (!anyFav) {
                    JMenuItem h = new JMenuItem("Favourites");
                    h.setEnabled(false);
                    menu.add(h);
                    anyFav = true;
                }
                final int k = i;
                menu.add(item("   " + STAR + presets.getName(i), true, new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent e) {
                        recall(k);
                    }
                }));
            }
        }
        if (anyFav) {
            menu.addSeparator();
        }

        if (n == 0) {
            JMenuItem none = new JMenuItem("No presets");
            none.setEnabled(false);
            menu.add(none);
        } else {
            JMenuItem h = new JMenuItem("All presets (number = Program Change / CC)");
            h.setEnabled(false);
            menu.add(h);
            ButtonGroup g = new ButtonGroup();
            for (int i = 1; i <= n; i++) {
                final int k = i;
                JRadioButtonMenuItem r = new JRadioButtonMenuItem(
                        i + "  " + (presets.isFavourite(i) ? STAR : "") + presets.getName(i), i == current);
                r.addActionListener(new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent e) {
                        recall(k);
                    }
                });
                g.add(r);
                menu.add(r);
            }
        }
        menu.addSeparator();

        menu.add(item("New Preset (Current State)…", true, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                addPreset();
            }
        }));
        menu.add(item(has ? "Save Current State to " + quoted(current) : "Save Current State", has, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                presets.save(current);
                LOG.log(Level.INFO, "Preset {0} saved", presets.getName(current));
            }
        }));
        menu.add(item(has ? "Rename " + quoted(current) + "…" : "Rename…", has, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                renamePreset();
            }
        }));
        menu.add(item(has ? "Duplicate " + quoted(current) : "Duplicate", has, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                current = presets.duplicate(current);
                refresh();
            }
        }));
        menu.add(item(has ? "Delete " + quoted(current) + "…" : "Delete…", has, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                deletePreset();
            }
        }));
        JCheckBoxMenuItem fav = new JCheckBoxMenuItem("Favourite", has && presets.isFavourite(current));
        fav.setEnabled(has);
        fav.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                presets.setFavourite(current, !presets.isFavourite(current));
            }
        });
        menu.add(fav);
        menu.addSeparator();
        menu.add(item("Move Up (number − 1)", has && current > 1, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                presets.swap(current, current - 1);
                current--;
                refresh();
            }
        }));
        menu.add(item("Move Down (number + 1)", has && current < n, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                presets.swap(current, current + 1);
                current++;
                refresh();
            }
        }));
    }

    // ---------------------------------------------------------------- actions

    private Component dialogParent() {
        return SwingUtilities.getWindowAncestor(this);
    }

    private void recall(int i) {
        presets.recall(i);
        current = i;
        refresh();
    }

    private void step(int d) {
        int n = presets.size();
        if (n == 0) {
            return;
        }
        int i = current + d;
        if (i < 1) {
            i = n;
        } else if (i > n) {
            i = 1;
        }
        recall(i);
    }

    private void addPreset() {
        String def = presets.uniqueName("Preset " + (presets.size() + 1));
        Object r = JOptionPane.showInputDialog(dialogParent(),
                "Name of the new preset (it stores the current state of all controls):",
                "New Preset", JOptionPane.PLAIN_MESSAGE, null, null, def);
        if (r == null) {
            return;
        }
        String name = r.toString().trim();
        if (name.isEmpty()) {
            name = def;
        }
        current = presets.add(name);
        refresh();
        if (live && (presets.size() > liveNPresets || presets.getParameters().size() > liveNEntries)) {
            LOG.log(Level.WARNING, "Preset {0} added. To recall it by MIDI, send the patch again "
                    + "(untick and tick Live): the preset table of the running patch is too small.", name);
        }
    }

    private void renamePreset() {
        Object r = JOptionPane.showInputDialog(dialogParent(), "New name:", "Rename Preset",
                JOptionPane.PLAIN_MESSAGE, null, null, presets.getName(current));
        if (r == null) {
            return;
        }
        String name = r.toString().trim();
        if (!name.isEmpty() && !name.equals(presets.getName(current))) {
            presets.rename(current, name);
        }
    }

    private void deletePreset() {
        int ok = JOptionPane.showConfirmDialog(dialogParent(),
                "Delete preset " + quoted(current) + "?\nThe following presets move up one number "
                + "(Program Change / CC).\nEdit > Undo restores it.",
                "Delete Preset", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) {
            return;
        }
        presets.delete(current);
        current = Math.min(current, presets.size());
        refresh();
    }

    // ------------------------------------------------------------------ state

    private void refresh() {
        int n = presets.size();
        if (current > n) {
            current = n;
        }
        updatingCombo = true;
        try {
            combo.removeAllItems();
            for (int i = 1; i <= n; i++) {
                combo.addItem(i + "  " + (presets.isFavourite(i) ? STAR : "") + presets.getName(i));
            }
            combo.setSelectedIndex(current >= 1 ? current - 1 : -1);
        } finally {
            updatingCombo = false;
        }
        combo.setEnabled(n > 0);
        prevButton.setEnabled(n > 1);
        nextButton.setEnabled(n > 1);
        favButton.setEnabled(current >= 1);
        favButton.setText(current >= 1 && presets.isFavourite(current) ? "★" : "☆");
    }

    /** Called by PatchFrame when the patch goes live or stops. */
    public void showLive(boolean live) {
        this.live = live;
        if (live) {
            // the patch was just compiled with these sizes
            liveNPresets = patchModel.getNPresets();
            liveNEntries = patchModel.getNPresetEntries();
        }
    }

    // ------------------------------------------------------------------- view

    @Override
    public void modelPropertyChange(PropertyChangeEvent evt) {
        if (PatchModel.PATCH_PRESETBANK.is(evt) || PatchModel.PATCH_NPRESETS.is(evt)
                || PatchModel.PATCH_OBJECTINSTANCES.is(evt)) {
            refresh();
        }
    }

    @Override
    public PatchModel getDModel() {
        return patchModel;
    }

    @Override
    public void dispose() {
        followTimer.stop();
        patchModel.getController().removeView(this);
    }

    /**
     * Compact, theme-aware toolbar icon button (28x22) that never triggers macOS Aqua "..." truncation.
     */
    private static final class CompactIconButton extends JButton {
        private static final java.awt.Dimension SIZE = new java.awt.Dimension(28, 22);
        private boolean accentActive = false;

        CompactIconButton(String glyph) {
            super(glyph);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setPreferredSize(SIZE);
            setMinimumSize(SIZE);
            setMaximumSize(SIZE);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        }

        void setAccentActive(boolean active) {
            this.accentActive = active;
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            try {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                axoloti.preferences.Theme t = axoloti.preferences.Theme.getCurrentTheme();
                boolean dark = t.isDark();
                boolean armed = getModel().isArmed() && getModel().isPressed();
                boolean hover = getModel().isRollover();

                java.awt.Color bg = dark
                        ? (armed ? new java.awt.Color(0x3E, 0x42, 0x4B) : (hover ? new java.awt.Color(0x35, 0x39, 0x42) : new java.awt.Color(0x2B, 0x2E, 0x35)))
                        : (armed ? new java.awt.Color(0xE2, 0xE5, 0xEA) : (hover ? new java.awt.Color(0xF5, 0xF7, 0xFA) : java.awt.Color.WHITE));
                java.awt.Color border = dark
                        ? new java.awt.Color(0x4E, 0x52, 0x5C)
                        : new java.awt.Color(0xC8, 0xCC, 0xD2);

                int w = getWidth(), h = getHeight();
                g2.setColor(bg);
                g2.fillRoundRect(1, 1, w - 2, h - 2, 7, 7);
                g2.setColor(border);
                g2.drawRoundRect(1, 1, w - 3, h - 3, 7, 7);

                String text = getText();
                if (text != null && !text.isEmpty()) {
                    java.awt.Color fg;
                    if (!isEnabled()) {
                        fg = dark ? new java.awt.Color(0x66, 0x6A, 0x72) : new java.awt.Color(0xA8, 0xAC, 0xB2);
                    } else if (accentActive) {
                        fg = t.Component_Illuminated;
                    } else {
                        fg = dark ? new java.awt.Color(0xE4, 0xE6, 0xEB) : new java.awt.Color(0x22, 0x24, 0x28);
                    }
                    g2.setColor(fg);
                    g2.setFont(getFont().deriveFont(12.5f));
                    java.awt.FontMetrics fm = g2.getFontMetrics();
                    int tx = (w - fm.stringWidth(text)) / 2;
                    int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                    g2.drawString(text, tx, ty);
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
