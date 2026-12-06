package io.github.ferysuryanta.consistenthashing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(60)
class ConsistentHashRingConcurrencyTest {

    private static final int THREADS = 16;

    /** Runs all tasks at the same instant and rethrows the first failure. */
    private static <R> List<R> runTogether(List<Callable<R>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch ready = new CountDownLatch(tasks.size());
            CountDownLatch go = new CountDownLatch(1);
            List<Future<R>> futures = new ArrayList<>();
            for (Callable<R> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return task.call();
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            List<R> results = new ArrayList<>();
            for (Future<R> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentAddsOfDistinctNodesAreAllApplied() throws Exception {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(20);
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            String node = "node-" + i;
            tasks.add(() -> ring.addNode(node));
        }
        runTogether(tasks).forEach(added -> assertTrue(added));
        assertEquals(64, ring.size());

        // Same result as building the ring sequentially, whatever the interleaving.
        ConsistentHashRing<String> sequential = new ConsistentHashRing<>(20);
        for (int i = 0; i < 64; i++) {
            sequential.addNode("node-" + i);
        }
        for (int i = 0; i < 5_000; i++) {
            assertEquals(sequential.getNode("key-" + i), ring.getNode("key-" + i));
        }
    }

    @Test
    void concurrentAddOfSameNodeSucceedsExactlyOnce() throws Exception {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(20);
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> ring.addNode("same"));
        }
        long successes = runTogether(tasks).stream().filter(Boolean::booleanValue).count();
        assertEquals(1, successes);
        assertEquals(1, ring.size());
    }

    @Test
    void concurrentRemoveOfSameNodeSucceedsExactlyOnce() throws Exception {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(20);
        ring.addNodes(List.of("keep", "gone"));
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> ring.removeNode("gone"));
        }
        long successes = runTogether(tasks).stream().filter(Boolean::booleanValue).count();
        assertEquals(1, successes);
        assertEquals(List.of("keep"), ring.nodes());
    }

    @Test
    void readersNeverSeeBrokenStateWhileNodesChurn() throws Exception {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(50);
        Set<String> universe = new HashSet<>(List.of("stable-1", "stable-2"));
        for (int i = 0; i < 6; i++) {
            universe.add("churn-" + i);
        }
        ring.addNodes(List.of("stable-1", "stable-2")); // ring is never empty

        AtomicBoolean running = new AtomicBoolean(true);
        AtomicInteger lookups = new AtomicInteger();
        List<Callable<Void>> tasks = new ArrayList<>();

        for (int r = 0; r < THREADS; r++) {
            int seed = r;
            tasks.add(() -> {
                int i = seed;
                while (running.get()) {
                    String key = "key-" + (i++ % 1000);
                    String owner = ring.getNode(key);
                    assertTrue(universe.contains(owner), "unknown owner " + owner);
                    List<String> replicas = ring.getNodes(key, 3);
                    assertEquals(replicas.size(), new HashSet<>(replicas).size(), "duplicate replicas");
                    assertTrue(universe.containsAll(replicas));
                    assertTrue(replicas.size() >= 2 && replicas.size() <= 3);
                    lookups.incrementAndGet();
                }
                return null;
            });
        }
        tasks.add(() -> {
            try {
                for (int round = 0; round < 200; round++) {
                    String node = "churn-" + (round % 6);
                    ring.addNode(node);
                    ring.removeNode("churn-" + ((round + 3) % 6));
                }
            } finally {
                running.set(false);
            }
            return null;
        });

        runTogether(tasks); // any assertion/exception inside a thread fails the test here
        assertTrue(lookups.get() > 0);
    }

    @Test
    void batchAddIsAtomicForReaders() throws Exception {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(30);
        ring.addNode("base");
        List<String> batch = List.of("b-1", "b-2", "b-3", "b-4");
        int fullSize = 1 + batch.size();

        List<Callable<Set<Integer>>> tasks = new ArrayList<>();
        for (int r = 0; r < 8; r++) {
            tasks.add(() -> {
                Set<Integer> seen = new HashSet<>();
                int size;
                do {
                    size = ring.size();
                    seen.add(size);
                } while (size != fullSize);
                return seen;
            });
        }
        tasks.add(() -> {
            Thread.sleep(50); // let the readers spin on the old state first
            ring.addNodes(batch);
            return Set.of();
        });

        for (Set<Integer> seen : runTogether(tasks)) {
            // Readers may see the old ring or the new ring, never a half-applied batch.
            assertTrue(Set.of(1, fullSize).containsAll(seen), "partial batch visible: " + seen);
        }
    }
}
