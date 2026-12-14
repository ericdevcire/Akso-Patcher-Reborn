package axoloti.swingui.patch.object;

import axoloti.abstractui.IAbstractEditor;
import axoloti.abstractui.IAttributeInstanceView;
import axoloti.abstractui.IDisplayInstanceView;
import axoloti.abstractui.IInletInstanceView;
import axoloti.abstractui.IIoletInstanceView;
import axoloti.abstractui.IOutletInstanceView;
import axoloti.abstractui.IParameterInstanceView;
import axoloti.mvc.IView;
import axoloti.mvc.array.ArrayView;
import axoloti.object.AxoObjectFromPatch;
import axoloti.object.IAxoObject;
import axoloti.patch.object.AxoObjectInstance;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.atom.AtomInstance;
import axoloti.patch.object.attribute.AttributeInstance;
import axoloti.patch.object.display.DisplayInstance;
import axoloti.patch.object.display.DisplayInstanceFrac32VU;
import axoloti.patch.object.inlet.InletInstance;
import axoloti.patch.object.outlet.OutletInstance;
import axoloti.patch.object.parameter.ParameterInstance;
import axoloti.preferences.Preferences;
import axoloti.preferences.Theme;
import axoloti.swingui.components.LabelComponent;
import axoloti.swingui.components.PopupIcon;
import axoloti.swingui.objecteditor.ObjectEditorFactory;
import axoloti.swingui.patch.PatchViewSwing;
import axoloti.swingui.patch.object.attribute.AttributeInstanceView;
import axoloti.swingui.patch.object.attribute.AttributeInstanceViewFactory;
import axoloti.swingui.patch.object.display.DisplayInstanceView;
import axoloti.swingui.patch.object.display.DisplayInstanceViewFactory;
import axoloti.swingui.patch.object.graph.MicroGraphFactory;
import axoloti.swingui.patch.object.graph.MicroGraphPanel;
import axoloti.swingui.patch.object.inlet.InletInstanceView;
import axoloti.swingui.patch.object.inlet.InletInstanceViewFactory;
import axoloti.swingui.patch.object.outlet.OutletInstanceView;
import axoloti.swingui.patch.object.outlet.OutletInstanceViewFactory;
import axoloti.swingui.patch.object.parameter.ParameterInstanceViewFactory;
import java.awt.Component;
import static java.awt.Component.LEFT_ALIGNMENT;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.beans.PropertyChangeEvent;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.border.LineBorder;

/**
 * Akso Patcher Reborn — Compact modular node view with a collapsible header
 * chevron (▸ / ▾) to expand host-side analytical micro-graphs (LFO, Filter,
 * ADSR, Oscillator) with zero DSP overhead on the STM32H7 Akso Core.
 */
public class AxoObjectInstanceView extends AxoObjectInstanceViewAbstract {

    LabelComponent indexLabel;
    final JPanel p_attributeViews = new JPanel();
    final JPanel p_parameterViews = new JPanel();
    final JPanel p_displayViews = new JPanel();
    final JPanel p_ioletViews = new JPanel();
    final JPanel p_inletViews = new JPanel();
    final JPanel p_outletViews = new JPanel();
    private final JPanel p_graphContainer = new JPanel();

    private MicroGraphPanel microGraph = null;
    private boolean graphExpanded = false;
    private GraphChevronButton graphChevron = null;

    private final class GraphChevronButton extends JComponent {
        private final Dimension dim = new Dimension(16, 16);
        private boolean hovered = false;

        GraphChevronButton() {
            setPreferredSize(dim);
            setMinimumSize(dim);
            setMaximumSize(dim);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Show / hide visual graph (host UI only, 0% Core DSP)");
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    toggleGraphExpanded();
                    e.consume();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    e.consume();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Theme t = Theme.getCurrentTheme();
                if (hovered || graphExpanded) {
                    g2.setColor(new java.awt.Color(
                            t.Component_Illuminated.getRed(),
                            t.Component_Illuminated.getGreen(),
                            t.Component_Illuminated.getBlue(),
                            hovered ? 50 : 28));
                    g2.fill(new java.awt.geom.RoundRectangle2D.Float(1f, 1f, getWidth() - 2f, getHeight() - 2f, 4f, 4f));
                }
                g2.setColor((hovered || graphExpanded) ? t.Component_Illuminated : t.Object_TitleBar_Foreground);
                Path2D.Float tri = new Path2D.Float();
                float cx = getWidth() * 0.5f;
                float cy = getHeight() * 0.5f;
                if (graphExpanded) {
                    // Down-pointing chevron ▾
                    tri.moveTo(cx - 3.6f, cy - 1.8f);
                    tri.lineTo(cx + 3.6f, cy - 1.8f);
                    tri.lineTo(cx, cy + 2.8f);
                } else {
                    // Right-pointing chevron ▸
                    tri.moveTo(cx - 1.8f, cy - 3.6f);
                    tri.lineTo(cx + 2.8f, cy);
                    tri.lineTo(cx - 1.8f, cy + 3.6f);
                }
                tri.closePath();
                g2.fill(tri);
            } finally {
                g2.dispose();
            }
        }
    }

    public AxoObjectInstanceView(IAxoObjectInstance objectInstance, PatchViewSwing patchView) {
        super(objectInstance, patchView);
        initComponents();
    }

    public IAxoObject getType() {
        return getDModel().getDModel();
    }

    @Override
    protected void applyThemeColors() {
        super.applyThemeColors();
        Theme t = Theme.getCurrentTheme();
        p_ioletViews.setBackground(t.Object_Default_Background);
        p_ioletViews.setBorder(new LineBorder(t.Object_Default_Background));
        p_inletViews.setBackground(t.Object_Default_Background);
        p_outletViews.setBackground(t.Object_Default_Background);
        p_attributeViews.setBackground(t.Object_Default_Background);
        p_parameterViews.setBackground(t.Object_Default_Background);
        p_displayViews.setBackground(t.Object_Default_Background);
        p_graphContainer.setBackground(t.Object_Default_Background);
        if (microGraph != null) {
            microGraph.repaint();
        }
    }

    public void setGraphExpanded(boolean expanded) {
        if (!MicroGraphFactory.supports(getDModel()) || this.graphExpanded == expanded) {
            return;
        }
        toggleGraphExpanded(true);
    }

    public boolean isGraphExpanded() {
        return graphExpanded;
    }

    private void toggleGraphExpanded() {
        toggleGraphExpanded(true);
    }

    private void toggleGraphExpanded(boolean persist) {
        graphExpanded = !graphExpanded;
        if (persist) {
            axoloti.patch.PatchModel pm = getDModel().getParent();
            if (pm != null) {
                pm.setGraphExpandedState(getDModel().getInstanceName(), graphExpanded);
            }
        }
        if (graphExpanded) {
            if (microGraph == null) {
                microGraph = MicroGraphFactory.create(getDModel());
                if (microGraph != null) {
                    p_graphContainer.removeAll();
                    p_graphContainer.add(microGraph);
                }
            }
            p_graphContainer.setVisible(microGraph != null);
        } else {
            p_graphContainer.setVisible(false);
        }
        if (graphChevron != null) {
            graphChevron.repaint();
        }
        resizeToGrid();
        updateConnectedNetBounds();
        if (getParent() != null) {
            getParent().repaint();
        }
    }

    private void initComponents() {
        Theme t = Theme.getCurrentTheme();
        p_ioletViews.setBackground(t.Object_Default_Background);
        p_ioletViews.setLayout(new BoxLayout(p_ioletViews, BoxLayout.LINE_AXIS));
        p_ioletViews.setAlignmentX(LEFT_ALIGNMENT);
        p_ioletViews.setAlignmentY(TOP_ALIGNMENT);

        p_inletViews.setBackground(t.Object_Default_Background);
        p_inletViews.setLayout(new BoxLayout(p_inletViews, BoxLayout.PAGE_AXIS));
        p_inletViews.setAlignmentY(TOP_ALIGNMENT);

        p_attributeViews.setBackground(t.Object_Default_Background);
        p_attributeViews.setLayout(new BoxLayout(p_attributeViews, BoxLayout.PAGE_AXIS));
        p_attributeViews.setAlignmentX(LEFT_ALIGNMENT);

        p_outletViews.setBackground(t.Object_Default_Background);
        p_outletViews.setLayout(new BoxLayout(p_outletViews, BoxLayout.PAGE_AXIS));
        p_outletViews.setAlignmentY(TOP_ALIGNMENT);

        p_parameterViews.setBackground(t.Object_Default_Background);
        p_parameterViews.setAlignmentX(LEFT_ALIGNMENT);

        p_displayViews.setBackground(t.Object_Default_Background);
        p_displayViews.setAlignmentX(LEFT_ALIGNMENT);

        p_graphContainer.setBackground(t.Object_Default_Background);
        p_graphContainer.setLayout(new BoxLayout(p_graphContainer, BoxLayout.PAGE_AXIS));
        p_graphContainer.setAlignmentX(LEFT_ALIGNMENT);
        p_graphContainer.setVisible(false);

        initComponents2();
    }

    List<IInletInstanceView> inletInstanceViews = Collections.emptyList();
    List<IOutletInstanceView> outletInstanceViews = Collections.emptyList();
    List<IAttributeInstanceView> attributeInstanceViews = Collections.emptyList();
    List<IParameterInstanceView> parameterInstanceViews = Collections.emptyList();
    List<IDisplayInstanceView> displayInstanceViews = Collections.emptyList();

    void updateTooltext() {
        StringBuilder tooltiptxt = new StringBuilder("<html>");
        if ((getType().getDescription() != null) && (!getType().getDescription().isEmpty())) {
            tooltiptxt.append(getType().getDescription());
        }
        if ((getType().getAuthor() != null) && (!getType().getAuthor().isEmpty())) {
            tooltiptxt.append("<p>Author: ");
            tooltiptxt.append(getType().getAuthor());
        }
        if ((getType().getLicense() != null) && (!getType().getLicense().isEmpty())) {
            tooltiptxt.append("<p>License: ");
            tooltiptxt.append(getType().getLicense());
        }
        if ((getType().getPath() != null) && (!getType().getPath().isEmpty())) {
            tooltiptxt.append("<p>Path: ");
            tooltiptxt.append(getType().getPath());
        }
        titlebar.setToolTipText(tooltiptxt.toString());
    }

    private void initComponents2() {
        setLayout(new BoxLayout(this, BoxLayout.PAGE_AXIS));

        final PopupIcon popupIcon = new PopupIcon();
        popupIcon.setPopupIconListener(new PopupIcon.PopupIconListener() {
            @Override
            public void showPopup() {
                JPopupMenu popup = createPopupMenu();
                popupIcon.add(popup);
                popup.show(popupIcon, 0, popupIcon.getHeight());
            }
        });
        titlebar.add(popupIcon, java.awt.BorderLayout.WEST);

        LabelComponent idlbl = new LabelComponent(model.getTypeName());
        idlbl.setFont(axoloti.utils.Constants.FONT_TITLE);
        idlbl.setForeground(Theme.getCurrentTheme().Object_TitleBar_Foreground);
        titlebar.add(idlbl, java.awt.BorderLayout.CENTER);

        if (MicroGraphFactory.supports(getDModel())) {
            graphChevron = new GraphChevronButton();
            titlebar.add(graphChevron, java.awt.BorderLayout.EAST);
        }

        updateTooltext();

        titlebar.setAlignmentX(LEFT_ALIGNMENT);
        add(titlebar);
        instanceLabel = new LabelComponent(getDModel().getInstanceName());
        instanceLabel.setAlignmentX(LEFT_ALIGNMENT);
        instanceLabel.setForeground(Theme.getCurrentTheme().getMutedTextColor());
        instanceLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    addInstanceNameEditor();
                    e.consume();
                }
            }
        });
        add(instanceLabel);

        // Collapsible micro-graph slot (hidden by default so existing patch layouts never shift)
        add(p_graphContainer);

        p_ioletViews.setBorder(new LineBorder(Theme.getCurrentTheme().Object_Default_Background));

        if (getType().getRotatedParams()) {
            p_parameterViews.setLayout(new BoxLayout(p_parameterViews, BoxLayout.LINE_AXIS));
        } else {
            p_parameterViews.setLayout(new BoxLayout(p_parameterViews, BoxLayout.PAGE_AXIS));
        }

        if (getType().getRotatedParams()) {
            p_displayViews.setLayout(new BoxLayout(p_displayViews, BoxLayout.LINE_AXIS));
        } else {
            p_displayViews.setLayout(new BoxLayout(p_displayViews, BoxLayout.PAGE_AXIS));
        }
        p_displayViews.add(Box.createHorizontalGlue());
        p_parameterViews.add(Box.createHorizontalGlue());

        p_ioletViews.add(p_inletViews);
        p_ioletViews.add(p_outletViews);
        add(p_ioletViews);
        add(p_attributeViews);
        add(p_parameterViews);
        add(p_displayViews);

        // Restore saved expanded/collapsed state from patch, or fall back to default
        Boolean savedExpanded = null;
        axoloti.patch.PatchModel pm = getDModel().getParent();
        if (pm != null) {
            savedExpanded = pm.getGraphExpandedState(getDModel().getInstanceName());
        }
        boolean shouldExpand = (savedExpanded != null)
                ? savedExpanded.booleanValue()
                : MicroGraphFactory.autoExpandByDefault(getDModel());
        if (shouldExpand && MicroGraphFactory.supports(getDModel())) {
            toggleGraphExpanded(false);
        } else {
            resizeToGrid();
        }
        setVisible(true);
        repaint();
        revalidate();
    }

    @Override
    public void resizeToGrid() {
        super.resizeToGrid();
    }

    HashMap<AtomInstance, IView> view_cache = new HashMap<>();

    ArrayView<IInletInstanceView, InletInstance> inletInstanceViewSync = new ArrayView<IInletInstanceView, InletInstance>() {
        @Override
        protected InletInstanceView viewFactory(InletInstance inlet) {
            InletInstanceView view = (InletInstanceView) view_cache.get(inlet);
            if (view == null) {
                view = InletInstanceViewFactory.createView(inlet, AxoObjectInstanceView.this);
            }
            return view;
        }

        @Override
        protected void updateUI(List<IInletInstanceView> views) {
            p_inletViews.removeAll();
            for (IIoletInstanceView c : views) {
                p_inletViews.add((Component) c);
            }
            resizeToGrid();
        }

        @Override
        protected void removeView(IInletInstanceView view) {
            view_cache.put(view.getDModel(), view);
        }
    };

    ArrayView<IOutletInstanceView, OutletInstance> outletInstanceViewSync = new ArrayView<IOutletInstanceView, OutletInstance>() {
        @Override
        protected OutletInstanceView viewFactory(OutletInstance outlet) {
            OutletInstanceView view = (OutletInstanceView) view_cache.get(outlet);
            if (view == null) {
                view = OutletInstanceViewFactory.createView(outlet, AxoObjectInstanceView.this);
            }
            return view;
        }

        @Override
        protected void updateUI(List<IOutletInstanceView> views) {
            p_outletViews.removeAll();
            for (IIoletInstanceView c : views) {
                p_outletViews.add((Component) c);
            }
            resizeToGrid();
        }

        @Override
        protected void removeView(IOutletInstanceView view) {
            view_cache.put(view.getDModel(), view);
        }
    };

    ArrayView<IAttributeInstanceView, AttributeInstance> attributeInstanceViewSync = new ArrayView<IAttributeInstanceView, AttributeInstance>() {
        @Override
        protected AttributeInstanceView viewFactory(AttributeInstance attribute) {
            AttributeInstanceView view = (AttributeInstanceView) view_cache.get(attribute);
            if (view == null) {
                view = AttributeInstanceViewFactory.createView(attribute, AxoObjectInstanceView.this);
            }
            return view;
        }

        @Override
        protected void updateUI(List<IAttributeInstanceView> views) {
            p_attributeViews.removeAll();
            String typeName = getDModel() != null && getDModel().getTypeName() != null
                    ? getDModel().getTypeName().toLowerCase() : "";
            boolean isAutomation = typeName.contains("automation");
            for (IAttributeInstanceView c : views) {
                if (isAutomation && c.getDModel() != null && "data".equals(c.getDModel().getName())) {
                    continue;
                }
                p_attributeViews.add((Component) c);
            }
            resizeToGrid();
        }

        @Override
        protected void removeView(IAttributeInstanceView view) {
            view_cache.put(view.getDModel(), view);
        }
    };

    ArrayView<IParameterInstanceView, ParameterInstance> parameterInstanceViewSync = new ArrayView<IParameterInstanceView, ParameterInstance>() {
        @Override
        protected IParameterInstanceView viewFactory(ParameterInstance parameter) {
            IParameterInstanceView view = (IParameterInstanceView) view_cache.get(parameter);
            if (view == null) {
                view = ParameterInstanceViewFactory.createView(parameter, AxoObjectInstanceView.this);
            }
            return view;
        }

        @Override
        protected void updateUI(List<IParameterInstanceView> views) {
            p_parameterViews.removeAll();
            for (IParameterInstanceView c : views) {
                p_parameterViews.add((Component) c);
            }
            if (microGraph != null) {
                microGraph.attachParameterListeners();
            }
            resizeToGrid();
        }

        @Override
        protected void removeView(IParameterInstanceView view) {
            view_cache.put(view.getDModel(), view);
        }
    };

    ArrayView<IDisplayInstanceView, DisplayInstance> displayInstanceViewSync = new ArrayView<IDisplayInstanceView, DisplayInstance>() {
        @Override
        protected IDisplayInstanceView viewFactory(DisplayInstance display) {
            IDisplayInstanceView view = (IDisplayInstanceView) view_cache.get(display);
            if (view == null) {
                view = DisplayInstanceViewFactory.createView(display, AxoObjectInstanceView.this);
            }
            return view;
        }

        @Override
        protected void updateUI(List<IDisplayInstanceView> views) {
            p_displayViews.removeAll();
            for (int i = 0; i < views.size(); i++) {
                IDisplayInstanceView c = views.get(i);
                if (i + 1 < views.size() && isStereoVuPair(c, views.get(i + 1))) {
                    IDisplayInstanceView leftView = c;
                    IDisplayInstanceView rightView = views.get(++i);
                    if (leftView instanceof DisplayInstanceView) {
                        ((DisplayInstanceView) leftView).setLabelOverride("L");
                    }
                    if (rightView instanceof DisplayInstanceView) {
                        ((DisplayInstanceView) rightView).setLabelOverride("R");
                    }
                    JPanel stereoRow = new JPanel() {
                        @Override
                        public Dimension getMaximumSize() {
                            Dimension p = getPreferredSize();
                            return new Dimension(Integer.MAX_VALUE, p.height);
                        }
                    };
                    stereoRow.setOpaque(false);
                    stereoRow.setLayout(new BoxLayout(stereoRow, BoxLayout.LINE_AXIS));
                    stereoRow.setAlignmentX(LEFT_ALIGNMENT);
                    stereoRow.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 4, 2, 4));
                    stereoRow.add(Box.createHorizontalGlue());
                    stereoRow.add((Component) leftView);
                    stereoRow.add(Box.createHorizontalStrut(8));
                    stereoRow.add((Component) rightView);
                    stereoRow.add(Box.createHorizontalGlue());
                    p_displayViews.add(stereoRow);
                } else {
                    if (c instanceof DisplayInstanceView) {
                        ((DisplayInstanceView) c).setLabelOverride(null);
                    }
                    p_displayViews.add((Component) c);
                }
            }
            resizeToGrid();
        }

        private boolean isStereoVuPair(IDisplayInstanceView a, IDisplayInstanceView b) {
            if (a == null || b == null) {
                return false;
            }
            DisplayInstance da = a.getDModel();
            DisplayInstance db = b.getDModel();
            if (!(da instanceof DisplayInstanceFrac32VU) || !(db instanceof DisplayInstanceFrac32VU)) {
                return false;
            }
            String na = (da.getDModel() != null && da.getDModel().getName() != null)
                    ? da.getDModel().getName().toLowerCase() : "";
            String nb = (db.getDModel() != null && db.getDModel().getName() != null)
                    ? db.getDModel().getName().toLowerCase() : "";
            return na.contains("left") && nb.contains("right");
        }

        @Override
        protected void removeView(IDisplayInstanceView view) {
            view_cache.put(view.getDModel(), view);
        }
    };

    @Override
    public void modelPropertyChange(PropertyChangeEvent evt) {
        super.modelPropertyChange(evt);
        if (AxoObjectInstance.OBJ_INLET_INSTANCES.is(evt)) {
            inletInstanceViews = inletInstanceViewSync.sync(inletInstanceViews, getDModel().getInletInstances());
        } else if (AxoObjectInstance.OBJ_OUTLET_INSTANCES.is(evt)) {
            outletInstanceViews = outletInstanceViewSync.sync(outletInstanceViews, getDModel().getOutletInstances());
        } else if (AxoObjectInstance.OBJ_ATTRIBUTE_INSTANCES.is(evt)) {
            attributeInstanceViews = attributeInstanceViewSync.sync(attributeInstanceViews, getDModel().getAttributeInstances());
        } else if (AxoObjectInstance.OBJ_PARAMETER_INSTANCES.is(evt)) {
            parameterInstanceViews = parameterInstanceViewSync.sync(parameterInstanceViews, getDModel().getParameterInstances());
        } else if (AxoObjectInstance.OBJ_DISPLAY_INSTANCES.is(evt)) {
            displayInstanceViews = displayInstanceViewSync.sync(displayInstanceViews, getDModel().getDisplayInstances());
        } else if (AxoObjectInstance.OBJ_INST_DESCRIPTION.is(evt)
                || AxoObjectInstance.OBJ_INST_AUTHOR.is(evt)
                || AxoObjectInstance.OBJ_INST_LICENSE.is(evt)) {
            updateTooltext();
        } else if (axoloti.patch.object.AxoObjectInstanceAbstract.OBJ_INSTANCENAME.is(evt)) {
            axoloti.patch.PatchModel pm = getDModel().getParent();
            if (pm != null && evt.getOldValue() instanceof String && evt.getNewValue() instanceof String) {
                pm.renameGraphExpandedState((String) evt.getOldValue(), (String) evt.getNewValue());
            }
        }
    }

    @Override
    JPopupMenu createPopupMenu() {
        JPopupMenu popup = super.createPopupMenu();
        if (MicroGraphFactory.supports(getDModel())) {
            JMenuItem popm_graph = new JMenuItem(graphExpanded ? "hide visual graph" : "show visual graph");
            popm_graph.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent ae) {
                    toggleGraphExpanded();
                }
            });
            popup.add(popm_graph);
        }
        JMenuItem popm_edit = new JMenuItem("edit object definition");
        popm_edit.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent ae) {
                openEditor();
            }
        });
        popup.add(popm_edit);
        JMenuItem popm_editInstanceName = new JMenuItem("edit instance name");
        popm_editInstanceName.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent ae) {
                addInstanceNameEditor();
            }
        });
        popup.add(popm_editInstanceName);
        JMenuItem popm_substitute = new JMenuItem("replace");
        popm_substitute.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent ae) {
                getPatchView().showClassSelector(AxoObjectInstanceView.this.getLocation(), null, AxoObjectInstanceView.this, null);
            }
        });
        popup.add(popm_substitute);
        if (getType().getHelpPatchFile() != null) {
            JMenuItem popm_help = new JMenuItem("help");
            popm_help.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent ae) {
                    PatchViewSwing.openPatch(getType().getHelpPatchFile());
                }
            });
            popup.add(popm_help);
        }
        if (Preferences.getPreferences().getExpertMode()) {
            JMenuItem popm_adapt = new JMenuItem("adapt homonym");
            popm_adapt.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent ae) {
                    getDModel().getParent().getController().promoteToOverloadedObj(getDModel());
                }
            });
            popup.add(popm_adapt);
        }

        if (getDModel().getDModel() instanceof AxoObjectFromPatch) {
            JMenuItem popm_embed = new JMenuItem("embed as patch/patcher");
            popm_embed.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent ae) {
                    if (!getPatchView().isLocked()) {
                        model.getController().addMetaUndo("embed");
                        getDModel().getParent().getController().convertToPatchPatcher(getDModel());
                    }
                }
            });
            popup.add(popm_embed);
        } else if (!(this instanceof AxoObjectInstanceViewPatcherObject)) {
            JMenuItem popm_embed = new JMenuItem("embed as patch/object");
            popm_embed.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent ae) {
                    model.getController().addMetaUndo("embed");
                    model.getParent().getController().convertToEmbeddedObj(getDModel());
                }
            });
            popup.add(popm_embed);
        }
        return popup;
    }

    public void openEditor() {
        IAbstractEditor editor = getType().getEditor();
        if (editor == null) {
            editor = ObjectEditorFactory.createObjectEditor(getType());
            getType().setEditor(editor);
        }
        editor.toFront();
    }

    @Override
    public void lock() {
        super.lock();
        for (IAttributeInstanceView a : attributeInstanceViews) {
            a.lock();
        }
    }

    @Override
    public void unlock() {
        super.unlock();
        for (IAttributeInstanceView a : attributeInstanceViews) {
            a.unlock();
        }
    }

    @Override
    public List<IInletInstanceView> getInletInstanceViews() {
        return Collections.unmodifiableList(inletInstanceViews);
    }

    @Override
    public List<IOutletInstanceView> getOutletInstanceViews() {
        return Collections.unmodifiableList(outletInstanceViews);
    }

    @Override
    public List<IParameterInstanceView> getParameterInstanceViews() {
        return Collections.unmodifiableList(parameterInstanceViews);
    }

    @Override
    public void dispose() {
        if (microGraph != null) {
            microGraph.dispose();
            microGraph = null;
        }
        super.dispose();
    }
}
