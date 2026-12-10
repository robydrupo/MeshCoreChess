package meshcorechess.fake;

import meshcorechess.link.RadioLink;
import meshcorechess.time.Scheduler;

/**
 * The client's process, for crash tests: the client gets a scheduler and a link through this, and {@link #kill()}
 * stops it at once. Its tasks and timers never run again, link events no longer reach it, and a frame it wrote that
 * the radio has not taken yet is lost (a Bluetooth write takes a moment).
 */
public final class ClientProcess {

    private final VirtualScheduler scheduler;
    private final RadioLink radioLink;
    private boolean alive = true;

    public ClientProcess(VirtualScheduler scheduler, RadioLink radioLink) {
        this.scheduler = scheduler;
        this.radioLink = radioLink;
    }

    public void kill() {
        alive = false;
    }

    public Scheduler scheduler() {
        return new Scheduler() {
            @Override
            public long nowMillis() {
                return scheduler.nowMillis();
            }

            @Override
            public void post(Runnable task) {
                scheduler.post(() -> {
                    if (alive) {
                        task.run();
                    }
                });
            }

            @Override
            public Cancellable schedule(long delayMillis, Runnable task) {
                return scheduler.schedule(delayMillis, () -> {
                    if (alive) {
                        task.run();
                    }
                });
            }
        };
    }

    public RadioLink link() {
        return new RadioLink() {
            @Override
            public void open(Events events) {
                if (!alive) {
                    return;
                }
                radioLink.open(new Events() {
                    @Override
                    public void opened() {
                        if (alive) {
                            events.opened();
                        }
                    }

                    @Override
                    public void failed(Failure reason) {
                        if (alive) {
                            events.failed(reason);
                        }
                    }

                    @Override
                    public void frame(byte[] frame) {
                        if (alive) {
                            events.frame(frame);
                        }
                    }

                    @Override
                    public void closed() {
                        if (alive) {
                            events.closed();
                        }
                    }
                });
            }

            @Override
            public void send(byte[] frame) {
                byte[] copy = frame.clone();
                scheduler.post(() -> {
                    if (alive) {
                        radioLink.send(copy);
                    }
                });
            }
        };
    }
}
