package meshcorechess.android

import android.os.Handler
import android.os.Looper
import meshcorechess.time.Scheduler

/**
 * The client's scheduler on Android's main thread (MES-22): one task at a time, as the client needs, and the
 * screen reads the client's state safely. Time is the wall clock, as on desktop.
 */
class AndroidScheduler : Scheduler {

    private val main = Handler(Looper.getMainLooper())

    override fun nowMillis(): Long = System.currentTimeMillis()

    override fun post(task: Runnable) {
        main.post(task)
    }

    override fun schedule(delayMillis: Long, task: Runnable): Scheduler.Cancellable {
        // each call gets its own Runnable, so cancelling one never removes another posted with the same task
        val once = Runnable { task.run() }
        main.postDelayed(once, delayMillis.coerceAtLeast(0))
        return Scheduler.Cancellable { main.removeCallbacks(once) }
    }
}
