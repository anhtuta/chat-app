package com.hello.chatapp.performance.support;

/**
 * Time since the injection started, so every virtual user can wait for the same phase boundaries
 * (all connected, sending, draining) whenever it arrived.
 */
public final class RunClock {

    private static volatile long startMillis = System.currentTimeMillis();

    private RunClock() {
    }

    /**
     * Marks the start of the run; call it from {@code Simulation#before()}.
     */
    public static void start() {
        startMillis = System.currentTimeMillis();
    }

    /**
     * Returns the wall-clock time, in epoch milliseconds, at {@code seconds} after the start.
     */
    public static long atSecond(double seconds) {
        return startMillis + Math.round(seconds * 1000);
    }
}
