package UI.screen;

import UI.AppFrame;
import UI.Theme;
import models.Settings;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JToggleButton;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

public class SettingsPanel extends JPanel {

    private static final int DEFAULT_MUSIC_VOL = 80;
    private static final int DEFAULT_SFX_VOL = 85;
    private static final int DEFAULT_NOTE_SPEED = 5;
    private static final int DEFAULT_DIFFICULTY_DISPLAY_INDEX = 0;
    private static final boolean DEFAULT_HIT_EFFECTS = true;
    private static final int DEFAULT_RESOLUTION_INDEX = 0;
    private static final boolean DEFAULT_FULLSCREEN = false;

    private final AppFrame appFrame;
    private final Settings settings;

    private JSlider musicVolumeSlider;
    private JLabel musicVolumeValueLabel;
    private JSlider sfxVolumeSlider;
    private JLabel sfxVolumeValueLabel;

    private JSlider noteSpeedSlider;
    private JLabel noteSpeedValueLabel;
    private JComboBox<String> difficultyDisplayCombo;
    private JToggleButton hitEffectsToggle;

    private JComboBox<String> resolutionCombo;
    private JToggleButton fullscreenToggle;

    public int getNoteSpeed() {
        return settings.getNoteSpeed();
    }

    public SettingsPanel(AppFrame appFrame, Settings settings) {
        this.appFrame = appFrame;
        this.settings = settings;
        setLayout(new BorderLayout(0, 14));
        setOpaque(false);
        setBorder(Theme.createPadding(24, 48, 24, 48));

        add(buildHeaderSection(), BorderLayout.NORTH);
        add(buildSectionsContainer(), BorderLayout.CENTER);
        add(buildFooterSection(), BorderLayout.SOUTH);
    }

    private JPanel buildHeaderSection() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);

        JPanel titleStack = new JPanel();
        titleStack.setLayout(new BoxLayout(titleStack, BoxLayout.Y_AXIS));
        titleStack.setOpaque(false);

        JLabel title = Theme.createTitleLabel("SETTINGS");
        JLabel subtitle = Theme.createSubtitleLabel("Customize your audio, gameplay, and display preferences");
        titleStack.add(title);
        titleStack.add(Box.createVerticalStrut(4));
        titleStack.add(subtitle);

        header.add(titleStack, BorderLayout.WEST);
        return header;
    }

    private JPanel buildSectionsContainer() {
        JPanel wrapper = new JPanel(new GridBagLayout());
        wrapper.setOpaque(false);

        JPanel sections = new JPanel();
        sections.setLayout(new BoxLayout(sections, BoxLayout.Y_AXIS));
        sections.setOpaque(false);

        sections.add(buildAudioSection());
        sections.add(Box.createVerticalStrut(12));
        sections.add(buildGameplaySection());
        sections.add(Box.createVerticalStrut(12));
        sections.add(buildDisplaySection());

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.NORTH;
        wrapper.add(sections, gbc);

        return wrapper;
    }

    private JPanel buildAudioSection() {
        JPanel card = createSectionCard("AUDIO SETTINGS");
        JPanel grid = createFormGrid();

        musicVolumeSlider = Theme.createStyledSlider(0, 100, settings.getMusicVolume());
        musicVolumeValueLabel = createValueLabel(settings.getMusicVolume() + "%");
        musicVolumeSlider.addChangeListener(new ChangeListener() {
            @Override
            public void stateChanged(ChangeEvent e) {
                musicVolumeValueLabel.setText(musicVolumeSlider.getValue() + "%");
                settings.setMusicVolume(musicVolumeSlider.getValue());
            }
        });

        sfxVolumeSlider = Theme.createStyledSlider(0, 100, settings.getSfxVolume());
        sfxVolumeValueLabel = createValueLabel(settings.getSfxVolume() + "%");
        sfxVolumeSlider.addChangeListener(new ChangeListener() {
            @Override
            public void stateChanged(ChangeEvent e) {
                sfxVolumeValueLabel.setText(sfxVolumeSlider.getValue() + "%");
                settings.setSfxVolume(sfxVolumeSlider.getValue());
            }
        });

        addSliderRow(grid, 0, "Music Volume", musicVolumeSlider, musicVolumeValueLabel);
        addSliderRow(grid, 1, "Sound Effects Volume", sfxVolumeSlider, sfxVolumeValueLabel);

        card.add(grid, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildGameplaySection() {
        JPanel card = createSectionCard("GAMEPLAY SETTINGS");
        JPanel grid = createFormGrid();

        noteSpeedSlider = Theme.createStyledSlider(1, 10, settings.getNoteSpeed());
        noteSpeedValueLabel = createValueLabel(settings.getNoteSpeed() + "x");
        noteSpeedSlider.addChangeListener(new ChangeListener() {
            @Override
            public void stateChanged(ChangeEvent e) {
                noteSpeedValueLabel.setText(noteSpeedSlider.getValue() + "x");
                settings.setNoteSpeed(noteSpeedSlider.getValue());
            }
        });

        difficultyDisplayCombo = Theme.createStyledComboBox(new String[]{
                "Standard Badges (Easy - Extreme)",
                "Compact Labels",
                "Numeric Star Rating"
        });
        difficultyDisplayCombo.setSelectedIndex(settings.getDifficultyDisplayIndex());

        hitEffectsToggle = Theme.createStyledToggle(settings.isHitEffects());
        difficultyDisplayCombo.addActionListener(e -> settings.setDifficultyDisplayIndex(
                difficultyDisplayCombo.getSelectedIndex()));
        hitEffectsToggle.addActionListener(e -> settings.setHitEffects(hitEffectsToggle.isSelected()));

        addSliderRow(grid, 0, "Note Speed", noteSpeedSlider, noteSpeedValueLabel);
        addControlRow(grid, 1, "Difficulty Display", difficultyDisplayCombo);
        addControlRow(grid, 2, "Show Hit Effects", hitEffectsToggle);

        card.add(grid, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildDisplaySection() {
        JPanel card = createSectionCard("DISPLAY SETTINGS");
        JPanel grid = createFormGrid();

        resolutionCombo = Theme.createStyledComboBox(new String[]{
                "1024 x 720 (Default)",
                "1280 x 800",
                "1366 x 768"
        });
        resolutionCombo.setSelectedIndex(settings.getResolutionIndex());
        resolutionCombo.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                applyCurrentDisplaySettings();
            }
        });

        fullscreenToggle = Theme.createStyledToggle(settings.isFullscreen());
        fullscreenToggle.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                applyCurrentDisplaySettings();
            }
        });

        addControlRow(grid, 0, "Window Resolution", resolutionCombo);
        addControlRow(grid, 1, "Fullscreen Mode", fullscreenToggle);

        card.add(grid, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildFooterSection() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);

        JButton backButton = Theme.createSecondaryButton("BACK");
        backButton.setPreferredSize(new Dimension(140, 42));
        backButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                appFrame.showMainMenu();
            }
        });

        JButton resetButton = Theme.createDangerButton("RESET");
        resetButton.setPreferredSize(new Dimension(140, 42));
        resetButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                resetToDefaults();
            }
        });

        JPanel leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        leftActions.setOpaque(false);
        leftActions.add(backButton);

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        rightActions.setOpaque(false);
        rightActions.add(resetButton);

        footer.add(leftActions, BorderLayout.WEST);
        footer.add(rightActions, BorderLayout.EAST);
        return footer;
    }

    private JPanel createSectionCard(String title) {
        JPanel card = Theme.createCardPanel();
        card.setLayout(new BorderLayout(0, 10));
        card.setBorder(Theme.createPadding(14, 20, 14, 20));

        JLabel sectionLabel = Theme.createSectionLabel(title);
        card.add(sectionLabel, BorderLayout.NORTH);
        return card;
    }

    private JPanel createFormGrid() {
        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false);
        return grid;
    }

    private JLabel createValueLabel(String text) {
        JLabel label = Theme.createBodyLabel(text);
        label.setFont(Theme.FONT_BODY_BOLD);
        label.setForeground(Theme.CYAN_ACCENT);
        label.setPreferredSize(new Dimension(56, 24));
        label.setHorizontalAlignment(JLabel.RIGHT);
        return label;
    }

    private void addSliderRow(JPanel grid, int row, String labelText, JSlider slider, JLabel valueLabel) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = row;
        gbc.insets = new Insets(4, 0, 4, 12);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0;
        gbc.weightx = 0.35;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        grid.add(Theme.createBodyLabel(labelText), gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.55;
        grid.add(slider, gbc);

        gbc.gridx = 2;
        gbc.weightx = 0.10;
        gbc.insets = new Insets(4, 0, 4, 0);
        grid.add(valueLabel, gbc);
    }

    private void addControlRow(JPanel grid, int row, String labelText, java.awt.Component control) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = row;
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0;
        gbc.weightx = 0.35;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        grid.add(Theme.createBodyLabel(labelText), gbc);

        gbc.gridx = 1;
        gbc.gridwidth = 2;
        gbc.weightx = 0.65;
        gbc.insets = new Insets(6, 0, 6, 0);
        gbc.fill = (control instanceof JToggleButton) ? GridBagConstraints.NONE : GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.EAST;
        grid.add(control, gbc);
    }

    private void applyCurrentDisplaySettings() {
        String selectedRes = (String) resolutionCombo.getSelectedItem();
        boolean fullscreen = fullscreenToggle.isSelected();
        settings.setResolutionIndex(resolutionCombo.getSelectedIndex());
        settings.setFullscreen(fullscreen);
        appFrame.applyDisplaySettings(selectedRes, fullscreen);
    }

    private void resetToDefaults() {
        musicVolumeSlider.setValue(DEFAULT_MUSIC_VOL);
        sfxVolumeSlider.setValue(DEFAULT_SFX_VOL);
        noteSpeedSlider.setValue(DEFAULT_NOTE_SPEED);
        difficultyDisplayCombo.setSelectedIndex(DEFAULT_DIFFICULTY_DISPLAY_INDEX);
        hitEffectsToggle.setSelected(DEFAULT_HIT_EFFECTS);
        resolutionCombo.setSelectedIndex(DEFAULT_RESOLUTION_INDEX);
        fullscreenToggle.setSelected(DEFAULT_FULLSCREEN);
        applyCurrentDisplaySettings();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Theme.paintRhythmBackground(g, getWidth(), getHeight());
    }
}
