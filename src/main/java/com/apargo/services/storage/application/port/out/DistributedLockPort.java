package com.apargo.services.storage.application.port.out;

import java.time.Duration;

/**
 * Single-runner guarantee for scheduled jobs: without it every running copy would reconcile and clean up
 * the same rows at once.
 *
 * <p>Backed by a database row rather than Redis: the lock lives in the same store as the data it guards,
 * so it cannot be lost on its own.
 */
public interface DistributedLockPort {

    boolean tryAcquire(String lockName, Duration leaseDuration);

    void release(String lockName);

    /** Runs the task only if the lock is acquired. Returns false if skipped. */
    boolean runIfAcquired(String lockName, Duration leaseDuration, Runnable task);
}
