package UI.screen;

import UI.AppFrame;
import UI.Theme;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Main Menu screen shown when Rhythm Pulse launches.
 */
public class MainMenuPanel extends JPanel {

    private final AppFrame appFrame;

    public MainMenuPanel(AppFrame appFrame) {
        this.appFrame = appFrame;
        setLayout(new BorderLayout());
        setOpaque(false);

        JPanel centerContainer = new JPanel(new GridBagLayout());
        centerContainer.setOpaque(false);

        JPanel stack = new JPanel();
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.setOpaque(false);
        stack.setBorder(Theme.createPadding(24, 40, 24, 40));

        stack.add(buildHeaderSection());
        stack.add(Box.createVerticalStrut(42));
        stack.add(buildMenuButtonsSection());

        centerContainer.add(stack);
        add(centerContainer, BorderLayout.CENTER);
        add(buildFooterSection(), BorderLayout.SOUTH);
    }

    private JPanel buildHeaderSection() {
        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setOpaque(false);

        JLabel badgeLabel = Theme.createCenteredLabel("DESKTOP RHYTHM EXPERIENCE", Theme.FONT_SMALL, Theme.CYAN_ACCENT);
        badgeLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel titleLabel = Theme.createCenteredLabel("RHYTHM PULSE", Theme.FONT_HERO, Theme.TEXT_PRIMARY);
        titleLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel subtitleLabel = Theme.createCenteredLabel(
                "Feel the Beat. Follow the Rhythm.", Theme.FONT_SUBTITLE, Theme.TEXT_SECONDARY);
        subtitleLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        header.add(badgeLabel);
        header.add(Box.createVerticalStrut(10));
        header.add(titleLabel);
        header.add(Box.createVerticalStrut(10));
        header.add(subtitleLabel);

        return header;
    }

    private JPanel buildMenuButtonsSection() {
        JPanel buttonCard = Theme.createRoundedPanel(
                new Color(20, 25, 46, 210), Theme.BORDER_SUBTLE, Theme.RADIUS_CARD);
        buttonCard.setLayout(new BoxLayout(buttonCard, BoxLayout.Y_AXIS));
        buttonCard.setBorder(Theme.createPadding(28, 36, 28, 36));
        buttonCard.setAlignmentX(Component.CENTER_ALIGNMENT);

        Dimension btnSize = new Dimension(260, 48);

        JButton playButton = Theme.createPrimaryButton("PLAY");
        configureMenuButton(playButton, btnSize);
        playButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                appFrame.showSongSelection();
            }
        });

        JButton settingsButton = Theme.createSecondaryButton("SETTINGS");
        configureMenuButton(settingsButton, btnSize);
        settingsButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                appFrame.showSettings();
            }
        });

        JButton exitButton = Theme.createDangerButton("EXIT");
        configureMenuButton(exitButton, btnSize);
        exitButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                System.exit(0);
            }
        });

        buttonCard.add(playButton);
        buttonCard.add(Box.createVerticalStrut(16));
        buttonCard.add(settingsButton);
        buttonCard.add(Box.createVerticalStrut(16));
        buttonCard.add(exitButton);

        return buttonCard;
    }

    private JPanel buildFooterSection() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.setBorder(Theme.createPadding(12, 24, 16, 24));

        JLabel versionLabel = Theme.createMutedLabel("v1.0  •  UI Prototype");
        JLabel hintLabel = Theme.createMutedLabel("Select PLAY to choose a track");

        footer.add(versionLabel, BorderLayout.WEST);
        footer.add(hintLabel, BorderLayout.EAST);
        return footer;
    }

    private void configureMenuButton(JButton button, Dimension size) {
        button.setPreferredSize(size);
        button.setMinimumSize(size);
        button.setMaximumSize(size);
        button.setAlignmentX(Component.CENTER_ALIGNMENT);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Theme.paintRhythmBackground(g, getWidth(), getHeight());

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int cx = getWidth() / 2;
        int cy = getHeight() / 2 - 40;
        int[] radii = {150, 230, 310};
        for (int i = 0; i < radii.length; i++) {
            int r = radii[i];
            g2.setColor(new Color(0, 245, 212, 24 - i * 6));
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawOval(cx - r, cy - r, r * 2, r * 2);
        }

        g2.dispose();
    }
}
