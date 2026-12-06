# consistent-hash-ring

![CI](https://github.com/Ferysuryanta/consistent-hash-ring/actions/workflows/ci.yml/badge.svg)

Thread-safe consistent hash ring for Java 17+ with virtual nodes. Zero runtime dependencies.

## Installation

Available through [JitPack](https://jitpack.io/#Ferysuryanta/consistent-hash-ring).

**Maven**

```xml
<repositories>
  <repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>

<dependency>
  <groupId>com.github.Ferysuryanta</groupId>
  <artifactId>consistent-hash-ring</artifactId>
  <version>v0.1.1</version>
</dependency>
```

**Gradle**

```groovy
repositories { maven { url 'https://jitpack.io' } }
dependencies { implementation 'com.github.Ferysuryanta:consistent-hash-ring:v0.1.1' }
```

## Usage

```java
ConsistentHashRing<String> ring = new ConsistentHashRing<>(100);
ring.addNodes(List.of("cache-1", "cache-2", "cache-3"));

String owner = ring.getNode("user:42");               // lock-free
List<String> replicas = ring.getNodes("user:42", 2);  // owner + next distinct node
ring.removeNode("cache-2");                           // only cache-2's keys move
```

Nodes are identified by their `toString()` value, which must be unique and stable.
Two nodes with the same string form are treated as the same node.

## Concurrency design

| Operation                                    | Cost             | Locking                          |
|----------------------------------------------|------------------|----------------------------------|
| `getNode`, `getNodes`, `size`, `nodes`       | O(log(N·V))      | none (reads one immutable snapshot) |
| `addNode(s)`, `removeNode`                   | O(N·V·log(N·V))  | writers serialized               |

N is the number of nodes and V the number of virtual nodes per node.

* The ring is an immutable snapshot behind a `volatile` field (copy-on-write).
  A reader sees one consistent ring, never a half-updated one.
* `addNodes` is atomic: readers see none or all of the batch.
* The ring is a pure function of the node set: insertion order and hash
  collisions never change the result.
* Best when nodes change rarely and lookups are frequent. If nodes change very
  often or the ring is very large, the cost of rebuilding the snapshot on every
  write can outweigh the benefit of lock-free reads.

## Tests

`mvn test` runs 17 tests: 12 functional tests and 5 concurrency tests
(lost-update detection, exactly-once add/remove under contention, readers during
node churn, and batch atomicity). Removing the write lock makes the concurrency
suite fail.

## License

[MIT](LICENSE)
