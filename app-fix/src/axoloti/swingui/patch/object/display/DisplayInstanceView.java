package axoloti.swingui.patch.object.display;

import axoloti.abstractui.IDisplayInstanceView;
import axoloti.patch.object.display.DisplayInstance;
import axoloti.swingui.components.LabelComponent;
import axoloti.swingui.mvc.ViewPanel;
import java.beans.PropertyChangeEvent;
import javax.swing.BoxLayout;

public abstract class DisplayInstanceView extends ViewPanel<DisplayInstance> implements IDisplayInstanceView, axoloti.swingui.patch.object.LabelColumn.Row {

    private LabelComponent label;
    private String labelOverride = null;

    DisplayInstanceView(DisplayInstance displayInstance) {
        super(displayInstance);
        initComponents();
    }

    private void initComponents() {
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.LINE_AXIS));
        // Akso fix: left-align in the object's column; centred rows of different
        // widths (vuLeft / vuRight) were shifted against each other.
        setAlignmentX(LEFT_ALIGNMENT);
        // Akso fix: name as wide as the widest name of the object's column.
        label = new LabelComponent("") {
            @Override
            public java.awt.Dimension getPreferredSize() {
                java.awt.Dimension d = super.getPreferredSize();
                d.width = axoloti.swingui.patch.object.LabelColumn.width(DisplayInstanceView.this, d.width);
                return d;
            }

            @Override
            public java.awt.Dimension getMinimumSize() {
                return getPreferredSize();
            }

            @Override
            public java.awt.Dimension getMaximumSize() {
                return getPreferredSize();
            }
        };
        add(label);
        // Akso fix: small margins, as for parameters.
        setBorder(javax.swing.BorderFactory.createEmptyBorder(
                axoloti.swingui.patch.object.parameter.ParameterInstanceView.ROW_MARGIN, 0,
                axoloti.swingui.patch.object.parameter.ParameterInstanceView.ROW_MARGIN, 0));
        add(javax.swing.Box.createHorizontalStrut(axoloti.swingui.patch.object.parameter.ParameterInstanceView.NAME_GAP));
        setSize(getPreferredSize());
    }

    public void setLabelOverride(String override) {
        this.labelOverride = override;
        if (label != null) {
            if (override != null) {
                label.setText(override);
            } else if (getDModel() != null && getDModel().getDModel() != null) {
                label.setText(getDModel().getDModel().getName());
            }
            revalidate();
            doLayout();
        }
    }

    @Override
    public void modelPropertyChange(PropertyChangeEvent evt) {
        if (DisplayInstance.NAME.is(evt)) {
            label.setText(labelOverride != null ? labelOverride : (String) evt.getNewValue());
            doLayout();
        } else if (DisplayInstance.NOLABEL.is(evt)) {
            Boolean b = (Boolean) evt.getNewValue();
            if (b == null) {
                b = false;
            }
            label.setVisible(!b);
        } else if (DisplayInstance.DESCRIPTION.is(evt)) {
            String s = (String) evt.getNewValue();
            if ((s != null) && (s.isEmpty())) {
                s = null;
            }
            setToolTipText(s);
        }
    }

    @Override
    public int naturalLabelWidth() {
        if (label == null || !label.isVisible()) {
            return 0;
        }
        String t = label.getText();
        return label.getFontMetrics(label.getFont()).stringWidth(t == null ? "" : t)
                + label.getInsets().left + label.getInsets().right;
    }

    @Override
    public void dispose() {
    }

}
