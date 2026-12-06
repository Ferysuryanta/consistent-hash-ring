# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- `CONTRIBUTING.md` and this changelog.

## [0.1.1] - 2026-12-06

First public release, available through [JitPack](https://jitpack.io/#Ferysuryanta/consistent-hash-ring).

### Added

- `ConsistentHashRing`: a thread-safe consistent hash ring with virtual nodes.
- Lock-free reads (`getNode`, `getNodes`, `size`, `nodes`, `containsNode`) backed by an
  immutable snapshot published through a `volatile` field.
- Copy-on-write updates with serialized writers (`addNode`, `addNodes`, `removeNode`).
- Atomic batch insertion: `addNodes` is visible to readers as none or all of the batch.
- `getNodes(key, count)` returns distinct nodes, starting with the owner, for replication.
- `HashFunction` interface with a default SHA-256 based implementation.
- Deterministic ring: the result depends only on the set of nodes, not on insertion order
  or hash collisions.
- 17 tests: 12 functional and 5 concurrency tests (lost updates, exactly-once add/remove,
  readers during node churn, batch atomicity).
- GitHub Actions CI on Java 17 and 21, and JitPack configuration for JDK 21.

### Fixed

- Pinned `maven-compiler-plugin` to 3.13.0 so JitPack builds with `release` 17
  (the default plugin version on JitPack rejected the compiler options).

### Notes

- The `v0.1.0` tag was removed because its JitPack build failed. Use `v0.1.1` or later.

[Unreleased]: https://github.com/Ferysuryanta/consistent-hash-ring/compare/v0.1.1...HEAD
[0.1.1]: https://github.com/Ferysuryanta/consistent-hash-ring/releases/tag/v0.1.1
