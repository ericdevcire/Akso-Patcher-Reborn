package axoloti.ai;

import axoloti.patch.PatchModel;
import axoloti.preferences.Preferences;
import axoloti.swingui.patch.PatchFrame;
import axoloti.swingui.preferences.PreferencesFrame;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

/**
 * Interactive AI Assistant window embedded in Akso Patcher Reborn.
 * Sends prompts to the configured AI agent (CLI, local LLM, or cloud API)
 * and builds patches or custom .axo objects directly inside the patcher.
 */
public class AiAssistantDialog extends JDialog {

    private static AiAssistantDialog sharedInstance;

    private PatchFrame targetFrame;
    private JLabel lblProvider;
    private JComboBox<String> comboMode;
    private JTextArea txtLog;
    private JTextArea txtPrompt;
    private JCheckBox chkAutoApply;
    private JButton btnSend;
    private JButton btnViewJson;
    private JLabel lblStatus;

    private volatile Thread activeWorker;
    private volatile String lastJsonPlan = "";
    private final Runnable prefsListener;

    private AiAssistantDialog(PatchFrame owner) {
        super(owner, "Akso AI Assistant", false);
        this.targetFrame = owner;
        setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
        initComponents();
        prefsListener = () -> SwingUtilities.invokeLater(this::refreshProviderBanner);
        Preferences.addAiConfigListener(prefsListener);
        refreshProviderBanner();
        setSize(new Dimension(620, 560));
        setMinimumSize(new Dimension(500, 420));
        setLocationRelativeTo(owner);
    }

    public static void showFor(PatchFrame frame, AiPromptBuilder.Mode initialMode) {
        SwingUtilities.invokeLater(() -> {
            if (sharedInstance == null || !sharedInstance.isDisplayable()) {
                sharedInstance = new AiAssistantDialog(frame);
            } else {
                sharedInstance.targetFrame = frame;
            }
            if (initialMode != null) {
                sharedInstance.selectMode(initialMode);
            }
            sharedInstance.refreshProviderBanner();
            sharedInstance.setVisible(true);
            sharedInstance.toFront();
            sharedInstance.txtPrompt.requestFocusInWindow();
        });
    }

    private void initComponents() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        // Top bar: provider badge + mode + Preferences button
        JPanel top = new JPanel(new BorderLayout(8, 4));
        lblProvider = new JLabel("AI Agent: detecting...");
        lblProvider.setFont(lblProvider.getFont().deriveFont(Font.BOLD));
        top.add(lblProvider, BorderLayout.WEST);

        JPanel topRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        topRight.add(new JLabel("Mode:"));
        comboMode = new JComboBox<>(new String[]{
            "Current Patch",
            "New Patch",
            "Custom Object (.axo)"
        });
        topRight.add(comboMode);

        JButton btnPrefs = new JButton("Preferences...");
        btnPrefs.addActionListener(e -> new PreferencesFrame());
        topRight.add(btnPrefs);
        top.add(topRight, BorderLayout.EAST);

        // Quick starter chips
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        chips.add(makeChip("Mono Synth", AiPromptBuilder.Mode.NEW_PATCH,
                "Create a playable mono analog synth with midi/in/keyb, osc/osc_morph, filter/vcf_character, env/adsr, gain/vca, reverb/fdn4, and audio/out stereo."));
        chips.add(makeChip("Ambient Pad", AiPromptBuilder.Mode.NEW_PATCH,
                "Create a lush generative ambient stereo pad using osc/osc_hybrid, lfo/drift_quad, filter/vcf_character, fx/granular, reverb/fdn4, and audio/out stereo."));
        chips.add(makeChip("Custom .axo Wavefolder", AiPromptBuilder.Mode.CUSTOM_OBJECT,
                "Create a custom .axo stereo/mono wavefolder object (ai/wavefolder) with audio inlet 'in', audio outlet 'out', params 'drive' and 'fold', and add it to the patch."));
        JButton btnInspect = new JButton("Inspect Patch");
        btnInspect.addActionListener(e -> dumpCurrentPatch());
        chips.add(btnInspect);

        JPanel northWrap = new JPanel(new BorderLayout(4, 4));
        northWrap.add(top, BorderLayout.NORTH);
        northWrap.add(chips, BorderLayout.SOUTH);
        root.add(northWrap, BorderLayout.NORTH);

        // Center transcript log
        txtLog = new JTextArea();
        txtLog.setEditable(false);
        txtLog.setLineWrap(true);
        txtLog.setWrapStyleWord(true);
        txtLog.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        txtLog.setText("Akso AI Assistant ready.\n"
                + "Describe a patch to build/modify or a custom .axo DSP object to generate.\n"
                + "Shortcut: Cmd/Ctrl + Enter to send.\n\n");
        JScrollPane logScroll = new JScrollPane(txtLog);
        root.add(logScroll, BorderLayout.CENTER);

        // Bottom prompt input + actions + status
        JPanel south = new JPanel(new BorderLayout(6, 6));
        txtPrompt = new JTextArea(3, 40);
        txtPrompt.setLineWrap(true);
        txtPrompt.setWrapStyleWord(true);
        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMask();
        txtPrompt.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, menuMask), "sendPrompt");
        txtPrompt.getActionMap().put("sendPrompt", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onSendOrCancel();
            }
        });
        south.add(new JScrollPane(txtPrompt), BorderLayout.CENTER);

        JPanel controls = new JPanel(new BorderLayout(6, 0));
        JPanel leftCtrl = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chkAutoApply = new JCheckBox("Auto-apply to patcher", true);
        leftCtrl.add(chkAutoApply);
        btnViewJson = new JButton("View JSON");
        btnViewJson.setEnabled(false);
        btnViewJson.addActionListener(e -> showLastJson());
        leftCtrl.add(btnViewJson);
        controls.add(leftCtrl, BorderLayout.WEST);

        btnSend = new JButton("Send");
        btnSend.addActionListener(e -> onSendOrCancel());
        controls.add(btnSend, BorderLayout.EAST);

        lblStatus = new JLabel(" ");
        lblStatus.setFont(lblStatus.getFont().deriveFont(11f));

        JPanel bottomWrap = new JPanel(new BorderLayout(4, 4));
        bottomWrap.add(controls, BorderLayout.NORTH);
        bottomWrap.add(lblStatus, BorderLayout.SOUTH);
        south.add(bottomWrap, BorderLayout.SOUTH);

        root.add(south, BorderLayout.SOUTH);
        setContentPane(root);
    }

    private JButton makeChip(String label, final AiPromptBuilder.Mode mode, final String prompt) {
        JButton b = new JButton(label);
        b.setFont(b.getFont().deriveFont(11f));
        b.addActionListener(e -> {
            selectMode(mode);
            txtPrompt.setText(prompt);
            txtPrompt.requestFocusInWindow();
        });
        return b;
    }

    private void selectMode(AiPromptBuilder.Mode mode) {
        if (mode == AiPromptBuilder.Mode.NEW_PATCH) {
            comboMode.setSelectedIndex(1);
        } else if (mode == AiPromptBuilder.Mode.CUSTOM_OBJECT) {
            comboMode.setSelectedIndex(2);
        } else {
            comboMode.setSelectedIndex(0);
        }
    }

    private AiPromptBuilder.Mode getSelectedMode() {
        int idx = comboMode.getSelectedIndex();
        if (idx == 1) {
            return AiPromptBuilder.Mode.NEW_PATCH;
        }
        if (idx == 2) {
            return AiPromptBuilder.Mode.CUSTOM_OBJECT;
        }
        return AiPromptBuilder.Mode.CURRENT_PATCH;
    }

    private void refreshProviderBanner() {
        AiAgentClient.Config cfg = AiAgentClient.Config.fromPreferences();
        AiAgentProvider p = AiAgentDetector.findById(AiAgentDetector.getCachedOrDetect(), cfg.providerId);
        String name = p != null ? p.name : cfg.providerId;
        String model = cfg.model.isEmpty() ? "" : (" [" + cfg.model + "]");
        lblProvider.setText("AI: " + name + model);

        if (PatcherHttpApiServer.isRunning()) {
            lblStatus.setText("Local HTTP API: http://127.0.0.1:" + PatcherHttpApiServer.getBoundPort() + "/api/status");
        } else {
            lblStatus.setText("Local HTTP API: disabled (enable in Preferences)");
        }
    }

    private void dumpCurrentPatch() {
        try {
            PatchModel pm = resolveTargetPatch();
            if (pm == null) {
                appendLog("[Info] No active patch open.\n\n");
                return;
            }
            Map<String, Object> state = PatcherApi.inspectPatch(pm);
            appendLog("=== Current Patch ===\n" + MiniJson.stringifyPretty(state) + "\n\n");
        } catch (Exception ex) {
            appendLog("[Error] " + ex.getMessage() + "\n\n");
        }
    }

    private void showLastJson() {
        if (lastJsonPlan == null || lastJsonPlan.isEmpty()) {
            return;
        }
        JTextArea area = new JTextArea(lastJsonPlan, 22, 60);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JOptionPane.showMessageDialog(this, new JScrollPane(area), "Last AI JSON Plan", JOptionPane.PLAIN_MESSAGE);
    }

    private PatchModel resolveTargetPatch() {
        if (targetFrame != null && targetFrame.isDisplayable() && targetFrame.getDModel() != null) {
            return targetFrame.getDModel();
        }
        PatchFrame active = PatcherApi.getActivePatchFrame();
        if (active != null) {
            targetFrame = active;
            return active.getDModel();
        }
        return null;
    }

    private void onSendOrCancel() {
        if (activeWorker != null && activeWorker.isAlive()) {
            activeWorker.interrupt();
            activeWorker = null;
            btnSend.setText("Send");
            lblStatus.setText("Cancelled.");
            return;
        }

        final String prompt = txtPrompt.getText().trim();
        if (prompt.isEmpty()) {
            return;
        }
        final AiPromptBuilder.Mode mode = getSelectedMode();
        final boolean autoApply = chkAutoApply.isSelected();
        final PatchModel pm = (mode == AiPromptBuilder.Mode.NEW_PATCH) ? null : resolveTargetPatch();

        txtPrompt.setText("");
        appendLog(">>> You (" + comboMode.getSelectedItem() + "):\n" + prompt + "\n\n");
        btnSend.setText("Cancel");
        lblStatus.setText("Waiting for AI agent...");

        Thread worker = new Thread(() -> {
            try {
                String sysPrompt = AiPromptBuilder.buildSystemPrompt(mode, pm, prompt);
                String rawReply = AiAgentClient.sendPrompt(sysPrompt, prompt);
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                String jsonStr = MiniJson.extractJsonObject(rawReply);
                if (jsonStr == null) {
                    SwingUtilities.invokeLater(() -> {
                        appendLog("<<< AI:\n" + rawReply + "\n\n");
                        finishWorker("Done (no JSON plan found in reply).");
                    });
                    return;
                }
                lastJsonPlan = jsonStr;
                final Map<String, Object> plan = MiniJson.parseObject(jsonStr);
                if (plan == null) {
                    SwingUtilities.invokeLater(() -> {
                        appendLog("<<< AI (invalid JSON):\n" + rawReply + "\n\n");
                        finishWorker("Failed to parse JSON.");
                    });
                    return;
                }
                final String explanation = MiniJson.getString(plan, "explanation", "");
                if (autoApply) {
                    final Map<String, Object> applied = PatcherApi.applyPatchPlan(pm, plan);
                    SwingUtilities.invokeLater(() -> {
                        btnViewJson.setEnabled(true);
                        StringBuilder sb = new StringBuilder();
                        sb.append("<<< AI:\n");
                        if (!explanation.isEmpty()) {
                            sb.append(explanation).append("\n");
                        }
                        appendAppliedSummary(sb, applied);
                        sb.append("\n");
                        appendLog(sb.toString());
                        finishWorker("Applied to patcher.");
                    });
                } else {
                    SwingUtilities.invokeLater(() -> {
                        btnViewJson.setEnabled(true);
                        appendLog("<<< AI (preview only, Auto-apply OFF):\n"
                                + (!explanation.isEmpty() ? explanation + "\n" : "")
                                + MiniJson.stringifyPretty(plan) + "\n\n");
                        finishWorker("Preview ready.");
                    });
                }
            } catch (final Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    appendLog("[Error] " + ex.getMessage() + "\n\n");
                    finishWorker("Error: " + ex.getMessage());
                });
            }
        }, "AksoAiPromptWorker");
        worker.setDaemon(true);
        activeWorker = worker;
        worker.start();
    }

    private void appendAppliedSummary(StringBuilder sb, Map<String, Object> applied) {
        if (applied == null) {
            return;
        }
        List<Object> custom = MiniJson.asList(applied.get("created_custom_objects"));
        if (custom != null && !custom.isEmpty()) {
            sb.append("  + Custom .axo objects: ").append(custom).append("\n");
        }
        List<Object> created = MiniJson.asList(applied.get("created_objects"));
        if (created != null && !created.isEmpty()) {
            sb.append("  + Objects added (").append(created.size()).append("): ").append(created).append("\n");
        }
        int conns = MiniJson.getInt(applied, "connections_added", 0);
        if (conns > 0) {
            sb.append("  + Connections wired: ").append(conns).append("\n");
        }
        int params = MiniJson.getInt(applied, "params_set", 0);
        if (params > 0) {
            sb.append("  + Parameters/attributes set: ").append(params).append("\n");
        }
        List<Object> warnings = MiniJson.asList(applied.get("warnings"));
        if (warnings != null && !warnings.isEmpty()) {
            sb.append("  ! Warnings:\n");
            for (Object w : warnings) {
                sb.append("    - ").append(w).append("\n");
            }
        }
    }

    private void finishWorker(String status) {
        activeWorker = null;
        btnSend.setText("Send");
        lblStatus.setText(status);
    }

    private void appendLog(String text) {
        txtLog.append(text);
        txtLog.setCaretPosition(txtLog.getDocument().getLength());
    }
}
