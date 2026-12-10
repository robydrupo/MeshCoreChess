package meshcorechess.ui;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

import meshcorechess.time.Scheduler;

/** Client work on the Swing thread: one task at a time, as the client needs, and the window reads it safely. */
public final class SwingScheduler implements Scheduler {

    @Override
    public long nowMillis() {
        return System.currentTimeMillis();
    }

    @Override
    public void post(Runnable task) {
        SwingUtilities.invokeLater(task);
    }

    @Override
    public Cancellable schedule(long delayMillis, Runnable task) {
        Timer t = new Timer((int) Math.min(Integer.MAX_VALUE, Math.max(0, delayMillis)), e -> task.run());
        t.setRepeats(false);
        t.start();
        return t::stop;
    }
}
