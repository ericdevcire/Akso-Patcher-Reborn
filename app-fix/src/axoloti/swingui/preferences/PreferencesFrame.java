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

import axoloti.ai.AiAgentClient;
import axoloti.ai.AiAgentDetector;
import axoloti.ai.AiAgentProvider;
import axoloti.ai.PatcherHttpApiServer;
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
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

/**
 * Akso Preferences dialog with Host Audio In/Out and MIDI In/Out selection
 * for standalone Live mode without a connected Akso Core.
 */
public class PreferencesFrame extends JDialog {

    private JComboBox<String> comboAudioIn;
    private JComboBox<HostDeviceManager.ChannelPair> comboAudioInCh;
    private JComboBox<String> comboAudioOut;
    private JComboBox<HostDeviceManager.ChannelPair> comboAudioOutCh;
    private JComboBox<Integer> comboBufferSize;
    private JComboBox<String> comboMidiIn;
    private JComboBox<String> comboMidiOut;
    private JButton btnTestAudio;
    private JButton btnRefreshDevices;
    private boolean updatingDevices = false;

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

    // AI Agent & Patcher API controls
    private JComboBox<AiAgentProvider> comboAiProvider;
    private JComboBox<String> comboAiModel;
    private JTextField txtAiEndpoint;
    private JPasswordField txtAiApiKey;
    private JCheckBox chkAiApiServer;
    private JTextField txtAiApiPort;
    private JLabel lblAiStatus;
    private JButton btnDetectAi;
    private JButton btnTestAi;
    private boolean updatingAi = false;

    public PreferencesFrame() {
        super();
        setTitle("Preferences");
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        initComponents();
        loadFromPreferences();
        pack();
        setMinimumSize(new Dimension(680, 680));
        setSize(new Dimension(720, 740));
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
        center.add(buildAiAgentPanel(), rc);

        rc.gridy = 2;
        center.add(buildGeneralPanel(), rc);

        rc.gridy = 3;
        rc.weighty = 1.0;
        rc.fill = GridBagConstraints.BOTH;
        center.add(buildLibrariesPanel(), rc);

        JScrollPane mainScroll = new JScrollPane(center);
        mainScroll.setBorder(BorderFactory.createEmptyBorder());
        mainScroll.getVerticalScrollBar().setUnitIncrement(16);
        root.add(mainScroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        jButtonCancel = new JButton("Cancel");
        jButtonCancel.addActionListener(e -> setVisible(false));
        jButtonSave = new JButton("Save");
        jButtonSave.addActionListener(e -> {
            apply();
            Preferences prefs = Preferences.getPreferences();
            prefs.savePrefs();
            prefs.notifyHostAudioMidiChanged();
            PatcherHttpApiServer.syncWithPreferences();
            prefs.notifyAiConfigChanged();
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

        // Row 0: Audio Output + Output Channel Pair + Test button
        c.gridx = 0; c.gridy = 0; c.weightx = 0; c.gridwidth = 1; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("Audio Output:"), c);
        comboAudioOut = new JComboBox<>();
        comboAudioOut.addActionListener(e -> {
            if (!updatingDevices) {
                refreshOutputChannelChoices(getSelectedChannelStart(comboAudioOutCh));
            }
        });
        c.gridx = 1; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(comboAudioOut, c);

        JPanel outChPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        outChPanel.add(new JLabel("Ch:"));
        comboAudioOutCh = new JComboBox<>();
        comboAudioOutCh.setToolTipText("Output channel pair for the selected audio device");
        outChPanel.add(comboAudioOutCh);
        c.gridx = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(outChPanel, c);

        btnTestAudio = new JButton("Test Audio");
        btnTestAudio.setToolTipText("Play a short 440 Hz sine tone on the selected Audio Output and channels");
        btnTestAudio.addActionListener(e -> {
            Object sel = comboAudioOut.getSelectedItem();
            String dev = sel != null ? sel.toString() : HostDeviceManager.SYSTEM_DEFAULT;
            HostDeviceManager.playTestTone(dev, getSelectedChannelStart(comboAudioOutCh));
        });
        c.gridx = 3; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(btnTestAudio, c);

        // Row 1: Audio Input + Input Channel Pair + Buffer Size
        c.gridx = 0; c.gridy = 1; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("Audio Input:"), c);
        comboAudioIn = new JComboBox<>();
        comboAudioIn.addActionListener(e -> {
            if (!updatingDevices) {
                refreshInputChannelChoices(getSelectedChannelStart(comboAudioInCh));
            }
        });
        c.gridx = 1; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(comboAudioIn, c);

        JPanel inChPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        inChPanel.add(new JLabel("Ch:"));
        comboAudioInCh = new JComboBox<>();
        comboAudioInCh.setToolTipText("Input channel pair for the selected audio device");
        inChPanel.add(comboAudioInCh);
        c.gridx = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(inChPanel, c);

        JPanel bufPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        bufPanel.add(new JLabel("Buffer:"));
        comboBufferSize = new JComboBox<>();
        for (int bs : HostDeviceManager.SUPPORTED_BUFFER_SIZES) {
            comboBufferSize.addItem(bs);
        }
        bufPanel.add(comboBufferSize);
        c.gridx = 3; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(bufPanel, c);

        // Row 2: MIDI Input + Refresh button
        c.gridx = 0; c.gridy = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("MIDI Input:"), c);
        comboMidiIn = new JComboBox<>();
        c.gridx = 1; c.gridwidth = 2; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(comboMidiIn, c);
        c.gridwidth = 1;
        btnRefreshDevices = new JButton("Refresh");
        btnRefreshDevices.setToolTipText("Re-scan connected Audio and MIDI devices");
        btnRefreshDevices.addActionListener(e -> populateAudioMidiDevices(
                getSelectedString(comboAudioIn),
                getSelectedChannelStart(comboAudioInCh),
                getSelectedString(comboAudioOut),
                getSelectedChannelStart(comboAudioOutCh),
                getSelectedString(comboMidiIn),
                getSelectedString(comboMidiOut)));
        c.gridx = 3; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(btnRefreshDevices, c);

        // Row 3: MIDI Output
        c.gridx = 0; c.gridy = 3; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("MIDI Output:"), c);
        comboMidiOut = new JComboBox<>();
        c.gridx = 1; c.gridwidth = 2; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(comboMidiOut, c);
        c.gridwidth = 1;
        JLabel srLabel = new JLabel("48 kHz");
        srLabel.setEnabled(false);
        c.gridx = 3; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(srLabel, c);

        return p;
    }

    private JPanel buildAiAgentPanel() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createTitledBorder("AI Agent & Patcher API"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 6, 3, 6);
        c.anchor = GridBagConstraints.WEST;

        // Row 0: AI Agent dropdown + Detect + Test
        c.gridx = 0; c.gridy = 0; c.weightx = 0; c.gridwidth = 1; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("AI Agent:"), c);

        comboAiProvider = new JComboBox<>();
        comboAiProvider.addActionListener(e -> {
            if (!updatingAi) {
                onAiProviderSelected();
            }
        });
        c.gridx = 1; c.gridwidth = 2; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(comboAiProvider, c);

        JPanel aiBtnPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        btnDetectAi = new JButton("Detect");
        btnDetectAi.setToolTipText("Auto-detect installed AI CLIs, local LLM servers (Ollama, LM Studio...), and API keys");
        btnDetectAi.addActionListener(e -> detectAiAgentsAsync(true));
        btnTestAi = new JButton("Test");
        btnTestAi.setToolTipText("Send a quick connectivity test to the selected AI agent");
        btnTestAi.addActionListener(e -> testSelectedAiAgent());
        aiBtnPanel.add(btnDetectAi);
        aiBtnPanel.add(btnTestAi);
        c.gridx = 3; c.gridwidth = 1; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(aiBtnPanel, c);

        // Row 1: Model + Path/URL
        c.gridx = 0; c.gridy = 1; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("Model:"), c);
        comboAiModel = new JComboBox<>();
        comboAiModel.setEditable(true);
        comboAiModel.setToolTipText("Optional model override (leave blank for CLI default)");
        c.gridx = 1; c.weightx = 0.45; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(comboAiModel, c);

        c.gridx = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("Path / URL:"), c);
        txtAiEndpoint = new JTextField();
        txtAiEndpoint.setToolTipText("CLI binary path or HTTP endpoint URL (auto-filled on detect)");
        c.gridx = 3; c.weightx = 0.55; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(txtAiEndpoint, c);

        // Row 2: API Key (for Cloud/Custom APIs)
        c.gridx = 0; c.gridy = 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(new JLabel("API Key:"), c);
        txtAiApiKey = new JPasswordField();
        txtAiApiKey.setToolTipText("Optional API key for Cloud/Custom HTTP APIs (or set env variable)");
        c.gridx = 1; c.gridwidth = 3; c.weightx = 1.0; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(txtAiApiKey, c);
        c.gridwidth = 1;

        // Row 3: Local Patcher HTTP API + Port + Status
        chkAiApiServer = new JCheckBox("Local Patcher HTTP API (127.0.0.1)");
        chkAiApiServer.setToolTipText("Allows external AI agents (Claude Code, Gemini CLI, MCP, scripts) to create patches & objects via HTTP/JSON");
        chkAiApiServer.addActionListener(e -> txtAiApiPort.setEnabled(chkAiApiServer.isSelected()));
        c.gridx = 0; c.gridy = 3; c.gridwidth = 2; c.weightx = 0.5; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(chkAiApiServer, c);

        JPanel portPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        portPanel.add(new JLabel("Port:"));
        txtAiApiPort = new JTextField(5);
        portPanel.add(txtAiApiPort);
        c.gridx = 2; c.gridwidth = 1; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        p.add(portPanel, c);

        lblAiStatus = new JLabel("");
        c.gridx = 3; c.gridwidth = 1; c.weightx = 0.5; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(lblAiStatus, c);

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
                prefs.getAudioInputChannel(),
                prefs.getAudioOutputDevice(),
                prefs.getAudioOutputChannel(),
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

        // AI Agent & Patcher API
        chkAiApiServer.setSelected(prefs.isAiApiServerEnabled());
        txtAiApiPort.setText(Integer.toString(prefs.getAiApiServerPort()));
        txtAiApiPort.setEnabled(prefs.isAiApiServerEnabled());
        txtAiApiKey.setText(prefs.getAiApiKey());
        updateAiApiStatusLabel();
        detectAiAgentsAsync(false);
    }

    private void updateAiApiStatusLabel() {
        if (PatcherHttpApiServer.isRunning()) {
            lblAiStatus.setText("API: running (:" + PatcherHttpApiServer.getBoundPort() + ")");
        } else if (chkAiApiServer.isSelected()) {
            String err = PatcherHttpApiServer.getLastError();
            lblAiStatus.setText(err != null && !err.isEmpty() ? "API error" : "API: ready on save");
        } else {
            lblAiStatus.setText("API: disabled");
        }
    }

    private void detectAiAgentsAsync(final boolean forceRescan) {
        btnDetectAi.setEnabled(false);
        lblAiStatus.setText("Detecting AI agents...");
        Thread t = new Thread(() -> {
            final List<AiAgentProvider> providers = forceRescan
                    ? AiAgentDetector.detectAll()
                    : AiAgentDetector.getCachedOrDetect();
            SwingUtilities.invokeLater(() -> {
                populateAiProviders(providers, forceRescan);
                btnDetectAi.setEnabled(true);
                int detectedCount = 0;
                for (AiAgentProvider pr : providers) {
                    if (pr.detected) {
                        detectedCount++;
                    }
                }
                lblAiStatus.setText(detectedCount + " AI detected"
                        + (PatcherHttpApiServer.isRunning() ? " | API :" + PatcherHttpApiServer.getBoundPort() : ""));
            });
        }, "AiAgentDetect");
        t.setDaemon(true);
        t.start();
    }

    private void populateAiProviders(List<AiAgentProvider> providers, boolean keepCurrentSelection) {
        Preferences prefs = Preferences.getPreferences();
        String desiredId = keepCurrentSelection && comboAiProvider.getSelectedItem() instanceof AiAgentProvider
                ? ((AiAgentProvider) comboAiProvider.getSelectedItem()).id
                : prefs.getAiProviderId();

        updatingAi = true;
        try {
            comboAiProvider.removeAllItems();
            AiAgentProvider match = null;
            for (AiAgentProvider pr : providers) {
                comboAiProvider.addItem(pr);
                if (desiredId != null && desiredId.equals(pr.id)) {
                    match = pr;
                }
            }
            if (match == null) {
                match = AiAgentDetector.findBestDefault(providers);
            }
            if (match != null) {
                comboAiProvider.setSelectedItem(match);
                populateModelsForProvider(match, prefs.getAiModel());
                String ep = prefs.getAiEndpoint();
                if (!keepCurrentSelection && ep != null && !ep.isEmpty() && desiredId.equals(match.id)) {
                    txtAiEndpoint.setText(ep);
                } else {
                    txtAiEndpoint.setText(match.executableOrUrl);
                }
                txtAiApiKey.setEnabled(match.requiresApiKey());
            }
        } finally {
            updatingAi = false;
        }
    }

    private void onAiProviderSelected() {
        Object sel = comboAiProvider.getSelectedItem();
        if (!(sel instanceof AiAgentProvider)) {
            return;
        }
        AiAgentProvider pr = (AiAgentProvider) sel;
        updatingAi = true;
        try {
            populateModelsForProvider(pr, pr.defaultModel);
            txtAiEndpoint.setText(pr.executableOrUrl);
            txtAiApiKey.setEnabled(pr.requiresApiKey());
        } finally {
            updatingAi = false;
        }
    }

    private void populateModelsForProvider(AiAgentProvider pr, String preferredModel) {
        comboAiModel.removeAllItems();
        boolean found = false;
        for (String m : pr.availableModels) {
            comboAiModel.addItem(m);
            if (m.equals(preferredModel)) {
                found = true;
            }
        }
        if (preferredModel != null && !preferredModel.isEmpty() && !found) {
            comboAiModel.addItem(preferredModel);
        }
        if (preferredModel != null && !preferredModel.isEmpty()) {
            comboAiModel.setSelectedItem(preferredModel);
        } else if (!pr.defaultModel.isEmpty()) {
            comboAiModel.setSelectedItem(pr.defaultModel);
        } else if (comboAiModel.getItemCount() > 0) {
            comboAiModel.setSelectedIndex(0);
        }
    }

    private void testSelectedAiAgent() {
        Object sel = comboAiProvider.getSelectedItem();
        if (!(sel instanceof AiAgentProvider)) {
            return;
        }
        AiAgentProvider pr = (AiAgentProvider) sel;
        Object modelObj = comboAiModel.getEditor().getItem();
        String model = modelObj != null ? modelObj.toString().trim() : "";
        String endpoint = txtAiEndpoint.getText().trim();
        String apiKey = new String(txtAiApiKey.getPassword()).trim();
        final AiAgentClient.Config cfg = new AiAgentClient.Config(pr.id, model, endpoint, apiKey);

        btnTestAi.setEnabled(false);
        lblAiStatus.setText("Testing " + pr.name + "...");
        Thread t = new Thread(() -> {
            try {
                final String msg = AiAgentClient.testConnection(cfg);
                SwingUtilities.invokeLater(() -> {
                    btnTestAi.setEnabled(true);
                    lblAiStatus.setText("OK");
                    JOptionPane.showMessageDialog(PreferencesFrame.this, msg, "AI Agent Test", JOptionPane.INFORMATION_MESSAGE);
                });
            } catch (final Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    btnTestAi.setEnabled(true);
                    lblAiStatus.setText("Test failed");
                    JOptionPane.showMessageDialog(PreferencesFrame.this,
                            "Connection failed:\n" + ex.getMessage(),
                            "AI Agent Test",
                            JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "AiAgentTest");
        t.setDaemon(true);
        t.start();
    }

    private void populateAudioMidiDevices(String selAudioIn, int selInCh,
            String selAudioOut, int selOutCh,
            String selMidiIn, String selMidiOut) {
        updatingDevices = true;
        try {
            fillCombo(comboAudioIn, HostDeviceManager.listAudioInputs(), selAudioIn);
            fillCombo(comboAudioOut, HostDeviceManager.listAudioOutputs(), selAudioOut);
            fillCombo(comboMidiIn, HostDeviceManager.listMidiInputs(), selMidiIn);
            fillCombo(comboMidiOut, HostDeviceManager.listMidiOutputs(), selMidiOut);
            refreshInputChannelChoices(selInCh);
            refreshOutputChannelChoices(selOutCh);
        } finally {
            updatingDevices = false;
        }
    }

    private void refreshInputChannelChoices(int preferredStartCh) {
        String dev = getSelectedString(comboAudioIn);
        int maxCh = HostDeviceManager.getAudioInputChannels(dev);
        fillChannelCombo(comboAudioInCh, maxCh, preferredStartCh);
    }

    private void refreshOutputChannelChoices(int preferredStartCh) {
        String dev = getSelectedString(comboAudioOut);
        int maxCh = HostDeviceManager.getAudioOutputChannels(dev);
        fillChannelCombo(comboAudioOutCh, maxCh, preferredStartCh);
    }

    private static void fillChannelCombo(JComboBox<HostDeviceManager.ChannelPair> combo,
            int totalChannels, int preferredStartCh) {
        combo.removeAllItems();
        List<HostDeviceManager.ChannelPair> pairs = HostDeviceManager.listChannelPairs(totalChannels);
        if (pairs.isEmpty()) {
            combo.setEnabled(false);
            return;
        }
        HostDeviceManager.ChannelPair match = null;
        for (HostDeviceManager.ChannelPair cp : pairs) {
            combo.addItem(cp);
            if (cp.startChannel == preferredStartCh) {
                match = cp;
            }
        }
        combo.setSelectedItem(match != null ? match : pairs.get(0));
        combo.setEnabled(pairs.size() > 1);
    }

    private static int getSelectedChannelStart(JComboBox<HostDeviceManager.ChannelPair> combo) {
        Object o = combo.getSelectedItem();
        if (o instanceof HostDeviceManager.ChannelPair) {
            return ((HostDeviceManager.ChannelPair) o).startChannel;
        }
        return 1;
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
        prefs.setAudioInputChannel(getSelectedChannelStart(comboAudioInCh));
        prefs.setAudioOutputDevice(getSelectedString(comboAudioOut));
        prefs.setAudioOutputChannel(getSelectedChannelStart(comboAudioOutCh));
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

        // AI Agent & Patcher API
        Object selAi = comboAiProvider.getSelectedItem();
        if (selAi instanceof AiAgentProvider) {
            prefs.setAiProviderId(((AiAgentProvider) selAi).id);
        }
        Object modelObj = comboAiModel.getEditor().getItem();
        prefs.setAiModel(modelObj != null ? modelObj.toString().trim() : "");
        prefs.setAiEndpoint(txtAiEndpoint.getText().trim());
        prefs.setAiApiKey(new String(txtAiApiKey.getPassword()).trim());
        prefs.setAiApiServerEnabled(chkAiApiServer.isSelected());
        try {
            prefs.setAiApiServerPort(Integer.parseInt(txtAiApiPort.getText().trim()));
        } catch (NumberFormatException ignored) {
        }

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
