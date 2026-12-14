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
package axoloti.swingui;

import axoloti.abstractui.IAxoObjectInstanceView;
import axoloti.object.IAxoObject;
import axoloti.objectlibrary.AxoObjectTreeNode;
import axoloti.objectlibrary.AxoObjects;
import axoloti.patch.PatchController;
import axoloti.patch.PatchModel;
import axoloti.patch.object.AxoObjectInstanceAbstract;
import axoloti.patch.object.AxoObjectInstanceFactory;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.preferences.Preferences;
import axoloti.swingui.patch.PatchFrame;
import axoloti.swingui.patch.object.AxoObjectInstanceViewAbstract;
import axoloti.swingui.patch.object.AxoObjectInstanceViewFactory;
import axoloti.utils.OSDetect;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.SystemColor;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.GroupLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.JTree;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
import javax.swing.event.TreeSelectionEvent;
import javax.swing.event.TreeSelectionListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeNode;
import javax.swing.tree.TreePath;

/**
 * Node / Object selector popup with:
 * - Clickable favorite star on the left of every object in the list (gray -> yellow).
 * - Virtual "Favorites" and "Reborn" folders at the top of the bottom tree
 *   (UI-only; no extra folders on disk).
 */
public class ObjectSearchFrame extends ResizableUndecoratedFrame {

    private static final int STAR_HIT_WIDTH = 22;
    private static final int TREE_STAR_HIT_WIDTH = 18;

    private static final StarIcon ICON_STAR_YELLOW = new StarIcon(
            new Color(245, 195, 25), new Color(185, 135, 0));
    private static final StarIcon ICON_STAR_GRAY = new StarIcon(
            new Color(165, 165, 170), new Color(130, 130, 135));
    private static final StarIcon ICON_STAR_GRAY_SELECTED = new StarIcon(
            new Color(210, 210, 218), new Color(155, 155, 165));

    /** Known Reborn module UUIDs (installed in Factory, grouped virtually in the Reborn folder). */
    private static final Set<String> REBORN_UUIDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "6d2f8a14c9e14b70a3f5c812e4b9d607f1a2c805", // ctrl/automation
            "9e1b7c34a8d24f50b6c39d12e4f8a705c2b9d404", // env/adsr_chance
            "3a7c9e15b4d24f88a1e6c903f5d2b741e8a3c604", // filter/vcf_character
            "a8f3c2d1-9b4e-4f1a-8e2c-7d6b5a4c3e2f",     // fx/creative_looper
            "7c3e9a21f4b84d219c6f0a51e8d3b2049f1a6c8e", // fx/granular
            "3f9c4e18b2a54d739e10c84a6d7b2f51e4c9a302", // fx/tape_heads
            "5c2e8a71d4b94f63a8c12e70f9d4b316a5e8c203", // lfo/drift_quad
            "9b1f7d42c3e84a918e5d2c70f61a3b84d2c9e502", // lfo/lfo_morph
            "8cab7c886dcc87c1ecfc246055f8ee4091341d78", // midi/in/pgm patch
            "9aa4a240f7fb88cdd43d68f7e2e2a6d88b69b102", // midi/in/pgm preset
            "9773c594-2f8c-474e-88d2-2a0fb133730c",     // nam/amp
            "3ae6bcb3-d9fd-4c18-9f3a-dc14ab5a68b3",     // nam/cab
            "8a4d91c2e6f34b17a5d08e29f3c71b40d9e2a611", // osc/osc_hybrid
            "4e8b2c19d7a34f60b12e9a4c5f08d312a7e4b901", // osc/osc_morph
            "2d7a6f49c1e84b35a0f42d81b6e3c917f5a8d105"  // osc/osc_reson
    )));

    /** Fallback IDs in case a Reborn object UUID is ever regenerated. */
    private static final Set<String> REBORN_IDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "ctrl/automation",
            "env/adsr_chance",
            "filter/vcf_character",
            "fx/creative_looper",
            "fx/granular",
            "fx/tape_heads",
            "lfo/drift_quad",
            "lfo/lfo_morph",
            "midi/in/pgm patch",
            "midi/in/pgm preset",
            "nam/amp",
            "nam/cab",
            "osc/osc_hybrid",
            "osc/osc_morph",
            "osc/osc_reson"
    )));

    private static final Comparator<IAxoObject> OBJECT_ID_COMPARATOR = new Comparator<IAxoObject>() {
        @Override
        public int compare(IAxoObject a, IAxoObject b) {
            String ida = a != null && a.getId() != null ? a.getId() : "";
            String idb = b != null && b.getId() != null ? b.getId() : "";
            return ida.compareToIgnoreCase(idb);
        }
    };

    private DefaultMutableTreeNode root;
    private DefaultTreeModel tm;
    private DefaultMutableTreeNode favoritesTreeNode;
    private DefaultMutableTreeNode rebornTreeNode;
    protected IAxoObject type;
    private final PatchModel patchModel;
    private IAxoObjectInstance target_object;
    private AxoObjectTreeNode objectTree;
    protected IAxoObject previewObj;
    private int patchLocX;
    private int patchLocY;
    private boolean accepted = false;
    private boolean lastPressWasStar = false;
    private boolean lastTreePressWasStar = false;

    private JButton jButtonAccept;
    private JButton jButtonCancel;
    private JList jList1;
    private JPanel jPanel1;
    private JPanel jPanel2;
    private JPanel jPanel3;
    private JPanel jPanel4;
    private JScrollPane jScrollPane1;
    private JScrollPane jScrollPane3;
    private JScrollPane jScrollPane4;
    private JSplitPane jSplitPane1;
    private JSplitPane jSplitPane2;
    private JSplitPane jSplitPane3;
    private JTextField jTextFieldObjName;
    private JTextPane jTextPane1;
    private JTree jTree1;

    static class StringIcon implements Icon {
        final String str;
        final int w;
        final int h;

        StringIcon(String str) {
            this(str, 20, 20);
        }

        StringIcon(String str, int w, int h) {
            this.str = str;
            this.w = w;
            this.h = h;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g;
            FontMetrics fm = g2.getFontMetrics(g2.getFont());
            Rectangle2D r = fm.getStringBounds(str, g2);
            int cx = w / 2 + x;
            int cy = h / 2 + y;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.drawString(str, cx - (int) r.getCenterX(), cy - (int) r.getCenterY());
        }

        @Override
        public int getIconWidth() {
            return w;
        }

        @Override
        public int getIconHeight() {
            return h;
        }
    }

    static class StarIcon implements Icon {
        private final Color fillColor;
        private final Color strokeColor;
        private final int size = 14;

        StarIcon(Color fillColor, Color strokeColor) {
            this.fillColor = fillColor;
            this.strokeColor = strokeColor;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double cx = x + size / 2.0;
                double cy = y + size / 2.0 + 0.5;
                double outerR = size * 0.46;
                double innerR = outerR * 0.42;
                Path2D.Double star = new Path2D.Double();
                for (int i = 0; i < 10; i++) {
                    double angle = -Math.PI / 2.0 + i * Math.PI / 5.0;
                    double r = (i % 2 == 0) ? outerR : innerR;
                    double px = cx + Math.cos(angle) * r;
                    double py = cy + Math.sin(angle) * r;
                    if (i == 0) {
                        star.moveTo(px, py);
                    } else {
                        star.lineTo(px, py);
                    }
                }
                star.closePath();
                g2.setColor(fillColor);
                g2.fill(star);
                g2.setStroke(new BasicStroke(0.85f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(strokeColor);
                g2.draw(star);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }

    private class FavoriteListCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof IAxoObject) {
                IAxoObject obj = (IAxoObject) value;
                setText(obj.getId());
                boolean fav = Preferences.getPreferences().isFavoriteObject(obj.getId());
                setIcon(fav ? ICON_STAR_YELLOW : (isSelected ? ICON_STAR_GRAY_SELECTED : ICON_STAR_GRAY));
                setIconTextGap(5);
                setBorder(BorderFactory.createEmptyBorder(1, 3, 1, 4));
            } else {
                setIcon(null);
            }
            return this;
        }
    }

    private class VirtualFolderTreeCellRenderer extends DefaultTreeCellRenderer {
        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel,
                boolean expanded, boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
            if (value == favoritesTreeNode) {
                setIcon(ICON_STAR_YELLOW);
            } else if (value instanceof DefaultMutableTreeNode) {
                Object userObj = ((DefaultMutableTreeNode) value).getUserObject();
                if (userObj instanceof IAxoObject) {
                    IAxoObject obj = (IAxoObject) userObj;
                    boolean fav = Preferences.getPreferences().isFavoriteObject(obj.getId());
                    setIcon(fav ? ICON_STAR_YELLOW : (sel ? ICON_STAR_GRAY_SELECTED : ICON_STAR_GRAY));
                    setIconTextGap(5);
                }
            }
            return this;
        }
    }

    public ObjectSearchFrame(PatchModel patchModel) {
        initComponents();
        if (OSDetect.getOS() == OSDetect.OS.MAC) {
            jButtonCancel.setIcon(new StringIcon(jButtonCancel.getText()));
            jButtonCancel.setText(null);
            jButtonAccept.setIcon(new StringIcon(jButtonAccept.getText()));
            jButtonAccept.setText(null);
            jButtonCancel.putClientProperty("JButton.buttonType", "segmented");
            jButtonAccept.putClientProperty("JButton.buttonType", "segmented");
            jButtonCancel.putClientProperty("JButton.segmentPosition", "first");
            jButtonAccept.putClientProperty("JButton.segmentPosition", "last");
        }
        jButtonAccept.setEnabled(false);
        this.patchModel = patchModel;

        rebuildTreeModel();

        jTree1.setCellRenderer(new VirtualFolderTreeCellRenderer());
        jTree1.addTreeSelectionListener(new TreeSelectionListener() {
            @Override
            public void valueChanged(TreeSelectionEvent e) {
                DefaultMutableTreeNode node = (DefaultMutableTreeNode) jTree1.getLastSelectedPathComponent();
                if (node == null) {
                    return;
                }
                Object userObj = node.getUserObject();
                if (userObj instanceof AxoObjectTreeNode) {
                    AxoObjectTreeNode anode = (AxoObjectTreeNode) userObj;
                    jPanel1.removeAll();
                    jPanel1.repaint();
                    jTextPane1.setText(anode.description != null ? anode.description : "");
                    jTextPane1.setCaretPosition(0);
                    previewObj = null;
                }
                if (userObj instanceof IAxoObject) {
                    setPreview((IAxoObject) userObj);
                    if (!jTextFieldObjName.hasFocus()) {
                        jTextFieldObjName.setText(((IAxoObject) userObj).getId());
                    }
                }
            }
        });

        jTree1.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    DefaultMutableTreeNode node = (DefaultMutableTreeNode) jTree1.getLastSelectedPathComponent();
                    if (node != null) {
                        if (node.getUserObject() instanceof IAxoObject) {
                            accept();
                            e.consume();
                        } else {
                            jTree1.expandPath(jTree1.getLeadSelectionPath());
                        }
                    }
                } else if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    cancel();
                    e.consume();
                }
            }
        });

        jTree1.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                lastTreePressWasStar = false;
                if (SwingUtilities.isLeftMouseButton(e)) {
                    TreePath path = jTree1.getPathForLocation(e.getX(), e.getY());
                    if (path != null) {
                        Object last = path.getLastPathComponent();
                        if (last instanceof DefaultMutableTreeNode) {
                            Object userObj = ((DefaultMutableTreeNode) last).getUserObject();
                            if (userObj instanceof IAxoObject) {
                                Rectangle bounds = jTree1.getPathBounds(path);
                                if (bounds != null && e.getX() >= bounds.x && e.getX() <= bounds.x + TREE_STAR_HIT_WIDTH) {
                                    lastTreePressWasStar = true;
                                    Preferences.getPreferences().toggleFavoriteObject(((IAxoObject) userObj).getId());
                                    jTree1.repaint();
                                    jList1.repaint();
                                    e.consume();
                                }
                            }
                        }
                    }
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (lastTreePressWasStar) {
                    return;
                }
                if (e.getClickCount() == 2 && e.getButton() == MouseEvent.BUTTON1) {
                    DefaultMutableTreeNode node = (DefaultMutableTreeNode) jTree1.getLastSelectedPathComponent();
                    if (node != null && node.getUserObject() instanceof IAxoObject) {
                        accept();
                    }
                }
            }
        });

        jTree1.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                boolean overStar = false;
                TreePath path = jTree1.getPathForLocation(e.getX(), e.getY());
                if (path != null) {
                    Object last = path.getLastPathComponent();
                    if (last instanceof DefaultMutableTreeNode
                            && ((DefaultMutableTreeNode) last).getUserObject() instanceof IAxoObject) {
                        Rectangle bounds = jTree1.getPathBounds(path);
                        if (bounds != null && e.getX() >= bounds.x && e.getX() <= bounds.x + TREE_STAR_HIT_WIDTH) {
                            overStar = true;
                        }
                    }
                }
                jTree1.setCursor(overStar
                        ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                        : Cursor.getDefaultCursor());
            }
        });

        jList1.setCellRenderer(new FavoriteListCellRenderer());
        jList1.addListSelectionListener(new ListSelectionListener() {
            @Override
            public void valueChanged(ListSelectionEvent e) {
                Object o = jList1.getSelectedValue();
                if (o instanceof IAxoObject) {
                    setPreview((IAxoObject) o);
                    if (!jTree1.hasFocus()) {
                        expandJTreeToEl((IAxoObject) o);
                    }
                    if (!jTextFieldObjName.hasFocus()) {
                        jTextFieldObjName.setText(((IAxoObject) o).getId());
                    }
                } else if (o != null) {
                    System.out.println("different obj?" + o.toString());
                }
            }
        });

        jList1.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    accept();
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    type = null;
                    cancel();
                    e.consume();
                }
            }
        });

        jList1.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                lastPressWasStar = false;
                if (SwingUtilities.isLeftMouseButton(e) && e.getX() < STAR_HIT_WIDTH) {
                    int idx = jList1.locationToIndex(e.getPoint());
                    if (idx >= 0) {
                        Rectangle bounds = jList1.getCellBounds(idx, idx);
                        if (bounds != null && bounds.contains(e.getPoint())) {
                            Object item = jList1.getModel().getElementAt(idx);
                            if (item instanceof IAxoObject) {
                                lastPressWasStar = true;
                                Preferences.getPreferences().toggleFavoriteObject(((IAxoObject) item).getId());
                                jList1.repaint();
                                e.consume();
                            }
                        }
                    }
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (lastPressWasStar || e.getX() < STAR_HIT_WIDTH) {
                    return;
                }
                if (e.getClickCount() == 2 && e.getButton() == MouseEvent.BUTTON1) {
                    accept();
                }
            }
        });

        jList1.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                boolean overStar = false;
                if (e.getX() < STAR_HIT_WIDTH) {
                    int idx = jList1.locationToIndex(e.getPoint());
                    if (idx >= 0) {
                        Rectangle bounds = jList1.getCellBounds(idx, idx);
                        if (bounds != null && bounds.contains(e.getPoint())) {
                            overStar = true;
                        }
                    }
                }
                jList1.setCursor(overStar
                        ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                        : Cursor.getDefaultCursor());
            }
        });

        Preferences.addFavoriteObjectsListener(new Runnable() {
            @Override
            public void run() {
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        refreshFavoritesNode();
                        jList1.repaint();
                        jTree1.repaint();
                    }
                });
            }
        });

        jPanel1.setVisible(true);
        jScrollPane1.setVisible(true);
        jScrollPane4.setVisible(true);
        jSplitPane1.setVisible(true);
        jSplitPane2.setVisible(true);
        jTextPane1.setVisible(true);
        jTextPane1.setContentType("text/html");

        jTextFieldObjName.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    accept();
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    type = null;
                    cancel();
                    e.consume();
                }
            }

            @Override
            public void keyReleased(KeyEvent e) {
                search(jTextFieldObjName.getText());
            }
        });
    }

    private static boolean isRebornObject(IAxoObject obj) {
        if (obj == null) {
            return false;
        }
        String uuid = obj.getUUID();
        if (uuid != null && REBORN_UUIDS.contains(uuid)) {
            return true;
        }
        String id = obj.getId();
        return id != null && REBORN_IDS.contains(id);
    }

    private void rebuildTreeModel() {
        DefaultMutableTreeNode newRoot = new DefaultMutableTreeNode(null, true);
        AxoObjects axoObjects = AxoObjects.getAxoObjects();
        this.objectTree = axoObjects.objectTree;

        // 1. Virtual "Favorites" folder (UI-only)
        AxoObjectTreeNode favNode = new AxoObjectTreeNode("Favorites");
        favNode.description = "Favorite objects. Click the star on the left of any object in the list above to add or remove it.";
        favoritesTreeNode = new DefaultMutableTreeNode(favNode, true);
        populateFavoritesChildren(favoritesTreeNode, favNode);
        newRoot.add(favoritesTreeNode);

        // 2. Virtual "Reborn" folder (UI-only; objects live in Factory on disk)
        AxoObjectTreeNode rebornNode = new AxoObjectTreeNode("Reborn");
        rebornNode.description = "Akso Patcher Reborn modules (stored in Factory).";
        rebornTreeNode = new DefaultMutableTreeNode(rebornNode, true);
        populateRebornChildren(rebornTreeNode, rebornNode);
        newRoot.add(rebornTreeNode);

        // 3. Standard library tree
        if (this.objectTree != null) {
            populateJTree(this.objectTree, newRoot);
        }

        this.root = newRoot;
        this.tm = new DefaultTreeModel(this.root, true);
        jTree1.setModel(this.tm);
    }

    private List<IAxoObject> collectFavoriteObjects() {
        List<IAxoObject> favObjs = new ArrayList<>();
        AxoObjects axoObjects = AxoObjects.getAxoObjects();
        if (axoObjects == null || axoObjects.objectList == null) {
            return favObjs;
        }
        List<String> favIds = Preferences.getPreferences().getFavoriteObjects();
        if (favIds.isEmpty()) {
            return favObjs;
        }
        Set<String> favSet = new HashSet<>(favIds);
        Set<String> seenIds = new HashSet<>();
        for (IAxoObject obj : axoObjects.objectList) {
            if (obj != null && obj.getId() != null && favSet.contains(obj.getId()) && seenIds.add(obj.getId())) {
                favObjs.add(obj);
            }
        }
        Collections.sort(favObjs, OBJECT_ID_COMPARATOR);
        return favObjs;
    }

    private void populateFavoritesChildren(DefaultMutableTreeNode treeNode, AxoObjectTreeNode modelNode) {
        treeNode.removeAllChildren();
        modelNode.objects.clear();
        for (IAxoObject obj : collectFavoriteObjects()) {
            modelNode.objects.add(obj);
            treeNode.add(new DefaultMutableTreeNode(obj, false));
        }
    }

    private void populateRebornChildren(DefaultMutableTreeNode treeNode, AxoObjectTreeNode modelNode) {
        treeNode.removeAllChildren();
        modelNode.objects.clear();
        AxoObjects axoObjects = AxoObjects.getAxoObjects();
        if (axoObjects == null || axoObjects.objectList == null) {
            return;
        }
        List<IAxoObject> rebornObjs = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        for (IAxoObject obj : axoObjects.objectList) {
            if (isRebornObject(obj) && obj.getId() != null && seenIds.add(obj.getId())) {
                rebornObjs.add(obj);
            }
        }
        Collections.sort(rebornObjs, OBJECT_ID_COMPARATOR);
        for (IAxoObject obj : rebornObjs) {
            modelNode.objects.add(obj);
            treeNode.add(new DefaultMutableTreeNode(obj, false));
        }
    }

    private void refreshFavoritesNode() {
        if (favoritesTreeNode == null || tm == null) {
            return;
        }
        AxoObjectTreeNode modelNode = (AxoObjectTreeNode) favoritesTreeNode.getUserObject();
        List<IAxoObject> prev = new ArrayList<>(modelNode.objects);
        List<IAxoObject> next = collectFavoriteObjects();
        if (prev.equals(next)) {
            return;
        }
        TreePath favPath = new TreePath(favoritesTreeNode.getPath());
        boolean wasExpanded = jTree1.isExpanded(favPath);
        favoritesTreeNode.removeAllChildren();
        modelNode.objects.clear();
        for (IAxoObject obj : next) {
            modelNode.objects.add(obj);
            favoritesTreeNode.add(new DefaultMutableTreeNode(obj, false));
        }
        tm.nodeStructureChanged(favoritesTreeNode);
        if (wasExpanded) {
            jTree1.expandPath(favPath);
        }
    }

    private Point snapToGrid(Point p) {
        p.x = 14 * (p.x / 14);
        p.y = 14 * (p.y / 14);
        return p;
    }

    public Point clipToStayWithinScreen(Point p) {
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        GraphicsDevice[] gs = ge.getScreenDevices();
        Rectangle allScreenBounds = new Rectangle();
        for (GraphicsDevice curGs : gs) {
            GraphicsConfiguration[] gc = curGs.getConfigurations();
            for (GraphicsConfiguration curGc : gc) {
                Rectangle bounds = curGc.getBounds();
                allScreenBounds = allScreenBounds.union(bounds);
            }
        }
        int x;
        if (p.x < allScreenBounds.x) {
            x = allScreenBounds.x;
        } else if (p.x + getWidth() > allScreenBounds.x + allScreenBounds.width) {
            x = allScreenBounds.x + allScreenBounds.width - getWidth();
        } else {
            x = p.x;
        }
        int y;
        if (p.y < allScreenBounds.y) {
            y = allScreenBounds.y;
        } else if (p.y + getHeight() > allScreenBounds.y + allScreenBounds.height) {
            y = allScreenBounds.y + allScreenBounds.height - getHeight();
        } else {
            y = p.y;
        }
        return new Point(x, y);
    }

    public void launch(Point patchLoc, Point screenLoc, IAxoObjectInstanceView o, String searchString) {
        launch(patchLoc, screenLoc, o, searchString, true);
    }

    public void launch(Point patchLoc, Point screenLoc, IAxoObjectInstanceView o, String searchString, boolean visible) {
        if (objectTree != AxoObjects.getAxoObjects().objectTree) {
            rebuildTreeModel();
        } else {
            refreshFavoritesNode();
        }
        MainFrame.mainframe.setGrabFocusOnSevereErrors(false);
        accepted = false;
        snapToGrid(patchLoc);
        patchLocX = patchLoc.x;
        patchLocY = patchLoc.y;
        if (screenLoc != null) {
            Point p = new Point(screenLoc.x - 5, screenLoc.y - 5);
            Point p2 = clipToStayWithinScreen(p);
            setLocation(p2);
        }
        if (o != null) {
            target_object = (IAxoObjectInstance) o.getDModel();
        } else {
            target_object = null;
        }
        if (o != null) {
            IAxoObject obj = ((IAxoObjectInstance) o.getDModel()).getDModel();
            if (obj != null) {
                search(obj.getId());
                setPreview(obj);
                expandJTreeToEl(obj);
            }
            jTextFieldObjName.setText(((IAxoObjectInstance) o.getDModel()).getDModel().getId());
        } else if (searchString != null) {
            search(searchString);
            jTextFieldObjName.setText(searchString);
        }
        jTextFieldObjName.grabFocus();
        jTextFieldObjName.setSelectionStart(0);
        jTextFieldObjName.setSelectionEnd(jTextFieldObjName.getText().length());
        if (visible) {
            setVisible(true);
        }
    }

    public void setPreview(IAxoObject o) {
        if (o == null) {
            previewObj = null;
            type = null;
            jPanel1.removeAll();
            jPanel1.repaint();
            jButtonAccept.setEnabled(false);
            return;
        }
        accepted = true;
        jButtonAccept.setEnabled(true);
        if (o != previewObj) {
            previewObj = o;
            type = o;
            expandJTreeToEl(o);
            jList1.setSelectedValue(o, true);
            AxoObjectInstanceAbstract inst = AxoObjectInstanceFactory.createView(o, null, "dummy", new Point(5, 5));
            AxoObjectInstanceViewAbstract instView = AxoObjectInstanceViewFactory.createView(inst, null);
            jPanel1.removeAll();
            jPanel1.add(instView);
            instView.resizeToGrid();
            jPanel1.repaint();
            IAxoObject obj = instView.getDModel().getDModel();
            if (obj != null) {
                String desc = (obj.getDescription() == null || obj.getDescription().isEmpty())
                        ? o.getDescription() : obj.getDescription();
                String path = obj.getPath() == null ? o.getPath() : obj.getPath();
                String author = obj.getAuthor() == null ? o.getAuthor() : obj.getAuthor();
                String license = obj.getLicense() == null ? o.getLicense() : obj.getLicense();
                StringBuilder sb = new StringBuilder(desc != null ? desc : "");
                if (path != null && !path.isEmpty()) {
                    sb.append("\n<p>\nPath: ").append(path);
                }
                if (author != null && !author.isEmpty()) {
                    sb.append("\n<p>\nAuthor: ").append(author);
                }
                if (license != null && !license.isEmpty()) {
                    sb.append("\n<p>\nLicense: ").append(license);
                }
                jTextPane1.setText(sb.toString());
            }
            jTextPane1.setCaretPosition(0);
        }
    }

    static DefaultMutableTreeNode populateJTree(AxoObjectTreeNode anode, DefaultMutableTreeNode root) {
        for (String key : anode.subNodes.keySet()) {
            DefaultMutableTreeNode n = new DefaultMutableTreeNode(anode.subNodes.get(key), true);
            root.add(populateJTree(anode.subNodes.get(key), n));
        }
        for (IAxoObject obj : anode.objects) {
            DefaultMutableTreeNode n = new DefaultMutableTreeNode(obj, false);
            root.add(n);
        }
        return root;
    }

    protected void expandJTreeToEl(IAxoObject o) {
        // Tree expansion is strictly manual: folders stay collapsed by default,
        // and any branches the user manually opens stay open in place.
    }

    public void search(String s) {
        ArrayList<IAxoObject> listData = new ArrayList<>();
        if (s == null || s.isEmpty()) {
            for (IAxoObject o : AxoObjects.getAxoObjects().objectList) {
                listData.add(o);
            }
            jList1.setListData(listData.toArray());
        } else {
            for (IAxoObject o : AxoObjects.getAxoObjects().objectList) {
                if (o.getId().equals(s)) {
                    listData.add(o);
                }
            }
            for (IAxoObject o : AxoObjects.getAxoObjects().objectList) {
                if (o.getId().startsWith(s) && !listData.contains(o)) {
                    listData.add(o);
                }
            }
            for (IAxoObject o : AxoObjects.getAxoObjects().objectList) {
                if (o.getId().contains(s) && !listData.contains(o)) {
                    listData.add(o);
                }
            }
            for (IAxoObject o : AxoObjects.getAxoObjects().objectList) {
                if (o.getDescription() != null && o.getDescription().contains(s) && !listData.contains(o)) {
                    listData.add(o);
                }
            }
            jList1.setListData(listData.toArray());
            if (!listData.isEmpty()) {
                type = listData.get(0);
                jList1.setSelectedIndex(0);
                jList1.ensureIndexIsVisible(0);
                expandJTreeToEl(listData.get(0));
                setPreview(type);
            } else {
                List<IAxoObject> objs = AxoObjects.getAxoObjects().getAxoObjectFromName(
                        s, patchModel.getCurrentWorkingDirectory());
                if (objs != null && objs.size() > 0) {
                    jList1.setListData(objs.toArray());
                    setPreview(objs.get(0));
                }
            }
        }
    }

    public void cancel() {
        accepted = false;
        MainFrame.mainframe.setGrabFocusOnSevereErrors(true);
        setVisible(false);
    }

    public void accept() {
        MainFrame.mainframe.setGrabFocusOnSevereErrors(true);
        setVisible(false);
        IAxoObject x = type;
        if (x == null) {
            List<IAxoObject> objs = AxoObjects.getAxoObjects().getAxoObjectFromName(
                    jTextFieldObjName.getText(), patchModel.getCurrentWorkingDirectory());
            if (objs != null && !objs.isEmpty()) {
                x = objs.get(0);
                jTextFieldObjName.setText("");
            }
        }
        if (x != null) {
            if (target_object == null) {
                ((PatchController) patchModel.getController()).addMetaUndo("add object");
                ((PatchController) patchModel.getController()).addObjectInstance(x, new Point(patchLocX, patchLocY));
            } else {
                ((PatchController) patchModel.getController()).addMetaUndo("change object type");
                ((PatchController) patchModel.getController()).changeObjectInstanceType(target_object, x);
            }
        }
        setVisible(false);
        accepted = false;
    }

    protected JPanel getMainView() {
        return jPanel1;
    }

    protected JList getListView() {
        return jList1;
    }

    protected JTextPane getTextPane() {
        return jTextPane1;
    }

    private void initComponents() {
        jPanel3 = new JPanel();
        jSplitPane1 = new JSplitPane();
        jPanel2 = new JPanel();
        jPanel4 = new JPanel();
        jTextFieldObjName = new JTextField();
        jButtonCancel = new JButton();
        jButtonAccept = new JButton();
        jSplitPane3 = new JSplitPane();
        jScrollPane3 = new JScrollPane();
        jList1 = new JList();
        jScrollPane1 = new JScrollPane();
        jTree1 = new JTree();
        jSplitPane2 = new JSplitPane();
        jScrollPane4 = new JScrollPane();
        jTextPane1 = new JTextPane();
        jPanel1 = new JPanel();

        setForeground(SystemColor.control);
        setIconImages(null);
        setName("");
        setUndecorated(true);
        addWindowFocusListener(new WindowFocusListener() {
            @Override
            public void windowGainedFocus(WindowEvent evt) {
            }

            @Override
            public void windowLostFocus(WindowEvent evt) {
                formWindowLostFocus(evt);
            }
        });

        jPanel3.setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
        jPanel3.setLayout(new BorderLayout());

        jSplitPane1.setDividerLocation(186);
        jSplitPane1.setMinimumSize(new Dimension(83, 50));
        jSplitPane1.setPreferredSize(new Dimension(600, 365));

        jPanel2.setAlignmentX(0.0F);
        jPanel2.setAlignmentY(0.0F);
        jPanel2.setLayout(new BoxLayout(jPanel2, BoxLayout.PAGE_AXIS));

        jPanel4.setAlignmentY(0.0F);
        jPanel4.setLayout(new BoxLayout(jPanel4, BoxLayout.LINE_AXIS));

        jTextFieldObjName.setAlignmentX(0.0F);
        jTextFieldObjName.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        jTextFieldObjName.setMinimumSize(new Dimension(40, 26));
        jTextFieldObjName.setPreferredSize(new Dimension(800, 20));
        jPanel4.add(jTextFieldObjName);

        jButtonCancel.setText("\u2717");
        jButtonCancel.setToolTipText("Cancel");
        jButtonCancel.setActionCommand("");
        jButtonCancel.setDefaultCapable(false);
        jButtonCancel.setFocusable(false);
        jButtonCancel.setMargin(new Insets(1, 1, 1, 1));
        jButtonCancel.setMinimumSize(new Dimension(24, 24));
        jButtonCancel.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent evt) {
                jButtonCancelActionPerformed(evt);
            }
        });
        jPanel4.add(jButtonCancel);

        jButtonAccept.setText("\u2713");
        jButtonAccept.setToolTipText("Accept");
        jButtonAccept.setActionCommand("");
        jButtonAccept.setDefaultCapable(false);
        jButtonAccept.setFocusable(false);
        jButtonAccept.setMargin(new Insets(1, 1, 1, 1));
        jButtonAccept.setMinimumSize(new Dimension(24, 24));
        jButtonAccept.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent evt) {
                jButtonAcceptActionPerformed(evt);
            }
        });
        jPanel4.add(jButtonAccept);

        jPanel2.add(jPanel4);

        jSplitPane3.setOrientation(JSplitPane.VERTICAL_SPLIT);
        jSplitPane3.setResizeWeight(0.5);
        jSplitPane3.setAlignmentX(0.5F);
        jSplitPane3.setAlignmentY(1.0F);
        jSplitPane3.setMinimumSize(new Dimension(126, 95));

        jScrollPane3.setMinimumSize(new Dimension(24, 64));

        jList1.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        jList1.setAlignmentX(0.0F);
        jList1.setMinimumSize(new Dimension(100, 50));
        jList1.setVisibleRowCount(6);
        jScrollPane3.setViewportView(jList1);

        jSplitPane3.setTopComponent(jScrollPane3);

        jScrollPane1.setPreferredSize(new Dimension(76, 224));

        jTree1.setAlignmentX(0.0F);
        jTree1.setDragEnabled(true);
        jTree1.setMinimumSize(new Dimension(100, 50));
        jTree1.setRootVisible(false);
        jTree1.setShowsRootHandles(true);
        jScrollPane1.setViewportView(jTree1);

        jSplitPane3.setBottomComponent(jScrollPane1);

        jPanel2.add(jSplitPane3);

        jSplitPane1.setLeftComponent(jPanel2);

        jSplitPane2.setDividerLocation(120);
        jSplitPane2.setOrientation(JSplitPane.VERTICAL_SPLIT);
        jSplitPane2.setResizeWeight(0.5);
        jSplitPane2.setPreferredSize(new Dimension(350, 271));

        jScrollPane4.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        jScrollPane4.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS);
        jScrollPane4.setMinimumSize(new Dimension(6, 63));

        jTextPane1.setEditable(false);
        jTextPane1.setFocusCycleRoot(false);
        jTextPane1.setFocusable(false);
        jTextPane1.setRequestFocusEnabled(false);
        jScrollPane4.setViewportView(jTextPane1);

        jSplitPane2.setTopComponent(jScrollPane4);

        jPanel1.setBackground(new Color(153, 153, 153));
        jPanel1.setEnabled(false);
        jPanel1.setFocusable(false);

        GroupLayout jPanel1Layout = new GroupLayout(jPanel1);
        jPanel1.setLayout(jPanel1Layout);
        jPanel1Layout.setHorizontalGroup(
                jPanel1Layout.createParallelGroup(GroupLayout.Alignment.LEADING)
                        .addGap(0, 0, Short.MAX_VALUE)
        );
        jPanel1Layout.setVerticalGroup(
                jPanel1Layout.createParallelGroup(GroupLayout.Alignment.LEADING)
                        .addGap(0, 0, Short.MAX_VALUE)
        );

        jSplitPane2.setRightComponent(jPanel1);

        jSplitPane1.setRightComponent(jSplitPane2);

        jPanel3.add(jSplitPane1, BorderLayout.CENTER);

        getContentPane().add(jPanel3, BorderLayout.CENTER);

        pack();
    }

    private void formWindowLostFocus(WindowEvent evt) {
        getRootPane().setCursor(Cursor.getDefaultCursor());
        if (evt.getOppositeWindow() == null || !(evt.getOppositeWindow() instanceof PatchFrame)) {
            cancel();
        } else if (accepted) {
            accept();
        } else {
            cancel();
        }
    }

    private void jButtonCancelActionPerformed(ActionEvent evt) {
        cancel();
    }

    private void jButtonAcceptActionPerformed(ActionEvent evt) {
        accept();
    }
}
