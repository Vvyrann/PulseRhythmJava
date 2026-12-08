package ui.screens;

import app.Application;
import models.SongGroup;
import ui.Theme;
import ui.Widgets;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/** Main menu: brand lock-up lower-left, action console upper-right, tracklist ticker along the bottom. */
public final class TitleScreen extends JPanel implements Screen {
    private final Application app;
    private final Widgets.Glass menu = new Widgets.Glass(new GridBagLayout(), 22);
    private List<String> tracks = List.of();

    public TitleScreen(Application app) {
        this.app = app;
        setOpaque(false);
        setLayout(null);
        add(menu);
    }

    @Override public void onShow() {
        double sc = app.scale();
        menu.removeAll();
        menu.setBorder(BorderFactory.createEmptyBorder(26, 30, 26, 30));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.fill = GridBagConstraints.HORIZONTAL; c.insets = new Insets(5, 0, 5, 0);
        float fs = (float) (18 * sc);
        Dimension d = new Dimension((int) (280 * sc), (int) (46 * sc));
        add(menu, c, "Play", true, fs, d, app::continueOrSelect);
        add(menu, c, "Song Selection", false, fs, d, () -> app.show(Application.SONGS));
        add(menu, c, "Import Song", false, fs, d, app::chooseImportSong);
        add(menu, c, "Import Beatmap", false, fs, d, app::chooseImportBeatmap);
        add(menu, c, "Settings", false, fs, d, () -> app.openSettings(() -> app.show(Application.TITLE)));
        add(menu, c, "Statistics", false, fs, d, () -> app.show(Application.STATS));
        add(menu, c, "Exit", false, fs, d, app::quit);

        List<String> t = new ArrayList<>();
        for (SongGroup g : app.library.getGroups()) if (!g.imported) t.add(g.title);
        tracks = t;
        revalidate(); repaint();
    }

    private static void add(JPanel p, GridBagConstraints c, String text, boolean primary, float size, Dimension d, Runnable r) {
        Widgets.NeonButton b = new Widgets.NeonButton(text, primary).size(size).onClick(r);
        b.setPreferredSize(d);
        p.add(b, c);
    }

    @Override public void doLayout() {
        Dimension pd = menu.getPreferredSize();
        int x = Math.max(24, getWidth() - pd.width - Math.max(40, getWidth() / 12));
        int y = Math.max(24, (getHeight() - pd.height) / 3);
        menu.setBounds(x, y, pd.width, pd.height);
    }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.aa(g);
        double sc = app.scale();
        int x = Math.max(32, getWidth() / 14);
        int ticker = getHeight() - (int) (34 * sc);
        int hintY = ticker - (int) (36 * sc), tagY = hintY - (int) (30 * sc);
        g.setFont(Theme.bodyPlain((float) (14 * sc)));
        g.setColor(Theme.TEXT3);
        String k = String.format("%s to play  ·  Esc to pause  ·  drag an audio file or a beatmap folder onto the window to import", keys());
        g.drawString(k, x, hintY);
        g.setFont(Theme.body((float) (22 * sc)));
        g.setColor(Theme.TEXT2);
        g.drawString("Lock onto the pulse.", x, tagY);
        float big = (float) (Math.min(84, getWidth() / 11.0) * sc);
        g.setFont(Theme.display(big));
        FontMetrics fm = g.getFontMetrics();
        int rhythmY = tagY - (int) (22 * sc) - fm.getDescent();
        int pulseY = rhythmY - (int) (fm.getHeight() * 0.92);
        Theme.glowText(g, "RHYTHM", x, rhythmY, Theme.PINK, Theme.alpha(Theme.PINK, 0.55), 10);
        Theme.glowText(g, "PULSE", x, pulseY, Theme.TEXT1, Theme.alpha(Theme.CYAN, 0.55), 10);
        g.setFont(Theme.display((float) (14 * sc)));
        g.setColor(Theme.CYAN);
        g.drawString("// SYSTEM ONLINE", x, pulseY - fm.getAscent() - (int) (12 * sc));

        // tracklist ticker
        int ty = ticker;
        g.setFont(Theme.display((float) (11 * sc)));
        g.setColor(Theme.CYAN);
        String label = "TRACKLIST";
        g.drawString(label, x, ty);
        int tx = x + g.getFontMetrics().stringWidth(label) + 22;
        g.setFont(Theme.body((float) (15 * sc)));
        g.setColor(Theme.TEXT3);
        for (String t : tracks) {
            g.drawString(t, tx, ty);
            tx += g.getFontMetrics().stringWidth(t) + 30;
            if (tx > getWidth() - 40) break;
        }
        g.dispose();
    }

    private String keys() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) sb.append(i > 0 ? " " : "").append(input.InputManager.keyLabel(app.settings.keys[i]));
        return sb.toString();
    }
}
