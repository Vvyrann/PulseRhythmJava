package ui.screens;

import app.Application;
import input.InputManager;
import models.Settings;
import ui.Theme;
import ui.Widgets;

import javax.swing.*;
import java.awt.*;
import java.util.function.DoubleFunction;

/** Settings: Audio / Gameplay / Key Bindings / Accessibility tabs, key remapping, auto calibration. */
public final class SettingsScreen extends JPanel implements Screen {
    private final Application app;
    private final Settings s;
    private final JPanel tabBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    private final JPanel content = new JPanel(new CardLayout());
    private final String[] tabNames = {"Audio", "Gameplay", "Key Bindings", "Accessibility"};
    private final Widgets.Pill[] pills = new Widgets.Pill[4];
    private Runnable back = () -> {};
    private int tab;
    private final Widgets.NeonButton[] keyButtons = new Widgets.NeonButton[4];
    private final JLabel offsetReadout = new JLabel();
    private Widgets.NeonSlider offsetSlider;

    public SettingsScreen(Application app) {
        this.app = app;
        this.s = app.settings;
        setOpaque(false);
        setLayout(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(24, 40, 24, 40));

        JPanel head = new JPanel(new BorderLayout()); head.setOpaque(false);
        Widgets.NeonButton backBtn = new Widgets.NeonButton("← Back", false).onClick(this::goBack);
        head.add(Widgets.row(0, backBtn), BorderLayout.WEST);
        JLabel title = Widgets.label("SETTINGS", 26, Theme.TEXT1, true);
        head.add(title, BorderLayout.CENTER);
        title.setHorizontalAlignment(SwingConstants.CENTER);
        head.add(Box.createRigidArea(new Dimension(backBtn.getPreferredSize().width, 1)), BorderLayout.EAST);

        tabBar.setOpaque(false);
        for (int i = 0; i < tabNames.length; i++) {
            final int idx = i;
            pills[i] = new Widgets.Pill(tabNames[i]).size(15).onClick(() -> selectTab(idx));
            tabBar.add(pills[i]);
        }
        JPanel north = new JPanel(new BorderLayout(0, 14)); north.setOpaque(false);
        north.add(head, BorderLayout.NORTH);
        north.add(tabBar, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        content.setOpaque(false);
        Widgets.Glass card = new Widgets.Glass(new BorderLayout(), 20);
        card.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        card.add(content);
        add(card, BorderLayout.CENTER);
    }

    public void setBack(Runnable r) { back = r; }

    private void goBack() { app.input.cancelRemap(); app.calibration.cancel(); back.run(); }

    /** Escape routing: cancel a pending key remap first, else leave the screen. */
    public void escape() {
        if (app.input.isRemapping()) { app.input.cancelRemap(); return; }
        goBack();
    }

    @Override public void onShow() {
        build();
        selectTab(tab);
    }

    @Override public void onHide() { app.input.cancelRemap(); }

    private void selectTab(int i) {
        tab = i;
        for (int k = 0; k < pills.length; k++) pills[k].setSelected(k == i);
        ((CardLayout) content.getLayout()).show(content, tabNames[i]);
        app.input.cancelRemap();
    }

    private void build() {
        content.removeAll();
        content.add(wrapScroll(audioTab()), tabNames[0]);
        content.add(wrapScroll(gameplayTab()), tabNames[1]);
        content.add(wrapScroll(keysTab()), tabNames[2]);
        content.add(wrapScroll(accessibilityTab()), tabNames[3]);
        content.revalidate();
    }

    private static JComponent wrapScroll(JPanel p) {
        JPanel holder = new JPanel(new BorderLayout()); holder.setOpaque(false);
        holder.add(p, BorderLayout.NORTH);
        return Widgets.scroll(holder);
    }

    private JPanel form() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(18, 24, 18, 24));
        return p;
    }

    private int rowIdx;
    private void addRow(JPanel p, String label, String hint, JComponent control) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = rowIdx++; c.insets = new Insets(8, 0, 8, 16); c.anchor = GridBagConstraints.WEST;
        JPanel l = new JPanel(); l.setOpaque(false); l.setLayout(new BoxLayout(l, BoxLayout.Y_AXIS));
        l.add(Widgets.label(label, (float) (17 * app.scale()), Theme.TEXT1, false));
        if (hint != null) l.add(Widgets.label("<html><body style='width:300px'>" + hint + "</body></html>", 13, Theme.TEXT3, false));
        c.gridx = 0; c.weightx = 0; c.ipadx = 0;
        l.setPreferredSize(new Dimension(360, l.getPreferredSize().height));
        p.add(l, c);
        c.gridx = 1; c.weightx = 1; c.fill = GridBagConstraints.NONE; c.anchor = GridBagConstraints.WEST; c.insets = new Insets(8, 0, 8, 0);
        p.add(control, c);
    }

    private JComponent slider(double min, double max, double step, double val, java.util.function.DoubleConsumer set, DoubleFunction<String> fmt) {
        JPanel p = new JPanel(new BorderLayout(14, 0)); p.setOpaque(false);
        JLabel readout = Widgets.label(fmt.apply(val), 16, Theme.CYAN, false);
        readout.setPreferredSize(new Dimension(90, 24));
        Widgets.NeonSlider sl = new Widgets.NeonSlider(min, max, step, val, v -> { set.accept(v); readout.setText(fmt.apply(v)); });
        p.add(sl, BorderLayout.CENTER); p.add(readout, BorderLayout.EAST);
        p.setPreferredSize(new Dimension(520, 32));
        return p;
    }

    private JPanel audioTab() {
        rowIdx = 0;
        JPanel p = form();
        addRow(p, "Master Volume", null, slider(0, 1, 0.01, s.masterVolume, v -> { s.setMasterVolume(v); app.audio.applyVolumes(); }, v -> Math.round(v * 100) + "%"));
        addRow(p, "Music Volume", null, slider(0, 1, 0.01, s.musicVolume, v -> { s.setMusicVolume(v); app.audio.applyVolumes(); }, v -> Math.round(v * 100) + "%"));
        addRow(p, "SFX Volume", "Hit sounds, menu clicks and countdown beeps.", slider(0, 1, 0.01, s.sfxVolume, v -> { s.setSfxVolume(v); app.audio.applyVolumes(); app.audio.playMenuSfx(); }, v -> Math.round(v * 100) + "%"));
        JLabel st = Widgets.label("<html><body style='width:520px'>" + app.audio.status() + "</body></html>", 13, Theme.TEXT3, false);
        addRow(p, "Output", null, st);
        return p;
    }

    private JPanel gameplayTab() {
        rowIdx = 0;
        JPanel p = form();
        addRow(p, "Note Speed", "How fast notes travel down the highway. Does not change timing.",
                slider(Settings.MIN_NOTE_SPEED, Settings.MAX_NOTE_SPEED, Settings.NOTE_SPEED_STEP, s.noteSpeed, s::setNoteSpeed, v -> String.format("%.1fx", v)));
        offsetSlider = null;
        JPanel off = new JPanel(new BorderLayout(14, 0)); off.setOpaque(false);
        offsetReadout.setFont(Theme.body(16)); offsetReadout.setForeground(Theme.CYAN);
        offsetReadout.setText(offsetText(s.hitOffsetMs)); offsetReadout.setPreferredSize(new Dimension(90, 24));
        offsetSlider = new Widgets.NeonSlider(-150, 150, 1, s.hitOffsetMs, v -> { s.setHitOffsetMs((int) v); offsetReadout.setText(offsetText((int) v)); });
        off.add(offsetSlider, BorderLayout.CENTER); off.add(offsetReadout, BorderLayout.EAST);
        off.setPreferredSize(new Dimension(520, 32));
        addRow(p, "Hit Offset", "Positive = judged later. Raise it if you tend to hit late (wireless headphones).", off);
        addRow(p, "Display", "Fullscreen hides the title bar and taskbar. You can also press F11 at any time.",
                new Widgets.Toggle("Fullscreen", app.isFullscreen(), v -> { if (v != app.isFullscreen()) app.setFullscreen(v); }));
        Widgets.NeonButton cal = new Widgets.NeonButton("Calibrate Offset", true).size(15).onClick(() -> app.startCalibration());
        JPanel wrap = Widgets.row(0, cal);
        addRow(p, "Auto Calibration", "Tap along to a metronome; your offset is measured on the audio clock.", wrap);
        return p;
    }

    private static String offsetText(int ms) { return (ms > 0 ? "+" : "") + ms + " ms"; }

    /** Called by Application after calibration finished so the slider shows the new value. */
    public void refreshOffset() {
        if (offsetSlider != null) { offsetSlider.setValue(s.hitOffsetMs, false); offsetReadout.setText(offsetText(s.hitOffsetMs)); }
    }

    private JPanel keysTab() {
        rowIdx = 0;
        JPanel p = form();
        for (int i = 0; i < 4; i++) {
            final int lane = i;
            Widgets.NeonButton b = new Widgets.NeonButton(InputManager.keyLabel(s.keys[i]), false).size(16);
            b.setPreferredSize(new Dimension(150, 40));
            keyButtons[i] = b;
            b.onClick(() -> {
                for (int k = 0; k < 4; k++) keyButtons[k].setText(InputManager.keyLabel(s.keys[k]));
                b.setText("Press a key…");
                app.input.beginRemap(lane, code -> SwingUtilities.invokeLater(() -> {
                    for (int k = 0; k < 4; k++) keyButtons[k].setText(InputManager.keyLabel(s.keys[k]));
                    if (code >= 0) app.toast("Lane " + (lane + 1) + " bound to " + InputManager.keyLabel(code), ToastLayer.Kind.SUCCESS);
                }));
            });
            addRow(p, "Lane " + (i + 1), null, Widgets.row(0, b));
        }
        Widgets.NeonButton reset = new Widgets.NeonButton("Reset to D F J K", false).size(15).onClick(() -> {
            s.resetKeys();
            for (int k = 0; k < 4; k++) keyButtons[k].setText(InputManager.keyLabel(s.keys[k]));
        });
        addRow(p, "Defaults", "Click a lane, then press the new key. Keys already used by another lane are swapped. Esc cancels.", Widgets.row(0, reset));
        return p;
    }

    private JPanel accessibilityTab() {
        rowIdx = 0;
        JPanel p = form();
        addRow(p, "Colorblind Mode", "Okabe-Ito palette for lanes and judgements.", new Widgets.Toggle("Enabled", s.colorblindMode, s::setColorblindMode));
        addRow(p, "Large UI", "Bigger text in menus and the HUD.", new Widgets.Toggle("Enabled", s.largeUI, v -> { s.setLargeUI(v); SwingUtilities.invokeLater(this::onShow); }));
        addRow(p, "Reduced Motion", "Freezes background animation and disables flashes and shake.", new Widgets.Toggle("Enabled", s.reducedMotion, s::setReducedMotion));
        addRow(p, "Screen Shake", "Shake the screen on a combo break.", new Widgets.Toggle("Enabled", s.screenShake, s::setScreenShake));
        return p;
    }
}
