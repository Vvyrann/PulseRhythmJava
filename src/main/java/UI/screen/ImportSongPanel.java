package UI.screen;

import UI.AppFrame;
import UI.Theme;
import models.Song;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;

public class ImportSongPanel extends JPanel {

    private final AppFrame appFrame;

    private JTextField audioPathField;
    private JTextField titleField;
    private JTextField artistField;
    private JTextField durationField;
    private JTextField bpmField;
    private JComboBox<String> difficultyRangeCombo;
    private JComboBox<String> colorThemeCombo;
    private JLabel statusLabel;

    public ImportSongPanel(AppFrame appFrame) {
        this.appFrame = appFrame;
        setLayout(new BorderLayout(0, 16));
        setOpaque(false);
        setBorder(Theme.createPadding(24, 48, 24, 48));

        add(buildHeaderSection(), BorderLayout.NORTH);
        add(buildFormContainer(), BorderLayout.CENTER);
        add(buildFooterSection(), BorderLayout.SOUTH);
    }

    private JPanel buildHeaderSection() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);

        JPanel titleStack = new JPanel();
        titleStack.setLayout(new BoxLayout(titleStack, BoxLayout.Y_AXIS));
        titleStack.setOpaque(false);

        titleStack.add(Theme.createTitleLabel("IMPORT SONG"));
        titleStack.add(Box.createVerticalStrut(4));
        titleStack.add(Theme.createSubtitleLabel("Add a custom audio file and track details to your library"));

        header.add(titleStack, BorderLayout.WEST);
        return header;
    }

    private JPanel buildFormContainer() {
        JPanel wrapper = new JPanel(new GridBagLayout());
        wrapper.setOpaque(false);

        JPanel card = Theme.createCardPanel();
        card.setLayout(new BorderLayout(0, 14));
        card.setBorder(Theme.createPadding(20, 26, 20, 26));

        card.add(Theme.createSectionLabel("TRACK DETAILS"), BorderLayout.NORTH);
        card.add(buildFormFields(), BorderLayout.CENTER);

        statusLabel = Theme.createMutedLabel("Supported formats: MP3, WAV, OGG");
        card.add(statusLabel, BorderLayout.SOUTH);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.NORTH;
        wrapper.add(card, gbc);

        return wrapper;
    }

    private JPanel buildFormFields() {
        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false);

        audioPathField = Theme.createStyledTextField("");
        audioPathField.setEditable(false);

        JButton browseButton = Theme.createSecondaryButton("BROWSE...");
        browseButton.setPreferredSize(new Dimension(120, 36));
        browseButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                chooseAudioFile();
            }
        });

        JPanel filePickerRow = new JPanel(new BorderLayout(10, 0));
        filePickerRow.setOpaque(false);
        filePickerRow.add(audioPathField, BorderLayout.CENTER);
        filePickerRow.add(browseButton, BorderLayout.EAST);

        titleField = Theme.createStyledTextField("");
        artistField = Theme.createStyledTextField("");
        durationField = Theme.createStyledTextField("03:20");
        bpmField = Theme.createStyledTextField("140");

        difficultyRangeCombo = Theme.createStyledComboBox(new String[]{
                "Lv. 1 - 6",
                "Lv. 2 - 8",
                "Lv. 3 - 9",
                "Lv. 4 - 10",
                "Lv. 5 - 12"
        });
        difficultyRangeCombo.setSelectedIndex(2);

        colorThemeCombo = Theme.createStyledComboBox(new String[]{
                "Electric Blue & Cyan",
                "Neon Purple & Pink",
                "Cyan & Electric Blue",
                "Neon Pink & Purple"
        });

        addRow(grid, 0, "Audio File", filePickerRow);
        addRow(grid, 1, "Song Title *", titleField);
        addRow(grid, 2, "Artist Name *", artistField);
        addRow(grid, 3, "Duration (mm:ss)", durationField);
        addRow(grid, 4, "Tempo (BPM)", bpmField);
        addRow(grid, 5, "Difficulty Range", difficultyRangeCombo);
        addRow(grid, 6, "Cover Theme", colorThemeCombo);

        return grid;
    }

    private JPanel buildFooterSection() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);

        JButton backButton = Theme.createSecondaryButton("BACK");
        backButton.setPreferredSize(new Dimension(140, 44));
        backButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                appFrame.showSongSelection();
            }
        });

        JButton clearButton = Theme.createDangerButton("CLEAR");
        clearButton.setPreferredSize(new Dimension(130, 44));
        clearButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                clearForm();
            }
        });

        JButton importButton = Theme.createPrimaryButton("IMPORT SONG");
        importButton.setPreferredSize(new Dimension(180, 44));
        importButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                handleImport();
            }
        });

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        left.setOpaque(false);
        left.add(backButton);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.setOpaque(false);
        right.add(clearButton);
        right.add(importButton);

        footer.add(left, BorderLayout.WEST);
        footer.add(right, BorderLayout.EAST);
        return footer;
    }

    private void addRow(JPanel grid, int row, String labelText, java.awt.Component control) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = row;
        gbc.insets = new Insets(6, 0, 6, 14);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0;
        gbc.weightx = 0.28;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        grid.add(Theme.createBodyLabel(labelText), gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.72;
        gbc.insets = new Insets(6, 0, 6, 0);
        grid.add(control, gbc);
    }

    private void chooseAudioFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select Audio Track");
        chooser.setFileFilter(new FileNameExtensionFilter("Audio Files (*.mp3, *.wav, *.ogg)", "mp3", "wav", "ogg"));

        int result = chooser.showOpenDialog(this);
        if (result == JFileChooser.APPROVE_OPTION) {
            File file = chooser.getSelectedFile();
            audioPathField.setText(file.getAbsolutePath());

            if (titleField.getText().trim().isEmpty()) {
                String name = file.getName();
                int dot = name.lastIndexOf('.');
                titleField.setText(dot > 0 ? name.substring(0, dot) : name);
            }
            statusLabel.setForeground(Theme.CYAN_ACCENT);
            statusLabel.setText("Selected file: " + file.getName());
        }
    }

    private void handleImport() {
        String title = titleField.getText().trim();
        String artist = artistField.getText().trim();
        String duration = durationField.getText().trim();
        String bpmText = bpmField.getText().trim();
        String audioPath = audioPathField.getText().trim();

        if (title.isEmpty() || artist.isEmpty()) {
            statusLabel.setForeground(Theme.STATUS_DANGER);
            statusLabel.setText("Please enter both a Song Title and Artist Name.");
            return;
        }
        if (audioPath.isEmpty() || !new File(audioPath).isFile()) {
            statusLabel.setForeground(Theme.STATUS_DANGER);
            statusLabel.setText("Choose a valid audio file before importing.");
            return;
        }

        if (duration.isEmpty()) {
            duration = "03:20";
        }

        int bpm = 140;
        try {
            bpm = Integer.parseInt(bpmText);
            if (bpm <= 0) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException ex) {
            statusLabel.setForeground(Theme.STATUS_DANGER);
            statusLabel.setText("BPM must be a positive whole number (e.g. 140).");
            return;
        }

        String diffRange = (String) difficultyRangeCombo.getSelectedItem();
        Color[] colors = resolveCoverColors(colorThemeCombo.getSelectedIndex());

        Song newSong = new Song(
                title, artist, duration, diffRange, bpm, colors[0], colors[1], audioPath);

        clearForm();
        appFrame.importNewSong(newSong);
    }

    private Color[] resolveCoverColors(int index) {
        switch (index) {
            case 1:
                return new Color[]{Theme.NEON_PURPLE, Theme.NEON_PINK};
            case 2:
                return new Color[]{Theme.CYAN_ACCENT, Theme.ELECTRIC_BLUE};
            case 3:
                return new Color[]{Theme.NEON_PINK, Theme.NEON_PURPLE};
            case 0:
            default:
                return new Color[]{Theme.ELECTRIC_BLUE, Theme.CYAN_ACCENT};
        }
    }

    private void clearForm() {
        audioPathField.setText("");
        titleField.setText("");
        artistField.setText("");
        durationField.setText("03:20");
        bpmField.setText("140");
        difficultyRangeCombo.setSelectedIndex(2);
        colorThemeCombo.setSelectedIndex(0);
        statusLabel.setForeground(Theme.TEXT_MUTED);
        statusLabel.setText("Supported formats: MP3, WAV, OGG");
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Theme.paintRhythmBackground(g, getWidth(), getHeight());
    }
}
