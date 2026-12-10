package meshcorechess.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

/** Work runs on the Swing thread, in order; a cancelled task does not run. Real time: kept to a few tens of ms. */
class SwingSchedulerTest {

    @Test
    void tasksRunOnTheSwingThreadInOrderAndCancelledOnesDoNot() throws Exception {
        SwingScheduler s = new SwingScheduler();
        List<String> ran = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        s.schedule(5, () -> ran.add("cancelled")).cancel();
        s.post(() -> ran.add("first " + SwingUtilities.isEventDispatchThread()));
        s.post(() -> ran.add("second"));
        s.schedule(30, () -> {
            ran.add("later");
            done.countDown();
        });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertEquals(List.of("first true", "second", "later"), ran);
    }
}
