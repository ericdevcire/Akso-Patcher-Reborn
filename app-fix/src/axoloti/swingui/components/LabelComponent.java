package axoloti.swingui.components;

import axoloti.preferences.Theme;
import axoloti.utils.Constants;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JLabel;

/**
 * Akso Patcher Reborn — Crisp anti-aliased label with dynamic theme foreground.
 */
public class LabelComponent extends JLabel {

    public LabelComponent(String text) {
        super(text);
        initComponent();
    }

    private void initComponent() {
        setFont(Constants.FONT);
        setOpaque(false);
        setForeground(Theme.getCurrentTheme().Label_Text);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        super.paintComponent(g);
    }
}
