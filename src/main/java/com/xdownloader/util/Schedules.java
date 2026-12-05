package com.xdownloader.util;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * Scheduler facade that works on both Bukkit/Paper and Folia.
 *
 * <p>Folia is detected by class presence and reached through reflection so the
 * plugin still compiles and loads on plain Spigot, where the region schedulers do
 * not exist.
 */
public final class Schedules {
    private static final long MILLIS_PER_TICK = 50L;
    private static volatile Boolean folia;

    private Schedules() {
    }

    public static boolean folia() {
        Boolean cached = folia;
        if (cached == null) {
            cached = detectFolia();
            folia = cached;
        }
        return cached;
    }

    private static boolean detectFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        }
    }

    public static void sync(Plugin plugin, Runnable task) {
        if (!plugin.isEnabled()) {
            return;
        }
        if (!folia()) {
            if (Bukkit.isPrimaryThread()) {
                task.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, task);
            }
            return;
        }
        try {
            Object scheduler = Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null);
            Method execute = scheduler.getClass().getMethod("execute", Plugin.class, Runnable.class);
            execute.invoke(scheduler, plugin, task);
        } catch (ReflectiveOperationException failure) {
            plugin.getLogger().log(Level.WARNING, "Folia scheduler unavailable; running inline", failure);
            task.run();
        }
    }

    public static void syncLater(Plugin plugin, Runnable task, long delayTicks) {
        if (!plugin.isEnabled()) {
            return;
        }
        if (!folia()) {
            Bukkit.getScheduler().runTaskLater(plugin, task, Math.max(1L, delayTicks));
            return;
        }
        try {
            Object scheduler = Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null);
            Method delayed = scheduler.getClass().getMethod("runDelayed", Plugin.class, Consumer.class, long.class);
            Consumer<Object> consumer = ignored -> task.run();
            delayed.invoke(scheduler, plugin, consumer, Math.max(1L, delayTicks));
        } catch (ReflectiveOperationException failure) {
            plugin.getLogger().log(Level.WARNING, "Folia delayed task unavailable", failure);
        }
    }

    public static void async(Plugin plugin, Runnable task) {
        if (!plugin.isEnabled()) {
            return;
        }
        if (!folia()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
            return;
        }
        try {
            Object scheduler = Bukkit.class.getMethod("getAsyncScheduler").invoke(null);
            Method now = scheduler.getClass().getMethod("runNow", Plugin.class, Consumer.class);
            Consumer<Object> consumer = ignored -> task.run();
            now.invoke(scheduler, plugin, consumer);
        } catch (ReflectiveOperationException failure) {
            plugin.getLogger().log(Level.WARNING, "Folia async scheduler unavailable", failure);
        }
    }

    public static void asyncTimer(Plugin plugin, Runnable task, long delayTicks, long periodTicks) {
        if (!plugin.isEnabled()) {
            return;
        }
        long delay = Math.max(1L, delayTicks);
        long period = Math.max(20L, periodTicks);
        if (!folia()) {
            Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, task, delay, period);
            return;
        }
        try {
            Object scheduler = Bukkit.class.getMethod("getAsyncScheduler").invoke(null);
            Method fixedRate = scheduler.getClass().getMethod("runAtFixedRate", Plugin.class, Consumer.class,
                    long.class, long.class, TimeUnit.class);
            Consumer<Object> consumer = ignored -> task.run();
            fixedRate.invoke(scheduler, plugin, consumer, delay * MILLIS_PER_TICK, period * MILLIS_PER_TICK,
                    TimeUnit.MILLISECONDS);
        } catch (ReflectiveOperationException failure) {
            plugin.getLogger().log(Level.WARNING, "Folia periodic task unavailable", failure);
        }
    }
}
