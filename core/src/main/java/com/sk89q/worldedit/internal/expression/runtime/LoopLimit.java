package com.sk89q.worldedit.internal.expression.runtime;

import java.util.concurrent.TimeUnit;

/**
 * Limits the time an expression can spend in (nested) loops.<br>
 *  - Shared by all loops which are evaluated by a thread
 */
public class LoopLimit {
    public static final long DEFAULT_MS = 1000;

    private static final ThreadLocal<LoopLimit> INSTANCE = new ThreadLocal<LoopLimit>() {
        @Override
        protected LoopLimit initialValue() {
            return new LoopLimit();
        }
    };

    private long maxNanos = TimeUnit.MILLISECONDS.toNanos(DEFAULT_MS);
    private long start;
    private int iterations;

    public static LoopLimit get() {
        return INSTANCE.get();
    }

    /**
     * Must be called before evaluating an expression (which isn't being evaluated by another one)
     *
     * @param maxMs
     */
    public void reset(long maxMs) {
        this.maxNanos = TimeUnit.MILLISECONDS.toNanos(maxMs);
        this.iterations = 0;
    }

    /**
     * Must be called for each iteration of a loop
     *
     * @param position
     * @throws EvaluationException if the expression is taking too long, or the thread was interrupted
     */
    public void check(int position) throws EvaluationException {
        if (Thread.currentThread().isInterrupted()) {
            throw new EvaluationException(position, "Thread has been interrupted.");
        }
        if ((iterations++ & 255) == 0) {
            long now = System.nanoTime();
            if (iterations == 1) {
                start = now;
            } else if (now - start > maxNanos) {
                throw new EvaluationException(position, "Expression took too long to evaluate.");
            }
        }
    }
}
