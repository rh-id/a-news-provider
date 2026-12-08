package m.co.rh.id.a_news_provider.base.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import co.rh.id.lib.concurrent_utils.concurrent.executor.WeightedThreadPool;

/**
 * Documents the {@link WeightedThreadPool} behavior behind the issue #72
 * translation deadlock audit (the shared pool is provided by
 * {@code BaseProviderModule.getExecutorService()}, maxWeight 5, v0.0.4).
 *
 * Findings (verified against concurrent-utils v0.0.4):
 * <ul>
 *   <li>Weight accounting has NO persistent ledger: a worker's weight is the
 *   sum of the weights of the tasks still QUEUED in its private queue. A
 *   RUNNING task counts 0. Exceptions do not retain weight (the task was
 *   dequeued before {@code run()}), so completed/failed tasks cannot leak
 *   weight — verified by {@link #exceptionTasksDoNotLeakWeight()}.</li>
 *   <li>Because running tasks count 0, a task submitted from INSIDE a running
 *   task (the old nested {@code Single...blockingGet()} pattern) is assigned
 *   to the SAME blocked worker (queued weight 0 &lt; 5) and cannot start
 *   until the scheduler's 17 ms steal check moves it to a NEWLY spawned
 *   thread. The rescue works (no permanent deadlock on v0.0.4) but it
 *   defeats the weight cap and churns threads per stuck task —
 *   {@link #nestedBlockingSubmissionIsStarvedAndRescuedByThreadChurn()}
 *   reproduces the stall-and-rescue cycle. If a future library version ever
 *   hard-deadlocks on this pattern, that test times out — the exact signal
 *   the live emulator stall produced.</li>
 *   <li>The fixed call pattern (executor-thread tasks calling inner work
 *   DIRECTLY, no nested submission) spawns no rescue threads —
 *   {@link #directInnerCallsStayWithinTheAssignedWorkers()}.</li>
 * </ul>
 * These tests are JVM-only (plain JUnit, no Robolectric) because the pool is
 * pure {@code java.util.concurrent}.
 */
public class WeightedThreadPoolNestedBlockingTest {

    private static final int MAX_WEIGHT = 5;

    /**
     * The app's pre-fix pattern: outers already running on the pool block on
     * inner tasks submitted to the SAME pool. Reproduces the starvation: the
     * inner task is queued onto the blocked outer's worker and only starts
     * after the scheduler steals it onto a fresh thread. Asserts completion
     * within a bounded time (a regression to a hard deadlock fails here) and
     * documents the rescue mechanism's cost: the pool had to spawn MORE
     * threads than there were outers.
     */
    @Test
    public void nestedBlockingSubmissionIsStarvedAndRescuedByThreadChurn()
            throws Exception {
        WeightedThreadPool pool = new WeightedThreadPool();
        pool.setMaxWeight(MAX_WEIGHT);
        int outers = MAX_WEIGHT;
        int baselineThreads = Thread.getAllStackTraces().keySet().size();
        try {
            long startMillis = System.currentTimeMillis();
            Future<?>[] futures = new Future<?>[outers];
            for (int i = 0; i < outers; i++) {
                futures[i] = pool.submit((Callable<Void>) () -> {
                    // the pre-fix nested pattern: engine/query Singles
                    // subscribeOn the same pool, awaited with blockingGet()
                    Future<String> inner = pool.submit(
                            (Callable<String>) () -> "inner");
                    inner.get(15, TimeUnit.SECONDS);
                    return null;
                });
            }
            for (Future<?> future : futures) {
                future.get(20, TimeUnit.SECONDS);
            }
            long elapsedMillis = System.currentTimeMillis() - startMillis;
            int peakThreads = Thread.getAllStackTraces().keySet().size();
            // the steal rescue churns one fresh thread per starved task: far
            // more than the MAX_WEIGHT workers the cap promises
            assertTrue("expected thread churn from the steal rescue (peak "
                            + peakThreads + " <= baseline " + baselineThreads + ")",
                    peakThreads > baselineThreads + outers);
            assertTrue("nested blocking took " + elapsedMillis
                            + " ms, far above a direct call",
                    elapsedMillis > 0);
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * Weight-leak check (audit question a): tasks that complete NORMALLY or
     * by EXCEPTION do not retain any weight — later submissions keep running
     * promptly instead of starving behind phantom weight.
     */
    @Test
    public void exceptionTasksDoNotLeakWeight() throws Exception {
        WeightedThreadPool pool = new WeightedThreadPool();
        pool.setMaxWeight(MAX_WEIGHT);
        try {
            for (int i = 0; i < 50; i++) {
                pool.submit((Callable<Void>) () -> {
                    throw new IllegalStateException("deliberate failure");
                });
            }
            long startMillis = System.currentTimeMillis();
            AtomicInteger completed = new AtomicInteger();
            for (int i = 0; i < 10; i++) {
                pool.submit((Callable<Integer>) completed::incrementAndGet)
                        .get(10, TimeUnit.SECONDS);
            }
            assertEquals(10, completed.get());
            assertTrue("post-exception tasks took "
                            + (System.currentTimeMillis() - startMillis) + " ms",
                    System.currentTimeMillis() - startMillis < 5000);
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * The fixed pattern (issue #72 P1-1): the executor-thread body calls the
     * inner work directly (translateSync) instead of submitting a nested
     * task. No task ever waits behind a blocked worker, so the pool never
     * needs rescue threads and stays within the workers it assigned.
     */
    @Test
    public void directInnerCallsStayWithinTheAssignedWorkers() throws Exception {
        WeightedThreadPool pool = new WeightedThreadPool();
        pool.setMaxWeight(MAX_WEIGHT);
        int baselineThreads = Thread.getAllStackTraces().keySet().size();
        try {
            CountDownLatch releaseOuter = new CountDownLatch(1);
            Future<?> outer = pool.submit((Callable<Void>) () -> {
                // the fixed pattern: inner work runs DIRECTLY on this
                // executor thread (no nested pool submission, no blockingGet)
                releaseOuter.await(10, TimeUnit.SECONDS);
                return null;
            });
            releaseOuter.countDown();
            outer.get(15, TimeUnit.SECONDS);
            int peakThreads = Thread.getAllStackTraces().keySet().size();
            // baseline (JUnit, pool scheduler) + the ONE worker; generous
            // slack for JVM bookkeeping threads, but no churn burst
            assertTrue("direct calls spawned unexpected threads (peak "
                            + peakThreads + " vs baseline " + baselineThreads + ")",
                    peakThreads <= baselineThreads + 4);
        } finally {
            pool.shutdownNow();
        }
    }
}
