package ui.screens;

import ui.Theme;
import ui.Widgets;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;

/** Pause menu: Resume / Retry / Settings / Song Selection / Main Menu. */
public final class PauseOverlay extends JPanel {
    public PauseOverlay(Runnable resume, Runnable retry, Runnable settings, Runnable songs, Runnable menu) {
        super(new GridBagLayout());
        setOpaque(false); setVisible(false);
        MouseAdapter swallow = new MouseAdapter() {};
        addMouseListener(swallow); addMouseMotionListener(swallow);

        Widgets.Glass card = new Widgets.Glass(new GridBagLayout(), 22);
        card.setBorder(BorderFactory.createEmptyBorder(28, 48, 32, 48));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.fill = GridBagConstraints.HORIZONTAL; c.insets = new Insets(5, 0, 5, 0);
        JLabel title = Widgets.label("PAUSED", 30, Theme.TEXT1, true);
        title.setHorizontalAlignment(SwingConstants.CENTER);
        c.insets = new Insets(0, 0, 18, 0);
        card.add(title, c);
        c.insets = new Insets(5, 0, 5, 0);
        card.add(btn("Resume", true, resume), c);
        card.add(btn("Retry", false, retry), c);
        card.add(btn("Settings", false, settings), c);
        card.add(btn("Song Selection", false, songs), c);
        card.add(btn("Main Menu", false, menu), c);
        JLabel hint = Widgets.label("Esc to resume", 13, Theme.TEXT3, false);
        hint.setHorizontalAlignment(SwingConstants.CENTER);
        c.insets = new Insets(14, 0, 0, 0);
        card.add(hint, c);
        add(card);
    }

    private static Widgets.NeonButton btn(String t, boolean primary, Runnable r) {
        Widgets.NeonButton b = new Widgets.NeonButton(t, primary).size(17).onClick(r);
        b.setPreferredSize(new Dimension(260, 44));
        return b;
    }

    @Override protected void paintComponent(Graphics g) {
        g.setColor(new Color(5, 3, 12, 175)); g.fillRect(0, 0, getWidth(), getHeight());
    }
}
