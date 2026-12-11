package meshcorechess.android

import android.os.Looper
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The client's scheduler on Android's main thread (MES-22): one task at a time, in time order, cancellable. */
@RunWith(RobolectricTestRunner::class)
class AndroidSchedulerTest {

    private val scheduler = AndroidScheduler()
    private val ran = mutableListOf<String>()
    private val main = shadowOf(Looper.getMainLooper())

    @Test
    fun postedTasksRunOnTheMainThreadInOrder() {
        var thread: Thread? = null
        scheduler.post { ran += "a"; thread = Thread.currentThread() }
        scheduler.post { ran += "b" }
        assertEquals(listOf<String>(), ran)
        main.idle()
        assertEquals(listOf("a", "b"), ran)
        assertEquals(Looper.getMainLooper().thread, thread)
    }

    @Test
    fun scheduledTasksRunWhenTheirTimeComesInTimeOrder() {
        scheduler.schedule(200) { ran += "late" }
        scheduler.schedule(100) { ran += "early" }
        main.idleFor(Duration.ofMillis(99))
        assertEquals(listOf<String>(), ran)
        main.idleFor(Duration.ofMillis(1))
        assertEquals(listOf("early"), ran)
        main.idleFor(Duration.ofMillis(100))
        assertEquals(listOf("early", "late"), ran)
    }

    @Test
    fun aCancelledTaskNeverRuns() {
        val handle = scheduler.schedule(100) { ran += "cancelled" }
        scheduler.schedule(100) { ran += "kept" }
        handle.cancel()
        main.idleFor(Duration.ofMillis(500))
        assertEquals(listOf("kept"), ran)
    }

    @Test
    fun aTaskRunsAfterTheOneBeforeItHasFinished() {
        scheduler.post {
            ran += "first starts"
            scheduler.post { ran += "second" }
            ran += "first ends"
        }
        main.idle()
        assertEquals(listOf("first starts", "first ends", "second"), ran)
    }

    @Test
    fun timeIsTheWallClock() {
        assertTrue(Math.abs(scheduler.nowMillis() - System.currentTimeMillis()) < 1000)
    }
}
