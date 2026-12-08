package ui.screens;

import app.Application;
import game.Difficulty;
import game.Mods;
import models.SongGroup;
import ui.Theme;
import ui.Widgets;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** Difficulty select (Easy/Normal/Hard/Expert) with mod pills, speed presets and the Practice Mode toggle. */
public final class DifficultyScreen extends JPanel implements Screen {
    private final Application app;
    private SongGroup group;
    private SongGroup.Diff chart;
    private final Mods mods = new Mods();
    private boolean practice;
    private final JPanel body = new JPanel(new BorderLayout(0, 18));

    public DifficultyScreen(Application app) {
        this.app = app;
        setOpaque(false);
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(24, 40, 24, 40));
        body.setOpaque(false);
        add(body);
    }

    public void open(SongGroup g, SongGroup.Diff c) { group = g; chart = c; }
    public Mods mods() { return mods; }
    public boolean practice() { return practice; }

    @Override public void onShow() {
        body.removeAll();
        if (group == null || chart == null) { app.show(Application.SONGS); return; }
        double sc = app.scale();

        JPanel head = new JPanel(new BorderLayout(20, 0)); head.setOpaque(false);
        Widgets.NeonButton back = new Widgets.NeonButton("← Back", false).onClick(() -> app.show(Application.SONGS));
        head.add(Widgets.row(0, back), BorderLayout.WEST);
        JPanel titles = new JPanel(); titles.setOpaque(false); titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(Widgets.label("// CHOOSE DIFFICULTY", (float) (12 * sc), Theme.CYAN, true));
        titles.add(Widgets.label(group.title, (float) (30 * sc), Theme.TEXT1, true));
        String sub = (group.artist == null ? "" : group.artist) + (group.difficulties.size() > 1 ? "   ·   chart: " + chart.label() : "");
        titles.add(Widgets.label(sub, (float) (16 * sc), Theme.TEXT2, false));
        head.add(titles, BorderLayout.CENTER);
        JPanel mid = new JPanel(); mid.setOpaque(false); mid.setLayout(new BoxLayout(mid, BoxLayout.Y_AXIS));
        boolean selectable = app.library.allowsDifficultySelect(chart.id());
        if (selectable) {
            mid.add(modsRow());
            mid.add(Box.createVerticalStrut(10));
            mid.add(practiceRow());
            mid.add(Box.createVerticalStrut(22));
            JPanel grid = new JPanel(new GridLayout(1, 4, 16, 0)); grid.setOpaque(false);
            boolean expertOpen = app.storage.isExpertUnlocked(chart.id());
            Color[] cols = {Theme.GREEN, Theme.CYAN, Theme.ORANGE, Theme.PINK};
            int i = 0;
            for (Difficulty d : Difficulty.all()) {
                boolean locked = d.id.equals("expert") && !expertOpen;
                grid.add(new Card(d.label + (locked ? "  (locked)" : ""), d.description, cols[i++], locked, sc, () -> start(d.id)));
            }
            grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, (int) (230 * sc)));
            
            mid.add(grid);
            JLabel hint = Widgets.label("Expert unlocks when you clear this song on Hard.", (float) (13 * sc), Theme.TEXT3, false);
            hint.setBorder(BorderFactory.createEmptyBorder(12, 4, 0, 0)); hint.setAlignmentX(LEFT_ALIGNMENT);
            mid.add(hint);
        } else {
            mid.add(practiceRow());
            mid.add(Box.createVerticalStrut(22));
            JPanel grid = new JPanel(new GridLayout(1, 1)); grid.setOpaque(false);
            grid.add(new Card("Play chart", "Hand-charted beatmap - plays exactly as the mapper authored it.", Theme.CYAN, false, sc, () -> start(Difficulty.DEFAULT_ID)));
            grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, (int) (230 * sc)));
            mid.add(grid);
        }
        JPanel top = new JPanel(); top.setOpaque(false); top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        head.setAlignmentX(LEFT_ALIGNMENT); mid.setAlignmentX(LEFT_ALIGNMENT);
        top.add(head); top.add(Box.createVerticalStrut(22)); top.add(mid);
        body.add(top, BorderLayout.NORTH);
        body.revalidate(); body.repaint();
    }

    private void start(String diffId) {
        app.play(new Application.PlayRequest(group, chart, diffId, mods.copy(), practice));
    }

    private JComponent modsRow() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0)) {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        row.setOpaque(false);
        row.add(Widgets.label("MODS", 13, Theme.TEXT3, true));
        Widgets.Pill hd = new Widgets.Pill("HD").size(15).accent(Theme.PURPLE), sd = new Widgets.Pill("SD").size(15).accent(Theme.DANGER),
                nf = new Widgets.Pill("NF").size(15).accent(Theme.GREEN);
        hd.setToolTipText("Hidden: notes fade out well before the judgment line.");
        sd.setToolTipText("Sudden Death: any miss instantly fails the song.");
        nf.setToolTipText("No Fail: health can never reach zero.");
        hd.setSelected(mods.hidden); sd.setSelected(mods.suddenDeath); nf.setSelected(mods.noFail);
        hd.onClick(() -> { mods.hidden = !mods.hidden; hd.setSelected(mods.hidden); });
        sd.onClick(() -> { mods.setSuddenDeath(!mods.suddenDeath); sd.setSelected(mods.suddenDeath); nf.setSelected(mods.noFail); });
        nf.onClick(() -> { mods.setNoFail(!mods.noFail); nf.setSelected(mods.noFail); sd.setSelected(mods.suddenDeath); });
        row.add(hd); row.add(sd); row.add(nf);
        row.add(Box.createHorizontalStrut(18));
        row.add(Widgets.label("SPEED", 13, Theme.TEXT3, true));
        java.util.List<Widgets.Pill> speeds = new java.util.ArrayList<>();
        for (int i = 0; i < Mods.SPEED_PRESETS.length; i++) {
            final double rate = Mods.SPEED_PRESETS[i];
            Widgets.Pill p = new Widgets.Pill(Mods.SPEED_LABELS[i]).size(15).accent(Theme.CYAN);
            p.setSelected(Math.abs(mods.speedRate - rate) < 1e-9);
            p.onClick(() -> { mods.setSpeedRate(rate); for (int k = 0; k < speeds.size(); k++) speeds.get(k).setSelected(Math.abs(Mods.SPEED_PRESETS[k] - mods.speedRate) < 1e-9); });
            speeds.add(p); row.add(p);
        }
        return row;
    }

    private JComponent practiceRow() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)) {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        row.setOpaque(false);
        row.add(new Widgets.Toggle("Practice Mode (loop with checkpoints)", practice, v -> practice = v));
        return row;
    }

    /** Big difficulty card. */
    private static final class Card extends JComponent {
        private final String name, desc; private final Color color; private final boolean locked; private final double sc;
        private boolean hover;
        Card(String name, String desc, Color color, boolean locked, double sc, Runnable r) {
            this.name = name; this.desc = desc; this.color = color; this.locked = locked; this.sc = sc;
            setCursor(Cursor.getPredefinedCursor(locked ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseClicked(MouseEvent e) { if (!locked) r.run(); }
            });
        }
        @Override public Dimension getPreferredSize() { return new Dimension(240, (int) (230 * sc)); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); Theme.aa(g);
            int w = getWidth(), h = getHeight();
            Shape s = Theme.round(2, 2, w - 4, h - 4, 18);
            Color c = locked ? Theme.TEXT4 : color;
            if (hover && !locked) Theme.glow(g, s, Theme.alpha(c, 0.7), 10, false);
            g.setColor(Theme.alpha(c, locked ? 0.04 : hover ? 0.22 : 0.12)); g.fill(s);
            g.setColor(Theme.alpha(c, hover && !locked ? 1 : 0.6)); g.setStroke(new BasicStroke(1.6f)); g.draw(s);
            g.setFont(Theme.display((float) (22 * sc))); g.setColor(locked ? Theme.TEXT3 : Theme.TEXT1);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(name, 20, 20 + fm.getAscent());
            g.setFont(Theme.bodyPlain((float) (15 * sc))); g.setColor(Theme.TEXT2);
            fm = g.getFontMetrics();
            int y = 20 + (int) (30 * sc) + fm.getAscent() + 8;
            for (String ln : ToastLayer.wrap(desc, fm, w - 40)) { g.drawString(ln, 20, y); y += fm.getHeight(); }
            g.dispose();
        }
    }
}
