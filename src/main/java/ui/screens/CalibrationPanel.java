package ui.screens;

import app.Application;
import ui.GameRenderer;

import javax.swing.*;
import java.awt.*;

/** Offset calibration screen: paints the metronome ring/target frame from CalibrationController. */
public final class CalibrationPanel extends JPanel implements Screen {
    private final Application app;
    private final GameRenderer renderer = new GameRenderer();
    private final Timer timer = new Timer(8, e -> repaint());   // visuals only; ticks are on the audio clock

    public CalibrationPanel(Application app) {
        this.app = app;
        setOpaque(true);
        app.input.attachMouse(this, x -> -1);
    }

    @Override public void onShow() { timer.start(); requestFocusInWindow(); }
    @Override public void onHide() { timer.stop(); }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        renderer.renderCalibration(g, app.calibration.frame(), getWidth(), getHeight());
        g.dispose();
        Toolkit.getDefaultToolkit().sync();
    }
}
