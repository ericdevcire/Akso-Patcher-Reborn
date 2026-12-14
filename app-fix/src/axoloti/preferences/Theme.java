package axoloti.preferences;

import axoloti.FileUtils;
import static axoloti.FileUtils.axtFileFilter;
import axoloti.objectlibrary.AxoObjects;
import axoloti.swingui.MainFrame;
import axoloti.utils.ColorConverter;
import java.awt.Color;
import java.io.File;
import java.io.FileInputStream;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import org.simpleframework.xml.Element;
import org.simpleframework.xml.Root;
import org.simpleframework.xml.Serializer;
import org.simpleframework.xml.convert.Registry;
import org.simpleframework.xml.convert.RegistryStrategy;
import org.simpleframework.xml.core.Persister;
import org.simpleframework.xml.strategy.Strategy;

/**
 * Akso Patcher Reborn — Atelier Light (default) & Atelier Dark themes.
 * Preserves 100% XML and binary compatibility with upstream Axoloti/Akso Theme.
 */
@Root
public class Theme {

    public static final String ATELIER_LIGHT = "Atelier Light";
    public static final String ATELIER_DARK = "Atelier Dark";

    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    public static void addThemeChangeListener(Runnable r) {
        if (r != null && !LISTENERS.contains(r)) {
            LISTENERS.add(r);
        }
    }

    public static void removeThemeChangeListener(Runnable r) {
        LISTENERS.remove(r);
    }

    private static void fireThemeChanged() {
        for (Runnable r : LISTENERS) {
            try {
                r.run();
            } catch (Exception ex) {
                Logger.getLogger(Theme.class.getName()).log(Level.WARNING, "Theme listener error", ex);
            }
        }
    }

    public Theme() {
        super();
        applyAtelierLight(this);
    }

    public static Theme createAtelierLight() {
        Theme t = new Theme();
        applyAtelierLight(t);
        return t;
    }

    public static Theme createAtelierDark() {
        Theme t = new Theme();
        applyAtelierDark(t);
        return t;
    }

    private static void applyAtelierLight(Theme t) {
        t.Theme_Name = ATELIER_LIGHT;

        // Canvas backgrounds (Live = light, edit/unlocked = slightly darker cool gray)
        t.Patch_Unlocked_Background = new Color(0xD8, 0xDC, 0xE3);
        t.Patch_Locked_Background = new Color(0xEA, 0xEC, 0xF0);

        // Text & console
        t.Error_Text = new Color(0xD9, 0x4E, 0x4E);
        t.Normal_Text = new Color(0x1F, 0x24, 0x2D);
        t.Warning_Text = new Color(0x3B, 0x82, 0xD6);
        t.Console_Background = new Color(0xFA, 0xFB, 0xFC);
        t.Label_Text = new Color(0x2B, 0x31, 0x3C);

        // Nets / cables (refined semantic Akso palette)
        t.Cable_Default = new Color(0x64, 0x6E, 0x7E);
        t.Cable_Shadow = new Color(0, 0, 0, 20);
        t.Cable_Bool32 = new Color(0xD9, 0xA1, 0x36);
        t.Cable_CharPointer32 = new Color(0xB5, 0x72, 0x82);
        t.Cable_Zombie = new Color(0xA0, 0xA8, 0xB4);
        t.Cable_Frac32 = new Color(0x3B, 0x82, 0xD6);
        t.Cable_Frac32Buffer = new Color(0xD9, 0x4E, 0x4E);
        t.Cable_Int32 = new Color(0x3A, 0xA6, 0x6E);
        t.Cable_Int32Pointer = new Color(0x9A, 0x5B, 0xB5);
        t.Cable_Int8Array = new Color(0x9A, 0x5B, 0xB5);
        t.Cable_Int8Pointer = new Color(0x9A, 0x5B, 0xB5);

        // Objects
        t.Object_Default_Background = new Color(0xFF, 0xFF, 0xFF);
        t.Object_Default_Foreground = new Color(0x1F, 0x24, 0x2D);
        t.Object_TitleBar_Background = new Color(0xEC, 0xEF, 0xF4);
        t.Object_TitleBar_Foreground = new Color(0x1F, 0x24, 0x2D);
        t.Object_Border_Unselected = new Color(0xD5, 0xDA, 0xE3);
        t.Object_Border_Selected = new Color(0x3B, 0x82, 0xD6);
        t.Object_Zombie_Background = new Color(0xFC, 0xE8, 0xE8);

        // Parameters
        t.Parameter_Default_Background = new Color(0xFF, 0xFF, 0xFF);
        t.Parameter_Default_Foreground = new Color(0x2B, 0x31, 0x3C);
        t.Parameter_On_Parent_Highlight = new Color(0x3B, 0x82, 0xD6);
        t.Parameter_Preset_Highlight = new Color(0xD9, 0xA1, 0x36);

        // Components
        t.Component_Primary = new Color(0x26, 0x2C, 0x36);
        t.Component_Mid_Dark = new Color(0x88, 0x92, 0xA2);
        t.Component_Mid = new Color(0xB4, 0xBC, 0xC9);
        t.Component_Mid_Light = new Color(0xDD, 0xE2, 0xEA);
        t.Component_Secondary = new Color(0xF8, 0xF9, 0xFB);
        t.Component_Illuminated = new Color(0x3B, 0x82, 0xD6);

        // Keyboard
        t.Keyboard_Light = new Color(0xFF, 0xFF, 0xFF);
        t.Keyboard_Mid = new Color(0xD5, 0xDA, 0xE3);
        t.Keyboard_Dark = new Color(0x26, 0x2C, 0x36);

        // LED & VU
        t.Led_Strip_On = new Color(0x3A, 0xA6, 0x6E);
        t.Led_Strip_Off = new Color(0xDC, 0xE1, 0xE8);

        t.VU_Dark_Green = new Color(0xE3, 0xEC, 0xE7);
        t.VU_Dark_Yellow = new Color(0xF0, 0xEB, 0xDD);
        t.VU_Dark_Red = new Color(0xF2, 0xE2, 0xE2);

        t.VU_Bright_Green = new Color(0x3A, 0xA6, 0x6E);
        t.VU_Bright_Yellow = new Color(0xDF, 0xA6, 0x38);
        t.VU_Bright_Red = new Color(0xD9, 0x4E, 0x4E);

        t.Patch_Border = new Color(0xD5, 0xDA, 0xE3);
    }

    private static void applyAtelierDark(Theme t) {
        t.Theme_Name = ATELIER_DARK;

        // Canvas backgrounds (deep matte charcoal)
        t.Patch_Unlocked_Background = new Color(0x16, 0x18, 0x1C);
        t.Patch_Locked_Background = new Color(0x11, 0x13, 0x17);

        // Text & console
        t.Error_Text = new Color(0xE8, 0x64, 0x64);
        t.Normal_Text = new Color(0xE6, 0xEA, 0xF0);
        t.Warning_Text = new Color(0x64, 0xA8, 0xF5);
        t.Console_Background = new Color(0x1B, 0x1E, 0x24);
        t.Label_Text = new Color(0xDC, 0xE1, 0xEA);

        // Nets / cables
        t.Cable_Default = new Color(0x8E, 0x98, 0xA8);
        t.Cable_Shadow = new Color(0, 0, 0, 80);
        t.Cable_Bool32 = new Color(0xE8, 0xC2, 0x5E);
        t.Cable_CharPointer32 = new Color(0xCF, 0x80, 0x90);
        t.Cable_Zombie = new Color(0x6A, 0x73, 0x82);
        t.Cable_Frac32 = new Color(0x5E, 0xA2, 0xF5);
        t.Cable_Frac32Buffer = new Color(0xE6, 0x5E, 0x5E);
        t.Cable_Int32 = new Color(0x58, 0xC8, 0x8E);
        t.Cable_Int32Pointer = new Color(0xBC, 0x80, 0xDC);
        t.Cable_Int8Array = new Color(0xBC, 0x80, 0xDC);
        t.Cable_Int8Pointer = new Color(0xBC, 0x80, 0xDC);

        // Objects (clearly lighter graphite gray than the canvas)
        t.Object_Default_Background = new Color(0x27, 0x2B, 0x33);
        t.Object_Default_Foreground = new Color(0xE6, 0xEA, 0xF0);
        t.Object_TitleBar_Background = new Color(0x32, 0x37, 0x42);
        t.Object_TitleBar_Foreground = new Color(0xF0, 0xF3, 0xF8);
        t.Object_Border_Unselected = new Color(0x41, 0x48, 0x56);
        t.Object_Border_Selected = new Color(0x5A, 0xC8, 0xFA);
        t.Object_Zombie_Background = new Color(0x4E, 0x26, 0x2A);

        // Parameters
        t.Parameter_Default_Background = new Color(0x27, 0x2B, 0x33);
        t.Parameter_Default_Foreground = new Color(0xDC, 0xE1, 0xEA);
        t.Parameter_On_Parent_Highlight = new Color(0x5A, 0xC8, 0xFA);
        t.Parameter_Preset_Highlight = new Color(0xE8, 0xC2, 0x5E);

        // Components
        t.Component_Primary = new Color(0xE6, 0xEA, 0xF0);
        t.Component_Mid_Dark = new Color(0x78, 0x82, 0x94);
        t.Component_Mid = new Color(0x52, 0x5A, 0x6A);
        t.Component_Mid_Light = new Color(0x3A, 0x40, 0x4E);
        t.Component_Secondary = new Color(0x1D, 0x20, 0x27);
        t.Component_Illuminated = new Color(0x5A, 0xC8, 0xFA);

        // Keyboard
        t.Keyboard_Light = new Color(0xDC, 0xE1, 0xEA);
        t.Keyboard_Mid = new Color(0x52, 0x5A, 0x6A);
        t.Keyboard_Dark = new Color(0x1D, 0x20, 0x27);

        // LED & VU
        t.Led_Strip_On = new Color(0x58, 0xC8, 0x8E);
        t.Led_Strip_Off = new Color(0x38, 0x3E, 0x4B);

        t.VU_Dark_Green = new Color(0x24, 0x38, 0x2E);
        t.VU_Dark_Yellow = new Color(0x3B, 0x34, 0x22);
        t.VU_Dark_Red = new Color(0x3E, 0x24, 0x28);

        t.VU_Bright_Green = new Color(0x58, 0xC8, 0x8E);
        t.VU_Bright_Yellow = new Color(0xE8, 0xC2, 0x5E);
        t.VU_Bright_Red = new Color(0xE6, 0x5E, 0x5E);

        t.Patch_Border = new Color(0x41, 0x48, 0x56);
    }

    public boolean isDark() {
        if (Object_Default_Background == null) {
            return false;
        }
        int lum = (Object_Default_Background.getRed() * 299
                + Object_Default_Background.getGreen() * 587
                + Object_Default_Background.getBlue() * 114) / 1000;
        return lum < 128;
    }

    public Color getCanvasDotColor() {
        return isDark() ? new Color(0x2A, 0x2F, 0x38) : new Color(0xC0, 0xC6, 0xD0);
    }

    public Color getGraphBackground() {
        return isDark() ? new Color(0x1D, 0x20, 0x27) : new Color(0xF8, 0xF9, 0xFB);
    }

    public Color getGraphGridColor() {
        return isDark() ? new Color(0x2D, 0x32, 0x3D) : new Color(0xE6, 0xEA, 0xF0);
    }

    public Color getGraphAxisColor() {
        return isDark() ? new Color(0x3F, 0x46, 0x55) : new Color(0xD2, 0xD8, 0xE2);
    }

    public Color getMutedTextColor() {
        return isDark() ? new Color(0x98, 0xA2, 0xB3) : new Color(0x6E, 0x77, 0x87);
    }

    public static void toggleLightDark() {
        Theme cur = getCurrentTheme();
        if (cur.isDark()) {
            currentTheme = createAtelierLight();
        } else {
            currentTheme = createAtelierDark();
        }
        fireThemeChanged();
    }

    private static final Registry REGISTRY = new Registry();
    private static final Strategy STRATEGY = new RegistryStrategy(Theme.REGISTRY);
    private static final Serializer SERIALIZER = new Persister(Theme.STRATEGY);

    static {
        try {
            REGISTRY.bind(Color.class, ColorConverter.class);
        } catch (Exception e) {
            Logger.getLogger(AxoObjects.class.getName()).log(Level.SEVERE, null, e);
        }
    }

    private static Theme currentTheme;

    @Element
    public String Theme_Name = ATELIER_LIGHT;

    // backgrounds
    @Element
    public Color Patch_Unlocked_Background = new Color(0xD8, 0xDC, 0xE3);
    @Element
    public Color Patch_Locked_Background = new Color(0xEA, 0xEC, 0xF0);

    // text
    @Element
    public Color Error_Text = new Color(0xD9, 0x4E, 0x4E);
    @Element
    public Color Normal_Text = new Color(0x1F, 0x24, 0x2D);
    @Element
    public Color Warning_Text = new Color(0x3B, 0x82, 0xD6);
    @Element
    public Color Console_Background = new Color(0xFA, 0xFB, 0xFC);
    @Element
    public Color Label_Text;

    // nets
    @Element
    public Color Cable_Default = new Color(0x64, 0x6E, 0x7E);
    @Element
    public Color Cable_Shadow = new Color(0, 0, 0, 20);
    @Element
    public Color Cable_Bool32 = new Color(0xD9, 0xA1, 0x36);
    @Element
    public Color Cable_CharPointer32 = new Color(0xB5, 0x72, 0x82);
    @Element
    public Color Cable_Zombie = new Color(0xA0, 0xA8, 0xB4);
    @Element
    public Color Cable_Frac32 = new Color(0x3B, 0x82, 0xD6);
    @Element
    public Color Cable_Frac32Buffer = new Color(0xD9, 0x4E, 0x4E);
    @Element
    public Color Cable_Int32 = new Color(0x3A, 0xA6, 0x6E);
    @Element
    public Color Cable_Int32Pointer = new Color(0x9A, 0x5B, 0xB5);
    @Element
    public Color Cable_Int8Array = new Color(0x9A, 0x5B, 0xB5);
    @Element
    public Color Cable_Int8Pointer = new Color(0x9A, 0x5B, 0xB5);

    // objects
    @Element
    public Color Object_Default_Background;
    @Element
    public Color Object_Default_Foreground;
    @Element
    public Color Object_TitleBar_Background = new Color(0xEC, 0xEF, 0xF4);
    @Element
    public Color Object_TitleBar_Foreground;
    @Element
    public Color Object_Border_Unselected = new Color(0xD5, 0xDA, 0xE3);
    @Element
    public Color Object_Border_Selected = new Color(0x3B, 0x82, 0xD6);
    @Element
    public Color Object_Zombie_Background = new Color(0xFC, 0xE8, 0xE8);

    @Element
    public Color Parameter_Default_Background;
    @Element
    public Color Parameter_Default_Foreground;
    @Element
    public Color Parameter_On_Parent_Highlight = new Color(0x3B, 0x82, 0xD6);
    @Element
    public Color Parameter_Preset_Highlight = new Color(0xD9, 0xA1, 0x36);

    @Element
    public Color Component_Primary = new Color(0x26, 0x2C, 0x36);
    @Element
    public Color Component_Mid_Dark = new Color(0x88, 0x92, 0xA2);
    @Element
    public Color Component_Mid = new Color(0xB4, 0xBC, 0xC9);
    @Element
    public Color Component_Mid_Light = new Color(0xDD, 0xE2, 0xEA);
    @Element
    public Color Component_Secondary = new Color(0xF8, 0xF9, 0xFB);
    @Element
    public Color Component_Illuminated = new Color(0x3B, 0x82, 0xD6);

    @Element
    public Color Keyboard_Light = Color.WHITE;
    @Element
    public Color Keyboard_Mid = new Color(0xD5, 0xDA, 0xE3);
    @Element
    public Color Keyboard_Dark = new Color(0x26, 0x2C, 0x36);

    @Element
    public Color Led_Strip_On = new Color(0x3A, 0xA6, 0x6E);
    @Element
    public Color Led_Strip_Off = new Color(0xDC, 0xE1, 0xE8);

    @Element
    public Color VU_Dark_Green = new Color(0xE3, 0xEC, 0xE7);
    @Element
    public Color VU_Dark_Yellow = new Color(0xF0, 0xEB, 0xDD);
    @Element
    public Color VU_Dark_Red = new Color(0xF2, 0xE2, 0xE2);

    @Element
    public Color VU_Bright_Green = new Color(0x3A, 0xA6, 0x6E);
    @Element
    public Color VU_Bright_Yellow = new Color(0xDF, 0xA6, 0x38);
    @Element
    public Color VU_Bright_Red = new Color(0xD9, 0x4E, 0x4E);

    @Element
    public Color Patch_Border = new Color(0xD5, 0xDA, 0xE3);

    private File askFileToSave(JFrame frame) {
        final JFileChooser fc = new JFileChooser(Preferences.getPreferences().getCurrentFileDirectory());
        fc.setAcceptAllFileFilterUsed(false);
        fc.addChoosableFileFilter(FileUtils.axtFileFilter);

        String fn = Theme_Name;
        File f = new File(fn);
        fc.setSelectedFile(f);

        String ext = "";
        int dot = fn.lastIndexOf('.');
        if (dot > 0 && fn.length() > dot + 3) {
            ext = fn.substring(dot);
        }
        if (ext.equalsIgnoreCase(".axt")) {
            fc.setFileFilter(FileUtils.axtFileFilter);
        }

        int returnVal = fc.showSaveDialog(frame);
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            String filterext = ".axt";
            if (fc.getFileFilter() == FileUtils.axtFileFilter) {
                filterext = ".axt";
            }

            File fileToBeSaved = fc.getSelectedFile();
            ext = "";
            String fname = fileToBeSaved.getAbsolutePath();
            dot = fname.lastIndexOf('.');
            if (dot > 0 && fname.length() > dot + 3) {
                ext = fname.substring(dot);
            }

            if (ext.equalsIgnoreCase(".axt")) {
                fileToBeSaved = new File(fc.getSelectedFile().toString());
            } else if (!ext.equals(filterext)) {
                Object[] options = {"Yes", "No"};
                int n = JOptionPane.showOptionDialog(frame,
                        "File does not match filter, do you want to change extension to " + filterext + " ?",
                        "Axoloti asks:",
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.QUESTION_MESSAGE,
                        null,
                        options,
                        options[1]);
                switch (n) {
                    case JOptionPane.YES_OPTION:
                        fileToBeSaved = new File(fname.substring(0, fname.length() - ext.length()) + filterext);
                        break;
                    case JOptionPane.NO_OPTION:
                        return null;
                }
            }

            if (fileToBeSaved.exists()) {
                Object[] options = {"Yes", "No"};
                int n = JOptionPane.showOptionDialog(frame,
                        "File exists, do you want to overwrite ?",
                        "Axoloti asks:",
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.QUESTION_MESSAGE,
                        null,
                        options,
                        options[1]);
                switch (n) {
                    case JOptionPane.YES_OPTION:
                        break;
                    case JOptionPane.NO_OPTION:
                        return null;
                }
            }
            return fileToBeSaved;
        } else {
            return null;
        }
    }

    private static JFileChooser getFileChooser() {
        JFileChooser fc = new JFileChooser(Preferences.getPreferences().getCurrentFileDirectory());
        fc.setAcceptAllFileFilterUsed(false);
        fc.addChoosableFileFilter(axtFileFilter);
        return fc;
    }

    public static void load(JFrame frame) {
        JFileChooser fc = getFileChooser();
        int returnVal = fc.showOpenDialog(frame);
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            Preferences.getPreferences().setCurrentFileDirectory(fc.getCurrentDirectory().getPath());
            Preferences.getPreferences().savePrefs();
            File f = fc.getSelectedFile();
            if (axtFileFilter.accept(f)) {
                try (FileInputStream inputStream = new FileInputStream(f)) {
                    currentTheme = Theme.SERIALIZER.read(Theme.class, inputStream);
                    Preferences.getPreferences().setThemePath(f.getAbsolutePath());
                    fireThemeChanged();
                } catch (Exception ex) {
                    Logger.getLogger(MainFrame.class.getName()).log(Level.SEVERE, "Unable to open theme {0}", new Object[]{ex});
                }
            }
        }
    }

    public void save(JFrame frame) {
        File fileToBeSaved = askFileToSave(frame);
        if (fileToBeSaved != null) {
            try {
                Theme.SERIALIZER.write(this, fileToBeSaved);
                Preferences.getPreferences().setThemePath(fileToBeSaved.getAbsolutePath());
            } catch (Exception e) {
                Logger.getLogger(AxoObjects.class.getName()).log(Level.SEVERE, null, e);
            }
        }
    }

    public static void loadDefaultTheme() {
        currentTheme = createAtelierLight();
        Preferences.getPreferences().setThemePath(null);
        fireThemeChanged();
    }

    public static Theme getCurrentTheme() {
        if (currentTheme == null) {
            String themePath = Preferences.getPreferences().getThemePath();
            if (themePath == null) {
                currentTheme = createAtelierLight();
            } else {
                try (FileInputStream inputStream = new FileInputStream(new File(themePath))) {
                    currentTheme = Theme.SERIALIZER.read(Theme.class, inputStream);
                } catch (Exception ex) {
                    currentTheme = createAtelierLight();
                }
            }
        }
        return currentTheme;
    }
}
