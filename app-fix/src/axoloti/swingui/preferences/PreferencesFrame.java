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
package axoloti.swingui.preferences;

import axoloti.live.host.HostDeviceManager;
import axoloti.objectlibrary.AxoFileLibrary;
import axoloti.objectlibrary.AxoGitLibrary;
import axoloti.objectlibrary.AxolotiLibrary;
import axoloti.preferences.Preferences;
import axoloti.swingui.dialogs.AxolotiLibraryEditor;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

/**
 * Akso Preferences dialog with Host Audio In/Out and MIDI In/Out selection
 * for standalone Live mode without a connected Akso Core.
 */
public class PreferencesFrame extends JDialog {

    private JComboBox<String> comboAudioIn;
    private JComboBox<String> comboAudioOut;
    private JComboBox<Integer> comboBufferSize;
    private JComboBox<String> comboMidiIn;
    private JComboBox<String> comboMidiOut;
    private JButton btnTestAudio;
    private JButton btnRefreshDevices;

    private JTextField jTextFieldPollInterval;
    private JComboBox<String> jComboBoxDialMode;
    private JComboBox<String> mouseWheelComboBox;
    private JCheckBox jCheckBoxNoMouseReCenter;
    private JCheckBox jControllerEnabled;
    private JTextField jTextFieldController;
    private JLabel txtFavDir;
    private JButton btnFavDir;

    private JTable jLibraryTable;
    private JButton jAddLibBtn;
    private JButton jDelLibBtn;
    private JButton jEditLib;
    private JButton jResetLib;
    private JButton jLibStatus;

    private JButton jButtonSave;
    private JButton jButtonCancel;

    public PreferencesFrame() {
        super();
        setTitle("Preferences");
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        initComponents();
        loadFromPreferences();
        pack();
        setMinimumSize(new Dimension(640, 580));
        setLocationRelativeTo(null);
        setModal(true);
        setVisible(true);
    }

    private void initComponents() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        JPanel center = new JPanel(new GridBagLayout());
        GridBagConstraints rc = new GridBagConstraints();
        rc.gridx = 0;
        rc.weightx = 1.0;
        rc.fill = GridBagConstraints.HORIZONTAL;
        rc.insets = new Insets(0, 0, 8, 0);

        rc.gridy = 0;
        center.add(buildAudioMidiPanel(), rc);

        rc.gridy = 1;
        center.add(buildGeneralPanel(), rc);

        rc.gridy = 2;
        rc.weighty = 1.0;
        rc.fill = GridBagConstraints.BOTH;
        center.add(buildLibrariesPanel(), rc);

        root.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        jButtonCancel = new JButton("Cancel");
        jButtonCancel.addActionListener(e -> setVisible(false));
        jButtonSave = new JButton("Save");
        jButtonSave.addActionListener(e -> {
            apply();
            Preferences prefs = Preferences.getPreferences();
            prefs.savePrefs();
            prefs.notifyHostAudioMidiChanged();
            setVisible(false);
        });
        footer.add(jButtonCancel);
        footer.add(jButtonSave);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
    }

    private JPanel buildAudioMidiPanel() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createTitledBorder("Host Audio & MIDI (Live without Core)"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 6, 4, 6);
        c.anchor = GridBagConstraints.WEST;

        // Row 0: Audio Output + Test button
        c.gridx = 0; c.gridy = 0; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("Audio Output:"), c);
        comboAudioOut = new JComboBox<>();
        c.gridx = 1; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(comboAudioOut, c);
        btnTestAudio = new JButton("Test Audio");
        btnTestAudio.setToolTipText("Play a short 440 Hz sine tone on the selected Audio Output");
        btnTestAudio.addActionListener(e -> {
            Object sel = comboAudioOut.getSelectedItem();
            HostDeviceManager.playTestTone(sel != null ? sel.toString() : HostDeviceManager.SYSTEM_DEFAULT);
        });
        c.gridx = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(btnTestAudio, c);

        // Row 1: Audio Input + Buffer Size
        c.gridx = 0; c.gridy = 1; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("Audio Input:"), c);
        comboAudioIn = new JComboBox<>();
        c.gridx = 1; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(comboAudioIn, c);

        JPanel bufPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        bufPanel.add(new JLabel("Buffer:"));
        comboBufferSize = new JComboBox<>();
        for (int bs : HostDeviceManager.SUPPORTED_BUFFER_SIZES) {
            comboBufferSize.addItem(bs);
        }
        bufPanel.add(comboBufferSize);
        c.gridx = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(bufPanel, c);

        // Row 2: MIDI Input + Refresh button
        c.gridx = 0; c.gridy = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("MIDI Input:"), c);
        comboMidiIn = new JComboBox<>();
        c.gridx = 1; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(comboMidiIn, c);
        btnRefreshDevices = new JButton("Refresh");
        btnRefreshDevices.setToolTipText("Re-scan connected Audio and MIDI devices");
        btnRefreshDevices.addActionListener(e -> populateAudioMidiDevices(
                getSelectedString(comboAudioIn),
                getSelectedString(comboAudioOut),
                getSelectedString(comboMidiIn),
                getSelectedString(comboMidiOut)));
        c.gridx = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(btnRefreshDevices, c);

        // Row 3: MIDI Output
        c.gridx = 0; c.gridy = 3; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("MIDI Output:"), c);
        comboMidiOut = new JComboBox<>();
        c.gridx = 1; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(comboMidiOut, c);
        JLabel srLabel = new JLabel("48 kHz");
        srLabel.setEnabled(false);
        c.gridx = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(srLabel, c);

        return p;
    }

    private JPanel buildGeneralPanel() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createTitledBorder("General & Controls"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 6, 3, 6);
        c.anchor = GridBagConstraints.WEST;

        // Row 0: Poll interval + Dial mode
        c.gridx = 0; c.gridy = 0; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("Poll Interval (ms):"), c);
        jTextFieldPollInterval = new JTextField(6);
        c.gridx = 1; c.weightx = 0.3; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(jTextFieldPollInterval, c);

        c.gridx = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("Dial Mouse:"), c);
        jComboBoxDialMode = new JComboBox<>(new String[]{"Vertical", "Angular"});
        c.gridx = 3; c.weightx = 0.7; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(jComboBoxDialMode, c);

        // Row 1: Mouse wheel + No recenter
        c.gridx = 0; c.gridy = 1; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("Mouse Wheel:"), c);
        mouseWheelComboBox = new JComboBox<>(new String[]{"Zoom", "Pan"});
        c.gridx = 1; c.weightx = 0.3; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(mouseWheelComboBox, c);

        jCheckBoxNoMouseReCenter = new JCheckBox("Do not recenter mouse on drag");
        c.gridx = 2; c.gridwidth = 2; c.weightx = 0.7; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(jCheckBoxNoMouseReCenter, c);
        c.gridwidth = 1;

        // Row 2: Controller object
        jControllerEnabled = new JCheckBox("Controller Object:");
        jControllerEnabled.addActionListener(e -> jTextFieldController.setEnabled(jControllerEnabled.isSelected()));
        c.gridx = 0; c.gridy = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(jControllerEnabled, c);
        jTextFieldController = new JTextField();
        c.gridx = 1; c.gridwidth = 3; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(jTextFieldController, c);
        c.gridwidth = 1;

        // Row 3: Favourites dir
        c.gridx = 0; c.gridy = 3; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("Favourites Dir:"), c);
        txtFavDir = new JLabel("");
        c.gridx = 1; c.gridwidth = 2; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(txtFavDir, c);
        btnFavDir = new JButton("Select...");
        btnFavDir.addActionListener(e -> chooseFavouriteDir());
        c.gridx = 3; c.gridwidth = 1; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(btnFavDir, c);

        return p;
    }

    private JPanel buildLibrariesPanel() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBorder(BorderFactory.createTitledBorder("Libraries"));

        DefaultTableModel model = new DefaultTableModel(
                new Object[][]{},
                new String[]{"Type", "Id", "Location", "Enabled"}
        ) {
            final Class<?>[] types = new Class<?>[]{String.class, String.class, String.class, Boolean.class};
            final boolean[] canEdit = new boolean[]{false, false, false, true};

            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return types[columnIndex];
            }

            @Override
            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return canEdit[columnIndex];
            }
        };

        jLibraryTable = new JTable(model);
        jLibraryTable.setFillsViewportHeight(true);
        jLibraryTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent me) {
                if (me.getClickCount() == 2) {
                    Point pt = me.getPoint();
                    int row = jLibraryTable.rowAtPoint(pt);
                    if (row >= 0) {
                        editLibraryRow(row);
                    }
                }
            }
        });

        JScrollPane scroll = new JScrollPane(jLibraryTable);
        scroll.setPreferredSize(new Dimension(560, 130));
        p.add(scroll, BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        jAddLibBtn = new JButton("Add");
        jAddLibBtn.addActionListener(e -> addLibrary());
        jDelLibBtn = new JButton("Delete");
        jDelLibBtn.addActionListener(e -> deleteSelectedLibrary());
        jEditLib = new JButton("Edit");
        jEditLib.addActionListener(e -> {
            int row = jLibraryTable.getSelectedRow();
            if (row >= 0) {
                editLibraryRow(row);
            }
        });
        jResetLib = new JButton("Reset All");
        jResetLib.addActionListener(e -> resetLibraries());
        jLibStatus = new JButton("Status");
        jLibStatus.addActionListener(e -> showLibraryStatus());

        btns.add(jAddLibBtn);
        btns.add(jDelLibBtn);
        btns.add(jEditLib);
        btns.add(jResetLib);
        btns.add(jLibStatus);
        p.add(btns, BorderLayout.SOUTH);

        return p;
    }

    private void loadFromPreferences() {
        Preferences prefs = Preferences.getPreferences();
        populateAudioMidiDevices(
                prefs.getAudioInputDevice(),
                prefs.getAudioOutputDevice(),
                prefs.getMidiInputDevice(),
                prefs.getMidiOutputDevice()
        );
        comboBufferSize.setSelectedItem(prefs.getAudioBufferSize());

        jTextFieldPollInterval.setText(Integer.toString(prefs.getPollInterval()));
        jComboBoxDialMode.setSelectedItem(Boolean.TRUE.equals(prefs.getMouseDialAngular()) ? "Angular" : "Vertical");
        mouseWheelComboBox.setSelectedItem(Boolean.TRUE.equals(prefs.getMouseWheelPan()) ? "Pan" : "Zoom");
        jCheckBoxNoMouseReCenter.setSelected(prefs.getMouseDoNotRecenterWhenAdjustingControls());
        jControllerEnabled.setSelected(prefs.isControllerEnabled());
        jTextFieldController.setText(prefs.getControllerObject() != null ? prefs.getControllerObject() : "");
        jTextFieldController.setEnabled(prefs.isControllerEnabled());
        txtFavDir.setText(prefs.getFavouriteDir() != null ? prefs.getFavouriteDir() : "");
        populateLibrary();
    }

    private void populateAudioMidiDevices(String selAudioIn, String selAudioOut,
            String selMidiIn, String selMidiOut) {
        fillCombo(comboAudioIn, HostDeviceManager.listAudioInputs(), selAudioIn);
        fillCombo(comboAudioOut, HostDeviceManager.listAudioOutputs(), selAudioOut);
        fillCombo(comboMidiIn, HostDeviceManager.listMidiInputs(), selMidiIn);
        fillCombo(comboMidiOut, HostDeviceManager.listMidiOutputs(), selMidiOut);
    }

    private static void fillCombo(JComboBox<String> combo, List<String> items, String selected) {
        combo.removeAllItems();
        boolean found = false;
        for (String item : items) {
            combo.addItem(item);
            if (item.equals(selected)) {
                found = true;
            }
        }
        if (selected != null && !selected.isEmpty() && !found) {
            combo.addItem(selected);
        }
        if (selected != null && !selected.isEmpty()) {
            combo.setSelectedItem(selected);
        } else if (combo.getItemCount() > 0) {
            combo.setSelectedIndex(0);
        }
    }

    private static String getSelectedString(JComboBox<String> combo) {
        Object o = combo.getSelectedItem();
        return o != null ? o.toString() : "";
    }

    void apply() {
        Preferences prefs = Preferences.getPreferences();
        prefs.setAudioInputDevice(getSelectedString(comboAudioIn));
        prefs.setAudioOutputDevice(getSelectedString(comboAudioOut));
        Object bs = comboBufferSize.getSelectedItem();
        if (bs instanceof Integer) {
            prefs.setAudioBufferSize((Integer) bs);
        }
        prefs.setMidiInputDevice(getSelectedString(comboMidiIn));
        prefs.setMidiOutputDevice(getSelectedString(comboMidiOut));

        try {
            prefs.setPollInterval(Integer.parseInt(jTextFieldPollInterval.getText().trim()));
        } catch (NumberFormatException ignored) {
        }
        prefs.setMouseDialAngular("Angular".equals(jComboBoxDialMode.getSelectedItem()));
        prefs.setMouseWheelPan("Pan".equals(mouseWheelComboBox.getSelectedItem()));
        prefs.setMouseDoNotRecenterWhenAdjustingControls(jCheckBoxNoMouseReCenter.isSelected());
        prefs.setControllerObject(jTextFieldController.getText().trim());
        prefs.setControllerEnabled(jControllerEnabled.isSelected());

        DefaultTableModel model = (DefaultTableModel) jLibraryTable.getModel();
        for (int r = 0; r < model.getRowCount(); r++) {
            String id = (String) model.getValueAt(r, 1);
            Boolean enabled = (Boolean) model.getValueAt(r, 3);
            if (id != null && enabled != null) {
                prefs.enableLibrary(id, enabled);
            }
        }
    }

    final void populateLibrary() {
        DefaultTableModel model = (DefaultTableModel) jLibraryTable.getModel();
        model.setRowCount(0);
        for (AxolotiLibrary lib : Preferences.getPreferences().getLibraries()) {
            model.addRow(new Object[]{lib.getType(), lib.getId(), lib.getLocalLocation(), lib.getEnabled()});
        }
    }

    private void chooseFavouriteDir() {
        Preferences prefs = Preferences.getPreferences();
        JFileChooser fc = new JFileChooser(prefs.getCurrentFileDirectory());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setAcceptAllFileFilterUsed(false);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                String dir = fc.getSelectedFile().getCanonicalPath();
                prefs.setFavouriteDir(dir);
                txtFavDir.setText(dir);
            } catch (IOException ex) {
                Logger.getLogger(PreferencesFrame.class.getName()).log(Level.SEVERE, null, ex);
            }
        }
    }

    private void addLibrary() {
        AxolotiLibraryEditor editor = new AxolotiLibraryEditor(null, true);
        AxolotiLibrary edited = editor.getLibrary();
        if (edited != null && edited.getId() != null && !edited.getId().isEmpty()) {
            Preferences.getPreferences().updateLibrary(edited.getId(), edited);
            populateLibrary();
        }
    }

    private void deleteSelectedLibrary() {
        int row = jLibraryTable.getSelectedRow();
        if (row >= 0) {
            String id = (String) jLibraryTable.getModel().getValueAt(row, 1);
            Preferences.getPreferences().removeLibrary(id);
            populateLibrary();
        }
    }

    private void editLibraryRow(int row) {
        String id = (String) jLibraryTable.getModel().getValueAt(row, 1);
        AxolotiLibrary lib = Preferences.getPreferences().getLibrary(id);
        if (lib != null) {
            AxolotiLibraryEditor editor = new AxolotiLibraryEditor(null, true, lib);
            AxolotiLibrary edited = editor.getLibrary();
            if (edited != null && edited.getId() != null && !edited.getId().isEmpty()) {
                Preferences.getPreferences().updateLibrary(id, edited);
                populateLibrary();
            }
        }
    }

    private void resetLibraries() {
        int res = JOptionPane.showConfirmDialog(
                this,
                "Reset libraries to default settings?",
                "Reset Libraries",
                JOptionPane.YES_NO_OPTION);
        if (res == JOptionPane.YES_OPTION) {
            Preferences.getPreferences().resetLibraries(false);
            populateLibrary();
        }
    }

    private void showLibraryStatus() {
        for (AxolotiLibrary lib : Preferences.getPreferences().getLibraries()) {
            if (lib instanceof AxoGitLibrary || lib instanceof AxoFileLibrary) {
                lib.reportStatus();
            }
        }
    }
}
