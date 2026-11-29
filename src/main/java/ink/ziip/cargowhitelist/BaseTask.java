package ink.ziip.cargowhitelist;

import ink.ziip.cargowhitelist.util.Scheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

/**
 * 周期型后台任务的基类。
 * <p>
 * 通过 Paper/Folia 的 {@link org.bukkit.Bukkit#getAsyncScheduler()} 调度，替代已不再适用于
 * Folia 的 {@code BukkitRunnable#runTaskTimerAsynchronously}。
 */
public abstract class BaseTask implements Runnable {

    protected volatile boolean started;
    protected final int period;
    private volatile ScheduledTask task;

    public BaseTask(int period) {
        this.started = false;
        this.period = period;
    }

    public void start() {
        this.stop();
        // 先置位再调度，避免异步线程首次执行时读到旧的 started=false。
        started = true;
        task = Scheduler.runAsyncTimer(CargoWhitelist.getInstance(), this, 0, period);
    }

    public void stop() {
        started = false;
        ScheduledTask current = task;
        task = null;
        if (current != null) {
            current.cancel();
        }
    }

    /** 兼容旧的单例重置路径。 */
    public void cancel() {
        this.stop();
    }

    @Override
    public abstract void run();
}
