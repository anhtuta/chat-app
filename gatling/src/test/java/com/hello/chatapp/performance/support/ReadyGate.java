package com.hello.chatapp.performance.support;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lets all virtual users start a phase together once each of them has finished its setup, successfully or not.
 * Users still setting up at the deadline are not waited for.
 */
public final class ReadyGate {

    private final int users;
    private final double deadlineSecond;
    private final AtomicInteger pending;
    private final AtomicInteger ready = new AtomicInteger();
    private volatile long allArrivedAt = Long.MAX_VALUE;

    /**
     * @param users number of virtual users that will {@linkplain #arrive arrive}
     * @param deadlineSecond {@link RunClock} second at which the gate opens even if users are missing
     */
    public ReadyGate(int users, double deadlineSecond) {
        this.users = users;
        this.deadlineSecond = deadlineSecond;
        this.pending = new AtomicInteger(users);
    }

    /**
     * Reports that one user finished its setup; every user must call it exactly once, also when its setup failed.
     */
    public void arrive(boolean succeeded) {
        long now = System.currentTimeMillis();
        if (succeeded && now <= deadline()) {
            ready.incrementAndGet();
        }
        if (pending.decrementAndGet() == 0) {
            allArrivedAt = now;
        }
    }

    /**
     * Returns when the gate opened, or the deadline while users are still missing, in epoch milliseconds.
     */
    public long openMillis() {
        return Math.min(allArrivedAt, deadline());
    }

    /**
     * Returns how many users were ready in time, and when the gate opened.
     */
    public String summary() {
        return String.format("Connected together: %d of %d users, from second %.1f",
                ready.get(), users, (openMillis() - RunClock.atSecond(0)) / 1000.0);
    }

    private long deadline() {
        return RunClock.atSecond(deadlineSecond);
    }
}
