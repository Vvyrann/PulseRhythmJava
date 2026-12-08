package ui.screens;

import app.Application;
import game.Achievements;
import models.PlayerStats;
import models.SongGroup;
import ui.LibraryView;
import ui.Theme;
import ui.Widgets;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.text.NumberFormat;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/** Song selection: search, filter pills, sort, cards with covers/density/best score, hover preview, jukebox. */
public final class SongSelectScreen extends JPanel implements Screen {
    private final Application app;
    private final Widgets.Field search = new Widgets.Field("Search title, artist, mapper…");
    private final JPanel list = new JPanel();
    private final JLabel countLabel = new JLabel();
    private final Map<LibraryView.Filter, Widgets.Pill> filterPills = new EnumMap<>(LibraryView.Filter.class);
    private final Widgets.NeonButton sortBtn;
    private final Jukebox jukebox = new Jukebox();
    private final javax.swing.Timer searchDebounce;
    private final javax.swing.Timer hoverTimer;
    private SongGroup hoverTarget;

    private LibraryView.Filter filter = LibraryView.Filter.ALL;
    private LibraryView.Sort sort = LibraryView.Sort.TITLE;
    private List<SongGroup> all = List.of(), visible = List.of();
    private String selectedId;

    private final Map<String, BufferedImage> covers = new ConcurrentHashMap<>();
    private final Set<String> coverLoading = ConcurrentHashMap.newKeySet();
    private final Map<String, double[]> densities = new ConcurrentHashMap<>();
    private final Set<String> densityLoading = ConcurrentHashMap.newKeySet();

    public SongSelectScreen(Application app) {
        this.app = app;
        setOpaque(false);
        setLayout(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(22, 40, 18, 40));

        // header: back, title, import buttons
        JPanel head = new JPanel(new BorderLayout(16, 0)); head.setOpaque(false);
        head.add(Widgets.row(0, new Widgets.NeonButton("← Back", false).onClick(() -> app.show(Application.TITLE))), BorderLayout.WEST);
        head.add(Widgets.label("SELECT TRACK", 26, Theme.TEXT1, true), BorderLayout.CENTER);
        JPanel imports = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0)); imports.setOpaque(false);
        imports.add(new Widgets.NeonButton("Import Song", false).accent(Theme.PINK).onClick(app::chooseImportSong));
        imports.add(new Widgets.NeonButton("Import Beatmap", false).accent(Theme.PURPLE).onClick(app::chooseImportBeatmap));
        head.add(imports, BorderLayout.EAST);

        // search + filters + sort
        search.setPreferredSize(new Dimension(280, 38));
        searchDebounce = new javax.swing.Timer(180, e -> rebuild());
        searchDebounce.setRepeats(false);
        search.getDocument().addDocumentListener(new DocumentListener() {
            void ch() { searchDebounce.restart(); }
            public void insertUpdate(DocumentEvent e) { ch(); }
            public void removeUpdate(DocumentEvent e) { ch(); }
            public void changedUpdate(DocumentEvent e) { ch(); }
        });
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0)); tools.setOpaque(false);
        tools.add(search);
        for (LibraryView.Filter f : LibraryView.Filter.values()) {
            Widgets.Pill p = new Widgets.Pill(f.label).size(14);
            p.onClick(() -> { filter = f; syncPills(); rebuild(); });
            filterPills.put(f, p); tools.add(p);
        }
        sortBtn = new Widgets.NeonButton("Sort: " + sort.label, false).size(14).onClick(this::sortMenu);
        tools.add(sortBtn);
        countLabel.setFont(Theme.bodyPlain(14)); countLabel.setForeground(Theme.TEXT3);
        tools.add(countLabel);
        JPanel north = new JPanel(new BorderLayout(0, 12)); north.setOpaque(false);
        north.add(head, BorderLayout.NORTH); north.add(tools, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        JPanel holder = new JPanel(new BorderLayout()) {
            @Override public Dimension getPreferredSize() { return super.getPreferredSize(); }
        };
        holder.setOpaque(false);
        holder.add(list, BorderLayout.NORTH);
        add(Widgets.scroll(holder), BorderLayout.CENTER);
        add(jukebox, BorderLayout.SOUTH);

        hoverTimer = new javax.swing.Timer(500, e -> { if (hoverTarget != null) startPreview(hoverTarget); });
        hoverTimer.setRepeats(false);
        syncPills();

        app.audio.onPreviewEnded = () -> SwingUtilities.invokeLater(() -> { if (app.isCurrent(Application.SONGS)) jukebox.step(1); });
        new javax.swing.Timer(250, e -> { if (isShowing()) jukebox.repaint(); }).start();
    }

    private void syncPills() { filterPills.forEach((f, p) -> p.setSelected(f == filter)); }

    private void sortMenu() {
        JPopupMenu m = new JPopupMenu();
        for (LibraryView.Sort s : LibraryView.Sort.values()) {
            JMenuItem it = new JMenuItem(s.label);
            it.setFont(Theme.body(14));
            it.addActionListener(e -> { sort = s; sortBtn.setText("Sort: " + s.label); rebuild(); });
            m.add(it);
        }
        m.show(sortBtn, 0, sortBtn.getHeight());
    }

    // ------------------------------------------------------------------ lifecycle
    @Override public void onShow() { refresh(); jukebox.repaint(); }

    @Override public void onHide() { hoverTimer.stop(); }

    /** Reloads the library from disk and rebuilds the list (after imports/removals). */
    public void refresh() {
        all = app.library.getGroups();
        rebuild();
    }

    public void select(String groupId) {
        selectedId = groupId;
        rebuild();
        for (Component c : list.getComponents()) {
            if (c instanceof Card card && card.g.id.equals(groupId)) {
                list.scrollRectToVisible(card.getBounds());
            }
        }
    }

    private void rebuild() {
        visible = LibraryView.apply(all, search.getText(), filter, sort, app.storage);
        list.removeAll();
        if (visible.isEmpty()) {
            JLabel l = Widgets.label(all.isEmpty() ? "No songs yet - use \"Import Song\" or \"Import Beatmap\" to add some."
                    : "No songs match your search and filters.", 17, Theme.TEXT3, false);
            l.setBorder(BorderFactory.createEmptyBorder(40, 8, 0, 0));
            list.add(l);
        }
        for (SongGroup g : visible) {
            Card c = new Card(g);
            c.setAlignmentX(LEFT_ALIGNMENT);
            list.add(c);
            list.add(Box.createVerticalStrut(10));
        }
        countLabel.setText("  " + visible.size() + (visible.size() == 1 ? " song" : " songs"));
        list.revalidate(); list.repaint();
    }

    // ------------------------------------------------------------------ previews
    private void startPreview(SongGroup g) {
        app.previewSong(g);
        jukebox.repaint(); list.repaint();
    }

    private static String mmss(double sec) {
        int s = (int) Math.round(sec);
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    // ------------------------------------------------------------------ cover/density caches
    private BufferedImage cover(SongGroup g) {
        BufferedImage img = covers.get(g.id);
        if (img != null) return img;
        if (coverLoading.add(g.id)) app.background(() -> {
            BufferedImage loaded = null;
            try {
                if (g.coverPath != null && Files.exists(g.coverPath)) loaded = ImageIO.read(g.coverPath.toFile());
                else if (g.coverResource != null) {
                    try (InputStream in = SongSelectScreen.class.getResourceAsStream(g.coverResource)) { if (in != null) loaded = ImageIO.read(in); }
                }
            } catch (Exception ignored) { /* falls back to the generated tile */ }
            BufferedImage fin = loaded == null ? placeholder(g) : thumb(loaded, 168);
            covers.put(g.id, fin);
            SwingUtilities.invokeLater(list::repaint);
        });
        return null;
    }

    private static BufferedImage thumb(BufferedImage src, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        double s = Math.max(size / (double) src.getWidth(), size / (double) src.getHeight());
        int w = (int) Math.round(src.getWidth() * s), h = (int) Math.round(src.getHeight() * s);
        g.drawImage(src, (size - w) / 2, (size - h) / 2, w, h, null);
        g.dispose();
        return out;
    }

    private static BufferedImage placeholder(SongGroup g) {
        int size = 168;
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gg = out.createGraphics(); Theme.aa(gg);
        int h = Math.abs((g.title == null ? "" : g.title).hashCode());
        Color a = Color.getHSBColor((h % 360) / 360f, 0.55f, 0.85f), b = Color.getHSBColor(((h + 90) % 360) / 360f, 0.7f, 0.45f);
        gg.setPaint(new GradientPaint(0, 0, a, size, size, b)); gg.fillRect(0, 0, size, size);
        gg.setFont(Theme.display(80)); gg.setColor(new Color(255, 255, 255, 190));
        String ch = g.title == null || g.title.isEmpty() ? "♪" : g.title.substring(0, 1).toUpperCase();
        FontMetrics fm = gg.getFontMetrics();
        gg.drawString(ch, (size - fm.stringWidth(ch)) / 2, (size - fm.getHeight()) / 2 + fm.getAscent());
        gg.dispose();
        return out;
    }

    private double[] density(SongGroup g) {
        double[] d = densities.get(g.id);
        if (d != null) return d;
        if (densityLoading.add(g.id)) app.background(() -> {
            double[] v = null;
            try { v = app.library.getNoteDensity(g, 36); } catch (Exception ignored) { /* cosmetic */ }
            densities.put(g.id, v == null ? new double[0] : v);
            SwingUtilities.invokeLater(list::repaint);
        });
        return null;
    }

    // ------------------------------------------------------------------ actions
    private void toggleFavorite(SongGroup g) {
        boolean now = app.storage.toggleFavorite(g.id);
        Achievements.Context ctx = new Achievements.Context();
        ctx.isFavorited = now;
        for (Achievements.Achievement a : Achievements.evaluate("favorite_toggled", ctx, app.storage)) app.toastAchievement(a);
        if (filter == LibraryView.Filter.FAVORITES) rebuild(); else list.repaint();
    }

    private void removeSong(SongGroup g) {
        int r = app.modal(() -> JOptionPane.showConfirmDialog(app.frame(), "Remove \"" + g.title + "\" from your library?\nThe copy in PULSE's data folder is deleted; your original files are never touched.",
                "Remove song", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE));
        if (r != JOptionPane.OK_OPTION) return;
        try {
            if (g.id.equals(app.previewingId())) app.stopPreview();
            app.library.removeImportedSong(g.id);
            for (SongGroup.Diff d : g.difficulties) app.storage.forgetSong(d.id());
            if (app.storage.isFavorite(g.id)) app.storage.toggleFavorite(g.id);
            app.toast("Removed \"" + g.title + "\"", ToastLayer.Kind.INFO);
        } catch (Exception ex) {
            app.toast("Could not remove the song: " + ex.getMessage(), ToastLayer.Kind.ERROR);
        }
        refresh();
    }

    private void choose(SongGroup g, SongGroup.Diff chart) {
        selectedId = g.id;
        app.openDifficulty(g, chart);
    }

    // ------------------------------------------------------------------ card
    private final class Card extends JComponent {
        final SongGroup g;
        private boolean hover;
        private Rectangle heart = new Rectangle(), trash = new Rectangle();
        private final List<Rectangle> chipRects = new ArrayList<>();

        Card(SongGroup g) {
            this.g = g;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; hoverTarget = g; hoverTimer.restart(); repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; if (hoverTarget == g) hoverTimer.stop(); repaint(); }
                @Override public void mouseClicked(MouseEvent e) {
                    Point p = e.getPoint();
                    if (heart.contains(p)) { toggleFavorite(g); return; }
                    if (g.imported && trash.contains(p)) { removeSong(g); return; }
                    for (int i = 0; i < chipRects.size(); i++) if (chipRects.get(i).contains(p)) { choose(g, g.difficulties.get(i)); return; }
                    if (g.difficulties.isEmpty()) return;
                    if (e.getClickCount() >= 2 || g.difficulties.size() == 1) choose(g, g.difficulties.get(0));
                    else { selectedId = g.id; startPreview(g); list.repaint(); }
                }
            };
            addMouseListener(m);
        }

        @Override public Dimension getPreferredSize() { return new Dimension(800, (int) (112 * app.scale())); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.aa(g);
            double sc = app.scale();
            int w = getWidth(), h = getHeight();
            boolean playing = this.g.id.equals(app.previewingId());
            boolean selected = this.g.id.equals(selectedId);
            Shape s = Theme.round(1, 1, w - 2, h - 2, 16);
            if (playing) Theme.glow(g, s, Theme.alpha(Theme.CYAN, 0.45), 8, false);
            g.setColor(hover ? Theme.SURFACE3 : Theme.SURFACE2); g.fill(s);
            g.setColor(playing ? Theme.CYAN : selected ? Theme.PURPLE : hover ? Theme.BORDER3 : Theme.BORDER2);
            g.setStroke(new BasicStroke(playing || selected ? 1.8f : 1.1f)); g.draw(s);

            int pad = 12, cs = h - pad * 2;
            BufferedImage img = cover(this.g);
            Shape clip = Theme.round(pad, pad, cs, cs, 12);
            if (img != null) {
                Shape old = g.getClip(); g.setClip(clip);
                g.drawImage(img, pad, pad, cs, cs, null);
                g.setClip(old);
            } else { g.setColor(Theme.SURFACE3); g.fill(clip); }
            g.setColor(Theme.BORDER2); g.draw(clip);

            int tx = pad * 2 + cs;
            g.setFont(Theme.display((float) (19 * sc))); g.setColor(Theme.TEXT1);
            FontMetrics fm = g.getFontMetrics();
            int rightReserve = (int) (210 * sc);
            String title = clip(this.g.title, fm, w - tx - rightReserve - 20);
            g.drawString(title, tx, pad + fm.getAscent());
            if (playing) {
                g.setFont(Theme.body((float) (12 * sc))); g.setColor(Theme.CYAN);
                g.drawString("♪ PREVIEW", tx + fm.stringWidth(title) + 12, pad + fm.getAscent());
            }
            g.setFont(Theme.body((float) (15 * sc))); g.setColor(Theme.TEXT2);
            fm = g.getFontMetrics();
            String sub = (this.g.artist == null ? "" : this.g.artist) + (this.g.creator != null && !this.g.creator.isBlank() ? "  ·  mapped by " + this.g.creator : "");
            int y2 = pad + (int) (24 * sc) + fm.getAscent();
            g.drawString(clip(sub, fm, w - tx - rightReserve - 20), tx, y2);

            // tags
            int x = tx, ty = y2 + (int) (10 * sc);
            x += tag(g, x, ty, Math.round(LibraryView.groupBpm(this.g)) + " BPM", Theme.TEXT2, sc) + 6;
            x += tag(g, x, ty, mmss(this.g.length()), Theme.TEXT2, sc) + 6;
            x += tag(g, x, ty, this.g.imported ? "IMPORTED" : "BUILT-IN", this.g.imported ? Theme.PINK : Theme.CYAN, sc) + 6;
            if (this.g.imported && !app.library.allowsDifficultySelect(this.g.difficulties.isEmpty() ? "" : this.g.difficulties.get(0).id()))
                x += tag(g, x, ty, "HAND-CHARTED", Theme.GOLD, sc) + 6;

            // chips for charts
            chipRects.clear();
            if (this.g.difficulties.size() > 1) {
                int cx = tx;
                int cy = h - pad - (int) (24 * sc);
                g.setFont(Theme.body((float) (13 * sc)));
                fm = g.getFontMetrics();
                for (SongGroup.Diff d : this.g.difficulties) {
                    int cw = fm.stringWidth(d.label()) + 20;
                    Rectangle r = new Rectangle(cx, cy, cw, (int) (22 * sc));
                    if (cx + cw > w - rightReserve) { chipRects.add(new Rectangle()); continue; }
                    Shape chip = Theme.round(r.x, r.y, r.width, r.height, r.height);
                    g.setColor(Theme.alpha(Theme.CYAN, 0.12)); g.fill(chip);
                    g.setColor(Theme.alpha(Theme.CYAN, 0.7)); g.setStroke(new BasicStroke(1f)); g.draw(chip);
                    g.setColor(Theme.TEXT1);
                    g.drawString(d.label(), r.x + 10, r.y + (r.height - fm.getHeight()) / 2 + fm.getAscent());
                    chipRects.add(r); cx += cw + 6;
                }
            } else {
                double[] dens = density(this.g);
                if (dens != null && dens.length > 0) {
                    int dw = Math.min(w - tx - rightReserve, (int) (360 * sc)), dh = (int) (22 * sc), dy = h - pad - dh;
                    double max = 0; for (double v : dens) max = Math.max(max, v);
                    double bw = dw / (double) dens.length;
                    for (int i = 0; i < dens.length; i++) {
                        double f = max <= 0 ? 0 : dens[i] / max, bh = Math.max(2, f * dh);
                        g.setColor(Theme.alpha(Theme.shade(Theme.CYAN, 0), 0.25 + 0.6 * f));
                        g.fill(new java.awt.geom.Rectangle2D.Double(tx + i * bw, dy + dh - bh, Math.max(1, bw - 2), bh));
                    }
                }
            }

            // right side: best score, favorite, remove
            PlayerStats.SongRecord rec = LibraryView.bestRecord(this.g, app.storage);
            int rx = w - pad - 6;
            int hs = (int) (26 * sc);
            heart = new Rectangle(rx - hs, pad, hs, hs);
            drawHeart(g, heart, app.storage.isFavorite(this.g.id));
            trash = new Rectangle();
            if (this.g.imported) {
                trash = new Rectangle(heart.x - hs - 6, pad, hs, hs);
                drawTrash(g, trash);
            }
            g.setFont(Theme.body((float) (13 * sc)));
            fm = g.getFontMetrics();
            if (rec != null) {
                g.setFont(Theme.display((float) (18 * sc)));
                fm = g.getFontMetrics();
                String sc2 = NumberFormat.getIntegerInstance().format(Math.round(rec.bestScore));
                g.setColor(Theme.GOLD);
                g.drawString(sc2, rx - fm.stringWidth(sc2), h - pad - (int) (22 * sc) + fm.getAscent() - 2);
                g.setFont(Theme.body((float) (13 * sc))); fm = g.getFontMetrics();
                String det = String.format("%.1f%%  ·  x%d%s", rec.bestAccuracy, rec.highCombo, rec.cleared ? "  ·  CLEARED" : "");
                g.setColor(Theme.TEXT3);
                g.drawString(det, rx - fm.stringWidth(det), h - pad - 2);
            } else {
                String t = "NOT PLAYED";
                g.setColor(Theme.TEXT4);
                g.drawString(t, rx - fm.stringWidth(t), h - pad - 2);
            }
            g.dispose();
        }

        private int tag(Graphics2D g, int x, int y, String text, Color c, double sc) {
            g.setFont(Theme.body((float) (12 * sc)));
            FontMetrics fm = g.getFontMetrics();
            int w = fm.stringWidth(text) + 16, h = (int) (20 * sc);
            Shape s = Theme.round(x, y, w, h, h);
            g.setColor(Theme.alpha(c, 0.12)); g.fill(s);
            g.setColor(Theme.alpha(c, 0.55)); g.setStroke(new BasicStroke(1f)); g.draw(s);
            g.setColor(c);
            g.drawString(text, x + 8, y + (h - fm.getHeight()) / 2 + fm.getAscent());
            return w;
        }

        private String clip(String t, FontMetrics fm, int width) {
            if (t == null) return "";
            if (fm.stringWidth(t) <= width) return t;
            while (t.length() > 1 && fm.stringWidth(t + "…") > width) t = t.substring(0, t.length() - 1);
            return t + "…";
        }
    }

    private static void drawHeart(Graphics2D g, Rectangle r, boolean on) {
        double cx = r.getCenterX(), cy = r.getCenterY(), s = r.width * 0.42;
        java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
        p.moveTo(cx, cy + s * 0.9);
        p.curveTo(cx - s * 1.5, cy - s * 0.1, cx - s * 0.7, cy - s * 1.1, cx, cy - s * 0.3);
        p.curveTo(cx + s * 0.7, cy - s * 1.1, cx + s * 1.5, cy - s * 0.1, cx, cy + s * 0.9);
        if (on) { Theme.glow(g, p, Theme.alpha(Theme.PINK, 0.7), 5, false); g.setColor(Theme.PINK); g.fill(p); }
        else { g.setColor(Theme.TEXT3); g.setStroke(new BasicStroke(1.6f)); g.draw(p); }
    }

    private static void drawTrash(Graphics2D g, Rectangle r) {
        double cx = r.getCenterX(), cy = r.getCenterY();
        g.setColor(Theme.TEXT3); g.setStroke(new BasicStroke(1.6f));
        g.draw(new java.awt.geom.Rectangle2D.Double(cx - 5, cy - 3, 10, 10));
        g.draw(new java.awt.geom.Line2D.Double(cx - 7, cy - 5, cx + 7, cy - 5));
        g.draw(new java.awt.geom.Line2D.Double(cx - 2, cy - 7, cx + 2, cy - 7));
    }

    // ------------------------------------------------------------------ jukebox
    private final class Jukebox extends Widgets.Glass {
        private final Widgets.NeonButton prev = new Widgets.NeonButton("◀", false).size(14),
                play = new Widgets.NeonButton("▶", true).size(14), next = new Widgets.NeonButton("▶", false).size(14);
        private final JLabel now = new JLabel();

        Jukebox() {
            super(new BorderLayout(12, 0), 16);
            tint(Theme.alpha(Theme.PANEL, 0.9), Theme.BORDER2);
            setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
            prev.setText("Prev"); next.setText("Next"); play.setText("Play");
            prev.onClick(() -> step(-1)); next.onClick(() -> step(1));
            play.onClick(this::toggle);
            JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0)); btns.setOpaque(false);
            btns.add(prev); btns.add(play); btns.add(next);
            add(btns, BorderLayout.WEST);
            now.setFont(Theme.body(15)); now.setForeground(Theme.TEXT2);
            add(now, BorderLayout.CENTER);
        }

        void toggle() {
            if (app.audio.isPreviewPlaying()) app.audio.pausePreview();
            else if (app.audio.isPreviewPaused()) app.audio.resumePreview();
            else {
                SongGroup g = currentGroup();
                if (g == null && !visible.isEmpty()) g = visible.get(0);
                if (g != null) startPreview(g);
            }
            repaint(); list.repaint();
        }

        SongGroup currentGroup() {
            String id = app.previewingId() != null ? app.previewingId() : selectedId;
            for (SongGroup g : visible) if (g.id.equals(id)) return g;
            return null;
        }

        void step(int dir) {
            if (visible.isEmpty()) return;
            SongGroup cur = currentGroup();
            int idx = cur == null ? (dir > 0 ? -1 : 0) : visible.indexOf(cur);
            int n = (idx + dir + visible.size()) % visible.size();
            SongGroup g = visible.get(n);
            selectedId = g.id;
            startPreview(g);
            select(g.id);
        }

        @Override protected void paintComponent(Graphics g) {
            SongGroup cur = app.previewingId() == null ? null : currentGroup();
            if (cur != null) {
                String st = app.audio.isPreviewPaused() ? "Paused" : "Now playing";
                now.setText(st + ":  " + cur.title + (cur.artist == null || cur.artist.isBlank() ? "" : "  -  " + cur.artist)
                        + "   [" + mmss(app.audio.previewPosition()) + "]");
            } else now.setText("Jukebox - hover a song for a preview, or press Play");
            play.setText(app.audio.isPreviewPlaying() ? "Pause" : "Play");
            super.paintComponent(g);
        }
    }
}
