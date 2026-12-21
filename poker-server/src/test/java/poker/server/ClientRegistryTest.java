package poker.server;

import org.junit.jupiter.api.Test;
import poker.protocol.Protocol;
import poker.server.registry.ClientInfo;
import poker.server.registry.ClientRegistry;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// the registry is the shared mutable collection, so most of these tests hammer it from many threads at once
class ClientRegistryTest {

    @Test
    void idsStartAt101AndGoUp() {
        ClientRegistry registry = new ClientRegistry();
        assertEquals(Protocol.FIRST_CLIENT_ID, registry.register("alex", "a").get().getId());
        assertEquals(Protocol.FIRST_CLIENT_ID + 1, registry.register("bea", "b").get().getId());
        assertEquals(2, registry.size());
    }

    @Test
    void duplicateNamesAreRejectedIgnoringCase() {
        ClientRegistry registry = new ClientRegistry();
        assertTrue(registry.register("alex", "a").isPresent());
        assertTrue(registry.register("ALEX", "b").isEmpty());
        assertTrue(registry.isNameTaken("Alex"));
        assertEquals(1, registry.size());
    }

    @Test
    void removeFreesTheNameAndIdsAreNotReused() {
        ClientRegistry registry = new ClientRegistry();
        ClientInfo first = registry.register("alex", "a").get();
        assertTrue(registry.remove(first.getId()).isPresent());
        assertTrue(registry.remove(first.getId()).isEmpty());     // removing more than once is okay
        assertFalse(registry.find(first.getId()).isPresent());
        ClientInfo again = registry.register("alex", "a").get();
        assertTrue(again.getId() > first.getId());
    }

    @Test
    void snapshotIsACopy() {
        ClientRegistry registry = new ClientRegistry();
        registry.register("alex", "a");
        List<ClientInfo> copy = registry.snapshot();
        registry.register("bea", "b");
        assertEquals(1, copy.size());
        assertEquals(2, registry.snapshot().size());
    }

    @Test
    void manyThreadsRegisteringDistinctNamesGetUniqueIds() throws Exception {
        final int threads = 32;
        final int perThread = 50;
        ClientRegistry registry = new ClientRegistry();
        Set<Integer> ids = ConcurrentHashMap.newKeySet();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        for (int t = 0; t < threads; t++) {
            final int thread = t;
            pool.execute(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    return;
                }
                for (int i = 0; i < perThread; i++) {
                    registry.register("p" + thread + "_" + i, "x").ifPresent(c -> ids.add(c.getId()));
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        assertEquals(threads * perThread, registry.size());
        assertEquals(threads * perThread, ids.size());     // no id was handed out twice
    }

    @Test
    void onlyOneThreadWinsARaceForTheSameName() throws Exception {
        final int threads = 48;
        ClientRegistry registry = new ClientRegistry();
        AtomicInteger winners = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        for (int t = 0; t < threads; t++) {
            pool.execute(() -> {
                ready.countDown();
                try {
                    go.await();
                } catch (InterruptedException e) {
                    return;
                }
                if (registry.register("alex", "x").isPresent()) {
                    winners.incrementAndGet();
                }
            });
        }
        ready.await();
        go.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        assertEquals(1, winners.get());          // this is the check-then-act race the lock prevents
        assertEquals(1, registry.size());
    }

    @Test
    void readersAndWritersTogetherNeverSeeABrokenView() throws Exception {
        ClientRegistry registry = new ClientRegistry();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        AtomicInteger problems = new AtomicInteger();
        for (int w = 0; w < 4; w++) {
            final int writer = w;
            pool.execute(() -> {
                for (int i = 0; i < 500; i++) {
                    registry.register("w" + writer + "_" + i, "x").ifPresent(c -> registry.remove(c.getId()));
                }
            });
        }
        for (int r = 0; r < 4; r++) {
            pool.execute(() -> {
                for (int i = 0; i < 500; i++) {
                    try {
                        List<ClientInfo> copy = registry.snapshot();  // iterating a copy should never throw
                        Set<Integer> seen = new HashSet<>();
                        for (ClientInfo c : copy) {
                            if (!seen.add(c.getId())) {
                                problems.incrementAndGet();
                            }
                        }
                    } catch (RuntimeException e) {
                        problems.incrementAndGet();
                    }
                }
            });
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(20, TimeUnit.SECONDS));
        assertEquals(0, problems.get());
        assertEquals(0, registry.size());
    }
}
