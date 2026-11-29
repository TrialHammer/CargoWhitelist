package ink.ziip.cargowhitelist.util;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.TimeUnit;

/**
 * Paper/Folia 兼容的任务调度封装。
 * <p>
 * {@code GlobalRegionScheduler} 与 {@code AsyncScheduler} 在 Paper 上也会映射回主线程，
 * 因此同一套调用点既能在 Paper 也能在 Folia 上运行；本插件只做网络与配置 IO，
 * 不触碰世界/实体状态，异步执行即可，最终回发消息再切回全局区域线程。
 */
public final class Scheduler {

    private Scheduler() {
    }

    /** 一次性全局区域任务（等价于旧的主线程 {@code runTask}）。 */
    public static ScheduledTask runGlobal(Plugin plugin, Runnable task) {
        return Bukkit.getGlobalRegionScheduler().run(plugin, scheduled -> task.run());
    }

    /** 一次性异步任务（等价于旧的 {@code runTaskAsynchronously}）。 */
    public static ScheduledTask runAsync(Plugin plugin, Runnable task) {
        return Bukkit.getAsyncScheduler().runNow(plugin, scheduled -> task.run());
    }

    /** 周期异步任务；延迟与周期以 tick 计，内部换算为毫秒。 */
    public static ScheduledTask runAsyncTimer(Plugin plugin, Runnable task, long initialDelayTicks, long periodTicks) {
        return Bukkit.getAsyncScheduler().runAtFixedRate(plugin,
                scheduled -> task.run(),
                Math.max(0L, initialDelayTicks * 50L),
                Math.max(50L, periodTicks * 50L),
                TimeUnit.MILLISECONDS);
    }

    public static void cancel(ScheduledTask task) {
        if (task != null) {
            task.cancel();
        }
    }
}
