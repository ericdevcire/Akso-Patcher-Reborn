package axoloti.swingui;

import java.awt.Cursor;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;

/**
 *
 * @author jtaelman
 */
public class TransparentCursor {

    private TransparentCursor() {
    }

    private static Cursor transparentCursor;

    public static Cursor get() {
        // Akso fix: controls no longer warp the pointer back (see ACtrlComponent),
        // so keep it visible while dragging, as a vertical-drag cursor.
        if (transparentCursor == null) {
            transparentCursor = Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR);
        }
        return transparentCursor;
    }

}
