package axoloti.swingui.patch.object;

import axoloti.abstractui.IAxoObjectInstanceView;
import axoloti.abstractui.IInletInstanceView;
import axoloti.abstractui.INetView;
import axoloti.abstractui.IOutletInstanceView;
import axoloti.abstractui.IParameterInstanceView;
import axoloti.patch.PatchModel;
import axoloti.patch.object.AxoObjectInstance;
import axoloti.patch.object.AxoObjectInstanceAbstract;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.inlet.InletInstance;
import axoloti.patch.object.outlet.OutletInstance;
import axoloti.preferences.Theme;
import axoloti.swingui.components.LabelComponent;
import axoloti.swingui.components.TextFieldComponent;
import axoloti.swingui.mvc.ViewPanel;
import axoloti.swingui.patch.PatchViewSwing;
import axoloti.utils.Constants;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.geom.RoundRectangle2D;
import java.beans.PropertyChangeEvent;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;

/**
 * Akso Patcher Reborn — Minimalist architectural node card with dynamic
 * Atelier Light/Dark theme support and hairline rounded borders.
 */
public class AxoObjectInstanceViewAbstract extends ViewPanel<IAxoObjectInstance>
        implements MouseListener, MouseMotionListener, IAxoObjectInstanceView {

    protected final JPanel titlebar = new JPanel();
    protected LabelComponent instanceLabel;
    protected TextFieldComponent textFieldInstanceName;
    private Point dragLocation = null;
    private Point dragAnchor = null;
    private boolean locked = false;
    private final Runnable themeListener = new Runnable() {
        @Override
        public void run() {
            applyThemeColors();
            repaint();
        }
    };

    private static final class AtelierCardBorder extends AbstractBorder {
        private final boolean selected;

        AtelierCardBorder(boolean selected) {
            this.selected = selected;
        }

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                Theme t = Theme.getCurrentTheme();
                Color col = selected ? t.Object_Border_Selected : t.Object_Border_Unselected;
                float strokeW = selected ? 1.5f : 1.0f;
                float off = strokeW * 0.5f;
                g2.setStroke(new BasicStroke(strokeW));
                g2.setColor(col);
                g2.draw(new RoundRectangle2D.Float(x + off, y + off, width - strokeW, height - strokeW, 5f, 5f));
            } finally {
                g2.dispose();
            }
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(1, 1, 1, 1);
        }

        @Override
        public Insets getBorderInsets(Component c, Insets insets) {
            insets.set(1, 1, 1, 1);
            return insets;
        }
    }

    public static final Border BORDER_SELECTED = new AtelierCardBorder(true);
    public static final Border BORDER_UNSELECTED = new AtelierCardBorder(false);

    AxoObjectInstanceViewAbstract(IAxoObjectInstance objectInstance, PatchViewSwing patchView) {
        super(objectInstance);
        this.patchView = patchView;
        initComponents();
        Theme.addThemeChangeListener(themeListener);
    }

    protected void applyThemeColors() {
        Theme t = Theme.getCurrentTheme();
        updateSubtreeTheme(this, t);
        titlebar.setBackground(t.Object_TitleBar_Background);
        for (Component c : titlebar.getComponents()) {
            c.setForeground(t.Object_TitleBar_Foreground);
        }
        if (instanceLabel != null) {
            instanceLabel.setForeground(t.getMutedTextColor());
        }
    }

    private void updateSubtreeTheme(Component comp, Theme t) {
        if (comp == null || comp == titlebar) {
            return;
        }
        String cls = comp.getClass().getSimpleName();
        // Preserve semantic signal-type color on jacks
        boolean isJack = cls.startsWith("JackInput") || cls.startsWith("JackOutput");
        comp.setBackground(t.Object_Default_Background);
        if (!isJack) {
            if (comp instanceof javax.swing.JLabel) {
                comp.setForeground(t.Label_Text);
            } else {
                comp.setForeground(t.Component_Primary);
            }
        }
        if (comp instanceof Container) {
            for (Component child : ((Container) comp).getComponents()) {
                updateSubtreeTheme(child, t);
            }
        }
        comp.repaint();
    }

    @Override
    public IAxoObjectInstance getDModel() {
        return model;
    }

    @Override
    public void lock() {
        locked = true;
    }

    @Override
    public void unlock() {
        locked = false;
    }

    @Override
    public boolean isLocked() {
        return locked;
    }

    private static final Dimension TITLEBAR_MINIMUM_SIZE = new Dimension(40, 18);
    private static final Dimension TITLEBAR_MAXIMUM_SIZE = new Dimension(32768, 18);

    private void initComponents() {
        setVisible(false);
        removeAll();
        setMinimumSize(new Dimension(60, 40));

        setFocusable(true);
        titlebar.removeAll();
        titlebar.setLayout(new java.awt.BorderLayout(3, 0));
        titlebar.setBackground(Theme.getCurrentTheme().Object_TitleBar_Background);
        titlebar.setMinimumSize(TITLEBAR_MINIMUM_SIZE);
        titlebar.setMaximumSize(TITLEBAR_MAXIMUM_SIZE);

        setBorder(BORDER_UNSELECTED);
        setBackground(Theme.getCurrentTheme().Object_Default_Background);

        titlebar.addMouseListener(this);
        addMouseListener(this);

        titlebar.addMouseMotionListener(this);
        addMouseMotionListener(this);
    }

    JPopupMenu createPopupMenu() {
        return new JPopupMenu();
    }

    Point localToPatchLocation(Point p, Component sourceComponent) {
        PatchViewSwing pv = getPatchView();
        if (pv == null) {
            return p;
        }
        return SwingUtilities.convertPoint(sourceComponent, p, pv.getViewportView().getComponent());
    }

    @Override
    public void mouseClicked(MouseEvent me) {
        if (getPatchView() != null) {
            getPatchView().requestFocus();
            if (me.getClickCount() == 1) {
                if (me.isShiftDown()) {
                    model.getController().changeSelected(!getDModel().getSelected());
                    me.consume();
                } else if (!getDModel().getSelected()) {
                    model.getParent().getController().selectNone();
                    model.getController().changeSelected(true);
                    me.consume();
                }
            }
            if (me.getClickCount() == 2) {
                getPatchView().showClassSelector(AxoObjectInstanceViewAbstract.this.getLocation(), getLocationOnScreen(), AxoObjectInstanceViewAbstract.this, null);
                me.consume();
            }
        }
    }

    @Override
    public void mousePressed(MouseEvent me) {
        handleMousePressed(me);
    }

    @Override
    public void mouseReleased(MouseEvent me) {
        handleMouseReleased(me);
    }

    @Override
    public void mouseEntered(MouseEvent me) {
    }

    @Override
    public void mouseExited(MouseEvent me) {
    }

    private Point panPressScreen = null;
    private boolean panDragged = false;
    private boolean panPopupCandidate = false;
    private static final int PAN_DRAG_THRESHOLD = 4;

    @Override
    public void mouseDragged(MouseEvent me) {
        if (patchView == null) {
            return;
        }
        if (panPressScreen != null) {
            if (patchView.layers.canPan()) {
                Point cur = me.getLocationOnScreen();
                if (!panDragged) {
                    int dx = cur.x - panPressScreen.x;
                    int dy = cur.y - panPressScreen.y;
                    if (dx * dx + dy * dy >= PAN_DRAG_THRESHOLD * PAN_DRAG_THRESHOLD) {
                        panDragged = true;
                    }
                }
                if (panDragged) {
                    patchView.updatePan(cur);
                }
            }
            me.consume();
            return;
        }
        Point locInPatch = localToPatchLocation(me.getPoint(), me.getComponent());
        if (draggingObjects != null) {
            int dx = locInPatch.x - dragAnchor.x;
            int dy = locInPatch.y - dragAnchor.y;
            for (AxoObjectInstanceViewAbstract o : draggingObjects) {
                int nx = o.dragLocation.x + dx;
                int ny = o.dragLocation.y + dy;
                if (!me.isShiftDown()) {
                    nx = ((nx + (Constants.X_GRID / 2)) / Constants.X_GRID) * Constants.X_GRID;
                    ny = ((ny + (Constants.Y_GRID / 2)) / Constants.Y_GRID) * Constants.Y_GRID;
                }
                o.getDModel().getController().changeLocation(nx, ny);
            }
        }
        PatchViewSwing pv = getPatchView();
        if (pv != null) {
            Rectangle r = new Rectangle(locInPatch, new Dimension(1, 1));
            pv.scrollTo(r);
        }
    }

    @Override
    public void mouseMoved(MouseEvent me) {
    }

    private LinkedList<AxoObjectInstanceViewAbstract> draggingObjects = null;

    protected void handleMousePressed(MouseEvent me) {
        if (patchView == null) {
            return;
        }
        patchView.requestFocus();
        if (SwingUtilities.isRightMouseButton(me) || me.isPopupTrigger() || SwingUtilities.isMiddleMouseButton(me)) {
            panPressScreen = me.getLocationOnScreen();
            panDragged = false;
            panPopupCandidate = SwingUtilities.isRightMouseButton(me) || me.isPopupTrigger();
            patchView.beginPan(panPressScreen);
            me.consume();
        } else if (SwingUtilities.isLeftMouseButton(me) && !patchView.isLocked()) {
            draggingObjects = new LinkedList<>();
            dragAnchor = localToPatchLocation(me.getPoint(), me.getComponent());
            getPatchView().moveToDraggedLayer(this);
            draggingObjects.add(this);
            dragLocation = getLocation();
            model.getController().addMetaUndo("move");
            if (getDModel().getSelected()) {
                for (IAxoObjectInstanceView o : getPatchView().getObjectInstanceViews()) {
                    if (o.getDModel().getSelected()) {
                        AxoObjectInstanceViewAbstract oa = (AxoObjectInstanceViewAbstract) o;
                        getPatchView().moveToDraggedLayer(oa);
                        draggingObjects.add(oa);
                        oa.dragLocation = oa.getLocation();
                    }
                }
            }
            me.consume();
        }
    }

    protected void handleMouseReleased(MouseEvent me) {
        if (panPressScreen != null) {
            boolean showMenu = !panDragged && panPopupCandidate;
            panPressScreen = null;
            panDragged = false;
            panPopupCandidate = false;
            if (patchView != null) {
                patchView.endPan();
            }
            if (showMenu) {
                JPopupMenu p = createPopupMenu();
                p.show(titlebar, 0, titlebar.getHeight());
            }
            me.consume();
            return;
        }
        if (me.isPopupTrigger()) {
            JPopupMenu p = createPopupMenu();
            p.show(titlebar, 0, titlebar.getHeight());
            me.consume();
            return;
        }
        if (draggingObjects != null) {
            if (getPatchModel() != null) {
                for (AxoObjectInstanceViewAbstract o : draggingObjects) {
                    getPatchView().moveToObjectLayer(o, 0);
                    o.repaint();
                }
                draggingObjects = null;
                getPatchView().updateSize();
                model.getParent().getController().fixNegativeObjectCoordinates();
            }
            me.consume();
        }
    }

    private final PatchViewSwing patchView;

    @Override
    public PatchViewSwing getPatchView() {
        return patchView;
    }

    @Override
    public PatchModel getPatchModel() {
        return patchView.getDModel();
    }

    @Override
    public List<IInletInstanceView> getInletInstanceViews() {
        return Collections.emptyList();
    }

    @Override
    public List<IOutletInstanceView> getOutletInstanceViews() {
        return Collections.emptyList();
    }

    @Override
    public List<IParameterInstanceView> getParameterInstanceViews() {
        return Collections.emptyList();
    }

    void handleInstanceNameEditorAction() {
        if (textFieldInstanceName == null) {
            throw new Error("textFieldInstanceName is null");
        }
        String s = textFieldInstanceName.getText();
        model.getController().addMetaUndo("edit object name");
        model.getController().changeInstanceName(s);
        if (textFieldInstanceName.getParent() != null) {
            textFieldInstanceName.getParent().remove(textFieldInstanceName);
        }
    }

    @Override
    public void addInstanceNameEditor() {
        model.getController().addMetaUndo("edit object instance name");
        textFieldInstanceName = new TextFieldComponent(getDModel().getInstanceName());
        textFieldInstanceName.selectAll();
        textFieldInstanceName.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent ae) {
                handleInstanceNameEditorAction();
            }
        });
        textFieldInstanceName.addFocusListener(new FocusListener() {
            @Override
            public void focusLost(FocusEvent e) {
                handleInstanceNameEditorAction();
            }

            @Override
            public void focusGained(FocusEvent e) {
            }
        });
        textFieldInstanceName.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent ke) {
                if (ke.getKeyCode() == KeyEvent.VK_ENTER) {
                    handleInstanceNameEditorAction();
                }
            }
        });

        getParent().add(textFieldInstanceName, 0);
        textFieldInstanceName.setLocation(getLocation().x, getLocation().y + instanceLabel.getLocation().y);
        textFieldInstanceName.setSize(getWidth(), 15);
        textFieldInstanceName.setVisible(true);
        textFieldInstanceName.requestFocus();
    }

    public void showInstanceName(String InstanceName) {
        instanceLabel.setText(InstanceName);
        resizeToGrid();
    }

    public void showSelected(boolean Selected) {
        if (Selected) {
            setBorder(BORDER_SELECTED);
        } else {
            setBorder(BORDER_UNSELECTED);
        }
    }

    @Override
    public void moveToFront() {
        getPatchView().objectLayerPanel.setComponentZOrder(this, 0);
    }

    protected void updateConnectedNetBounds() {
        if (getPatchView() == null) {
            return;
        }
        Set<INetView> nets = new HashSet<>();
        if (getInletInstanceViews() != null) {
            for (IInletInstanceView i : getInletInstanceViews()) {
                INetView n = getPatchView().findNetView(i);
                if (n != null) {
                    nets.add(n);
                }
            }
        }
        if (getOutletInstanceViews() != null) {
            for (IOutletInstanceView i : getOutletInstanceViews()) {
                INetView n = getPatchView().findNetView(i);
                if (n != null) {
                    nets.add(n);
                }
            }
        }
        for (INetView n : nets) {
            n.updateBounds();
        }
    }

    @Override
    public void resizeToGrid() {
        revalidate();
        Dimension d = getPreferredSize();
        d.width = ((d.width + Constants.X_GRID - 1) / Constants.X_GRID) * Constants.X_GRID;
        d.height = ((d.height + Constants.Y_GRID - 1) / Constants.Y_GRID) * Constants.Y_GRID;
        setSize(d);
        validate();
        revalidate();
        updateConnectedNetBounds();
    }

    @Override
    public JComponent getCanvas() {
        return patchView.getViewportView().getComponent();
    }

    @Override
    public IInletInstanceView getInletInstanceView(InletInstance inletInstance) {
        return null;
    }

    @Override
    public IOutletInstanceView getOutletInstanceView(OutletInstance outletInstance) {
        return null;
    }

    @Override
    public void modelPropertyChange(PropertyChangeEvent evt) {
        if (AxoObjectInstanceAbstract.OBJ_LOCATION.is(evt)) {
            Point newValue = (Point) evt.getNewValue();
            setLocation(newValue.x, newValue.y);
            updateConnectedNetBounds();
        } else if (AxoObjectInstance.OBJ_INSTANCENAME.is(evt)) {
            String s = (String) evt.getNewValue();
            showInstanceName(s);
        } else if (AxoObjectInstance.OBJ_SELECTED.is(evt)) {
            showSelected((Boolean) evt.getNewValue());
        }
    }

    @Override
    public void dispose() {
        Theme.removeThemeChangeListener(themeListener);
    }
}
