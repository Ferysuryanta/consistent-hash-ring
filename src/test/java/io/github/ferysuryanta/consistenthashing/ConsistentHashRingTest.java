package io.github.ferysuryanta.consistenthashing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ConsistentHashRingTest {

    private static final int KEYS = 10_000;

    private static ConsistentHashRing<String> ringWith(String... nodes) {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(100);
        ring.addNodes(List.of(nodes));
        return ring;
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ConsistentHashRing<String>(0));
        assertThrows(NullPointerException.class, () -> new ConsistentHashRing<String>(1, null));
        ConsistentHashRing<String> ring = ringWith("A");
        assertThrows(NullPointerException.class, () -> ring.addNode(null));
        assertThrows(NullPointerException.class, () -> ring.getNode(null));
        assertThrows(IllegalArgumentException.class, () -> ring.getNodes("k", 0));
    }

    @Test
    void emptyRingThrows() {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(10);
        assertThrows(IllegalStateException.class, () -> ring.getNode("k"));
        assertThrows(IllegalStateException.class, () -> ring.getNodes("k", 2));
    }

    @Test
    void addAndRemoveReportPresence() {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(10);
        assertTrue(ring.addNode("A"));
        assertFalse(ring.addNode("A"));
        assertEquals(1, ring.size());
        assertTrue(ring.containsNode("A"));
        assertTrue(ring.removeNode("A"));
        assertFalse(ring.removeNode("A"));
        assertFalse(ring.removeNode(null));
        assertEquals(0, ring.size());
    }

    @Test
    void addNodesSkipsDuplicates() {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(10);
        assertEquals(2, ring.addNodes(List.of("A", "B", "A")));
        assertEquals(0, ring.addNodes(List.of("A", "B")));
    }

    @Test
    void sameKeyAlwaysMapsToSameNode() {
        ConsistentHashRing<String> ring = ringWith("A", "B", "C");
        String first = ring.getNode("user-42");
        for (int i = 0; i < 10; i++) {
            assertEquals(first, ring.getNode("user-42"));
        }
    }

    @Test
    void ringDoesNotDependOnInsertionOrder() {
        ConsistentHashRing<String> forward = new ConsistentHashRing<>(50);
        ConsistentHashRing<String> backward = new ConsistentHashRing<>(50);
        List<String> names = List.of("A", "B", "C", "D", "E");
        names.forEach(forward::addNode);
        for (int i = names.size() - 1; i >= 0; i--) {
            backward.addNode(names.get(i));
        }
        for (int i = 0; i < KEYS; i++) {
            assertEquals(forward.getNode("key-" + i), backward.getNode("key-" + i));
        }
    }

    @Test
    void hashCollisionsAreResolvedDeterministically() {
        HashFunction constant = value -> 7L; // every position collides
        ConsistentHashRing<String> one = new ConsistentHashRing<>(3, constant);
        ConsistentHashRing<String> two = new ConsistentHashRing<>(3, constant);
        one.addNode("A");
        one.addNode("B");
        two.addNode("B");
        two.addNode("A");
        assertEquals(one.getNode("x"), two.getNode("x"));
        assertEquals("A", one.getNode("x")); // smallest id wins
        one.removeNode("A");
        assertEquals("B", one.getNode("x")); // B takes over after A leaves
    }

    @Test
    void removingNodeOnlyMovesItsOwnKeys() {
        ConsistentHashRing<String> ring = ringWith("A", "B", "C", "D");
        Map<String, String> before = new HashMap<>();
        for (int i = 0; i < KEYS; i++) {
            before.put("key-" + i, ring.getNode("key-" + i));
        }
        ring.removeNode("B");
        for (Map.Entry<String, String> entry : before.entrySet()) {
            String after = ring.getNode(entry.getKey());
            assertNotEquals("B", after);
            if (!"B".equals(entry.getValue())) {
                assertEquals(entry.getValue(), after);
            }
        }
    }

    @Test
    void addingNodeOnlyMovesKeysToTheNewNode() {
        ConsistentHashRing<String> ring = ringWith("A", "B", "C");
        Map<String, String> before = new HashMap<>();
        for (int i = 0; i < KEYS; i++) {
            before.put("key-" + i, ring.getNode("key-" + i));
        }
        ring.addNode("D");
        int moved = 0;
        for (Map.Entry<String, String> entry : before.entrySet()) {
            String after = ring.getNode(entry.getKey());
            if (!after.equals(entry.getValue())) {
                assertEquals("D", after);
                moved++;
            }
        }
        assertTrue(moved > 0 && moved < KEYS / 2);
    }

    @Test
    void getNodesReturnsDistinctReplicasStartingWithOwner() {
        ConsistentHashRing<String> ring = ringWith("A", "B", "C", "D");
        for (int i = 0; i < 500; i++) {
            List<String> replicas = ring.getNodes("key-" + i, 3);
            assertEquals(3, replicas.size());
            assertEquals(3, new HashSet<>(replicas).size());
            assertEquals(ring.getNode("key-" + i), replicas.get(0));
        }
        assertEquals(4, ring.getNodes("k", 10).size()); // capped at ring size
    }

    @Test
    void loadIsReasonablyBalanced() {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(200);
        ring.addNodes(List.of("A", "B", "C", "D"));
        Map<String, Integer> counts = new HashMap<>();
        for (int i = 0; i < KEYS; i++) {
            counts.merge(ring.getNode("key-" + i), 1, Integer::sum);
        }
        for (String name : Set.of("A", "B", "C", "D")) {
            int count = counts.getOrDefault(name, 0);
            assertTrue(count > KEYS / 8 && count < KEYS * 3 / 8, name + " got " + count);
        }
    }

    @Test
    void nodesReturnsImmutableCopy() {
        ConsistentHashRing<String> ring = ringWith("B", "A");
        List<String> copy = ring.nodes();
        assertEquals(List.of("A", "B"), copy);
        assertThrows(UnsupportedOperationException.class, () -> copy.add("C"));
        ring.addNode("C");
        assertEquals(2, copy.size()); // earlier copy is unaffected
    }
}
