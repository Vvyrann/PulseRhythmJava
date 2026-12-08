package game;

import java.util.concurrent.locks.LockSupport;

/**
 * Dedicated frame thread. It only paces visual updates (~144 Hz cap) - judging accuracy never
 * depends on its cadence, because key events carry their own timestamps (see {@link Game}).
 */
public final class GameLoop {
    private final Game game;
    private final Runnable onFrame;
    private volatile boolean running;
    private Thread thread;
    private static final long FRAME_NS = 1_000_000_000L / 144;

    /** @param onFrame called after every tick (typically panel.repaint(), which is thread-safe). */
    public GameLoop(Game game, Runnable onFrame) {
        this.game = game;
        this.onFrame = onFrame;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::run, "pulse-game-loop");
        thread.setDaemon(true);
        thread.setPriority(Thread.MAX_PRIORITY - 1);
        thread.start();
    }

    public synchronized void stop() {
        running = false;
        if (thread != null) {
            LockSupport.unpark(thread);
            thread = null;
        }
    }

    private void run() {
        long next = System.nanoTime();
        while (running) {
            long now = System.nanoTime();
            game.tick(now);
            if (onFrame != null) onFrame.run();
            Game.State st = game.state();
            if (st == Game.State.IDLE || st == Game.State.FINISHED) { // nothing to animate: idle gently
                LockSupport.parkNanos(16_000_000L);
                next = System.nanoTime();
                continue;
            }
            next += FRAME_NS;
            long sleep = next - System.nanoTime();
            if (sleep > 0) LockSupport.parkNanos(sleep);
            else next = System.nanoTime(); // fell behind: don't spiral, just carry on
        }
    }
}
