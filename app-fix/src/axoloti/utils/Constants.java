package axoloti.utils;

import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Akso Patcher Reborn — Modern geometric sans-serif & tabular monospace typography.
 */
public class Constants {

    private Constants() {
    }

    private static Font pickFont(String[] preferred, int style, float size, String fallback) {
        try {
            Set<String> available = new HashSet<>(Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
            for (String name : preferred) {
                if (available.contains(name)) {
                    return new Font(name, style, Math.round(size)).deriveFont(size);
                }
            }
        } catch (Throwable ignored) {
        }
        return new Font(fallback, style, Math.round(size)).deriveFont(size);
    }

    private static final String[] UI_FAMILIES = {"SF Pro Text", "Inter", "Helvetica Neue", "Arial"};
    private static final String[] MONO_FAMILIES = {"SF Mono", "JetBrains Mono", "Menlo", "Monaco"};

    public static final Font FONT = pickFont(UI_FAMILIES, Font.PLAIN, 10.0f, Font.SANS_SERIF);
    public static final Font FONT_TITLE = pickFont(UI_FAMILIES, Font.BOLD, 10.0f, Font.SANS_SERIF);
    public static final Font FONT_MONO = pickFont(MONO_FAMILIES, Font.PLAIN, 8.5f, Font.MONOSPACED);

    public static final int X_GRID = 14;
    public static final int Y_GRID = 14;

    public static final Color TRANSPARENT = new Color(255, 255, 255, 0);

    public static final int PATCH_SIZE = 5000;

    public static final String OBJECT_LAYER_PANEL = "OBJECT_LAYER_PANEL";
    public static final String DRAGGED_OBJECT_LAYER_PANEL = "DRAGGED_OBJECT_LAYER_PANEL";

    public static final String TEMP_OBJECT_SUFFIX = "____tmp";

    public static final double PICCOLO_VIEW_SCALE_UPPER_BOUND = 40.0d;
    public static final double PICCOLO_VIEW_SCALE_LOWER_BOUND = 0.1d;
}
