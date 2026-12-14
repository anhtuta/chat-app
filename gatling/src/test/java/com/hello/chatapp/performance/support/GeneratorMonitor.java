package com.hello.chatapp.performance.support;

import com.sun.management.OperatingSystemMXBean;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Samples the load generator's own CPU and heap once a second, so a run can tell generator saturation from
 * application saturation. Start it in {@code Simulation#before()} and print it in {@code after()}.
 */
public final class GeneratorMonitor {

    private final OperatingSystemMXBean os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
    private final MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
    private final ScheduledExecutorService sampler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "generator-monitor");
        thread.setDaemon(true);
        return thread;
    });

    private int samples;
    private double cpuSum;
    private double cpuMax;
    private long heapMaxUsed;

    /**
     * Starts sampling every second.
     */
    public void start() {
        sampler.scheduleAtFixedRate(this::sample, 1, 1, TimeUnit.SECONDS);
    }

    /**
     * Stops sampling and returns a one-line summary.
     */
    public synchronized String stopAndSummarize() {
        sampler.shutdownNow();
        if (samples == 0) {
            return "Load generator: no samples";
        }
        return String.format(
                "Load generator: process CPU avg %.0f%%, max %.0f%% (of all %d cores); heap max used %d MiB of %d MiB",
                100 * cpuSum / samples, 100 * cpuMax, os.getAvailableProcessors(),
                heapMaxUsed / (1024 * 1024), memory.getHeapMemoryUsage().getMax() / (1024 * 1024));
    }

    private synchronized void sample() {
        double cpu = os.getProcessCpuLoad();
        if (cpu >= 0) {
            samples++;
            cpuSum += cpu;
            cpuMax = Math.max(cpuMax, cpu);
        }
        heapMaxUsed = Math.max(heapMaxUsed, memory.getHeapMemoryUsage().getUsed());
    }
}
