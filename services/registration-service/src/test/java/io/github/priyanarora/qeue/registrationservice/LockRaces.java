package io.github.priyanarora.qeue.registrationservice;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Races requests against row locks held by a test transaction, watching Postgres instead of guessing with sleeps. */
public final class LockRaces {
    private static final String LOCK_WAITERS =
            "select count(*) from pg_stat_activity where wait_event_type = 'Lock' and datname = current_database()";

    private final TransactionTemplate transactionTemplate;
    private final JdbcTemplate jdbcTemplate;

    public LockRaces(TransactionTemplate transactionTemplate, JdbcTemplate jdbcTemplate) {
        this.transactionTemplate = transactionTemplate;
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Runs the task on that many threads queued behind the lock step, then commits and returns the results. */
    public <T> List<T> runWhileLocked(Runnable lock, int threads, Callable<T> task) {
        try (var executor = Executors.newFixedThreadPool(threads)) {
            List<Future<T>> futures = transactionTemplate.execute(status -> {
                lock.run();
                List<Future<T>> started = IntStream.range(0, threads)
                        .mapToObj(thread -> executor.submit(task))
                        .toList();
                awaitLockWaiters(threads);
                assertThat(started).noneMatch(Future::isDone);
                return started;
            });

            return futures.stream().map(LockRaces::result).toList();
        }
    }

    /** Blocks until that many connections wait on a row lock. */
    public void awaitLockWaiters(int expected) {
        await().atMost(10, SECONDS).pollInterval(20, MILLISECONDS).until(() -> {
            jdbcTemplate.queryForList("select pg_stat_clear_snapshot()");
            return jdbcTemplate.queryForObject(LOCK_WAITERS, int.class) >= expected;
        });
    }

    private static <T> T result(Future<T> future) {
        try {
            return future.get(10, SECONDS);
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }
}
