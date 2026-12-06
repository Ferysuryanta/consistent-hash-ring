# consistent-hash-ring
![CI](https://github.com/Ferysuryanta/consistent-hash-ring/actions/workflows/ci.yml/badge.svg)

Thread-safe consistent hash ring for Java 17+ with virtual nodes. Zero runtime dependencies.

```java
ConsistentHashRing<String> ring = new ConsistentHashRing<>(100);
ring.addNodes(List.of("cache-1", "cache-2", "cache-3"));

String owner = ring.getNode("user:42");            // lock-free
List<String> replicas = ring.getNodes("user:42", 2); // owner + next distinct node
ring.removeNode("cache-2");                         // only cache-2's keys move
```

## Concurrency design

| Operation | Cost | Locking |
|-----------|------|---------|
| `getNode`, `getNodes`, `size`, `nodes` | O(log(N·V)) | none (reads one immutable snapshot) |
| `addNode(s)`, `removeNode` | O(N·V·log(N·V)) | writers serialized |

* The ring is an immutable snapshot behind a `volatile` field (copy-on-write).
  A reader sees one consistent ring, never a half-updated one.
* `addNodes` is atomic: readers see none or all of the batch.
* The ring is a pure function of the node set: insertion order and hash
  collisions never change the result.
* Best when nodes change rarely and lookups are frequent.

## Tests

`mvn test` runs functional tests plus concurrency tests: lost-update detection,
exactly-once add/remove under contention, readers during node churn, and batch
atomicity. Removing the write lock makes the concurrency suite fail.
