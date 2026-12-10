package axoloti.swingui.patch.object;

import java.awt.Component;
import java.awt.Container;
import java.awt.LayoutManager;
import javax.swing.BoxLayout;

/**
 * Akso fix: the parameters and displays of an object are stacked in a
 * column, each row being "name, then control". Names of different lengths
 * left the controls out of line. Rows give their name part the width of the
 * widest name in the column, so the controls line up.
 */
public final class LabelColumn {

    /** A row of the column: a parameter or display view. */
    public interface Row {

        /** Width of the name part, as it would be on its own (0 if hidden). */
        int naturalLabelWidth();
    }

    private LabelColumn() {
    }

    /**
     * @param row the view asking
     * @param own the natural width of its name part
     * @return the width to give its name part
     */
    public static int width(Component row, int own) {
        Container column = row.getParent();
        if (column == null || !isVertical(column)) {
            return own;
        }
        int max = own;
        for (Component c : column.getComponents()) {
            if (c != row && c instanceof Row && c.isVisible()) {
                max = Math.max(max, ((Row) c).naturalLabelWidth());
            }
        }
        return max;
    }

    private static boolean isVertical(Container column) {
        LayoutManager l = column.getLayout();
        if (l instanceof BoxLayout) {
            int axis = ((BoxLayout) l).getAxis();
            return axis == BoxLayout.Y_AXIS || axis == BoxLayout.PAGE_AXIS;
        }
        return false;
    }
}
