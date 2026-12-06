package io.github.ferysuryanta.consistenthashing;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * A thread-safe consistent hash ring with virtual nodes.
 *
 * <h2>Concurrency design</h2>
 * <ul>
 * <li><b>Reads are lock-free.</b> The whole ring lives in one immutable
 * {@code Snapshot} that is published through a {@code volatile} field. A lookup
 * reads that field once and then works on a private, never-changing view, so it
 * always sees one consistent state of the ring and never blocks.</li>
 * <li><b>Writes are serialized</b> by a lock. A write builds a completely new
 * snapshot and publishes it with a single volatile write (copy-on-write).</li>
 * <li><b>The ring is a pure function of the node set.</b> It is always rebuilt
 * from the nodes in sorted id order, so the result does not depend on the
 * order in which nodes were added, and hash collisions are resolved the same
 * way every time.</li>
 * </ul>
 *
 * <p>This trades write cost for read speed: a write is O(N * V * log(N * V)),
 * a read is O(log(N * V)) (N nodes, V virtual nodes per node). That is the
 * right trade-off when nodes change rarely and lookups are frequent, which is
 * the normal use of consistent hashing.</p>
 *
 * <p>Nodes are identified by their {@link Object#toString()} value, which must
 * be unique and stable. Two nodes with the same string form are treated as the
 * same node.</p>
 *
 * @param <T> the node type
 */
public final class ConsistentHashRing<T> {

    private final int virtualNodes;
    private final HashFunction hashFunction;
    private final Object writeLock = new Object();
    private volatile Snapshot<T> snapshot = new Snapshot<>(Collections.emptyNavigableMap(), Collections.emptyNavigableMap());

    /**
     * Creates a ring that uses SHA-256 based hashing.
     *
     * @param virtualNodes positions each node occupies on the ring (at least 1)
     * @throws IllegalArgumentException if {@code virtualNodes} is less than 1
     */
    public ConsistentHashRing(int virtualNodes) {
        this(virtualNodes, HashFunction.sha256());
    }

    /**
     * Creates a ring with a custom hash function.
     *
     * @param virtualNodes positions each node occupies on the ring (at least 1)
     * @param hashFunction deterministic, thread-safe hash function
     * @throws IllegalArgumentException if {@code virtualNodes} is less than 1
     * @throws NullPointerException if {@code hashFunction} is null
     */
    public ConsistentHashRing(int virtualNodes, HashFunction hashFunction) {
        if (virtualNodes < 1) {
            throw new IllegalArgumentException("virtualNodes must be at least 1");
        }
        this.virtualNodes = virtualNodes;
        this.hashFunction = Objects.requireNonNull(hashFunction, "hashFunction must not be null");
    }

    /**
     * Adds a node.
     *
     * @param node the node to add
     * @return {@code true} if added, {@code false} if already present
     * @throws NullPointerException if {@code node} is null
     */
    public boolean addNode(T node) {
        return addNodes(Collections.singleton(node)) == 1;
    }

    /**
     * Adds several nodes atomically with a single rebuild. Readers see either
     * none or all of the new nodes.
     *
     * @param newNodes the nodes to add
     * @return how many were actually added (duplicates are skipped)
     * @throws NullPointerException if the collection or any element is null
     */
    public int addNodes(Collection<? extends T> newNodes) {
        Objects.requireNonNull(newNodes, "newNodes must not be null");
        synchronized (writeLock) {
            NavigableMap<String, T> updated = new TreeMap<>(snapshot.nodesById);
            int added = 0;
            for (T node : newNodes) {
                Objects.requireNonNull(node, "node must not be null");
                if (updated.putIfAbsent(node.toString(), node) == null) {
                    added++;
                }
            }
            if (added > 0) {
                snapshot = build(updated);
            }
            return added;
        }
    }

    /**
     * Removes a node. Its keys move to the next nodes on the ring.
     *
     * @param node the node to remove
     * @return {@code true} if removed, {@code false} if it was not present
     */
    public boolean removeNode(T node) {
        if (node == null) {
            return false;
        }
        synchronized (writeLock) {
            NavigableMap<String, T> updated = new TreeMap<>(snapshot.nodesById);
            if (updated.remove(node.toString()) == null) {
                return false;
            }
            snapshot = build(updated);
            return true;
        }
    }

    /**
     * Finds the node that owns a key. Lock-free.
     *
     * @param key the key to look up
     * @return the owning node
     * @throws NullPointerException if {@code key} is null
     * @throws IllegalStateException if the ring has no nodes
     */
    public T getNode(String key) {
        Objects.requireNonNull(key, "key must not be null");
        Snapshot<T> current = snapshot;
        if (current.ring.isEmpty()) {
            throw new IllegalStateException("The ring has no nodes");
        }
        Map.Entry<Long, T> entry = current.ring.ceilingEntry(hashFunction.hash(key));
        return (entry != null ? entry : current.ring.firstEntry()).getValue();
    }

    /**
     * Returns up to {@code count} distinct nodes for a key, walking clockwise
     * from the key's position. The first element is the same as
     * {@link #getNode(String)}. Useful for replication. Lock-free, and all
     * results come from one consistent snapshot.
     *
     * @param key the key to look up
     * @param count how many distinct nodes are wanted
     * @return at most {@code count} distinct nodes (fewer if the ring is smaller)
     * @throws NullPointerException if {@code key} is null
     * @throws IllegalArgumentException if {@code count} is less than 1
     * @throws IllegalStateException if the ring has no nodes
     */
    public List<T> getNodes(String key, int count) {
        Objects.requireNonNull(key, "key must not be null");
        if (count < 1) {
            throw new IllegalArgumentException("count must be at least 1");
        }
        Snapshot<T> current = snapshot;
        if (current.ring.isEmpty()) {
            throw new IllegalStateException("The ring has no nodes");
        }
        int wanted = Math.min(count, current.nodesById.size());
        long position = hashFunction.hash(key);
        Set<T> result = new LinkedHashSet<>();
        collect(current.ring.tailMap(position, true).values(), result, wanted);
        collect(current.ring.headMap(position, false).values(), result, wanted);
        return new ArrayList<>(result);
    }

    /**
     * Returns the number of nodes currently on the ring.
     *
     * @return the number of nodes
     */
    public int size() {
        return snapshot.nodesById.size();
    }

    /**
     * Checks whether a node is currently on the ring.
     *
     * @param node the node to check
     * @return {@code true} if the node is on the ring
     */
    public boolean containsNode(T node) {
        return node != null && snapshot.nodesById.containsKey(node.toString());
    }

    /**
     * Returns the nodes currently on the ring.
     *
     * @return an immutable point-in-time copy of the nodes, in id order
     */
    public List<T> nodes() {
        return List.copyOf(snapshot.nodesById.values());
    }

    private static <T> void collect(Collection<T> source, Set<T> target, int wanted) {
        for (T node : source) {
            if (target.size() >= wanted) {
                return;
            }
            target.add(node);
        }
    }

    private Snapshot<T> build(NavigableMap<String, T> nodesById) {
        NavigableMap<Long, T> ring = new TreeMap<>();
        for (Map.Entry<String, T> entry : nodesById.entrySet()) {
            for (int i = 0; i < virtualNodes; i++) {
                // Sorted id order + putIfAbsent => collisions resolve identically every time.
                ring.putIfAbsent(hashFunction.hash(entry.getKey() + "#" + i), entry.getValue());
            }
        }
        return new Snapshot<>(Collections.unmodifiableNavigableMap(ring), Collections.unmodifiableNavigableMap(nodesById));
    }

    /** Immutable view of the ring; safely published through a volatile field. */
    private static final class Snapshot<T> {
        private final NavigableMap<Long, T> ring;
        private final NavigableMap<String, T> nodesById;

        private Snapshot(NavigableMap<Long, T> ring, NavigableMap<String, T> nodesById) {
            this.ring = ring;
            this.nodesById = nodesById;
        }
    }
}
