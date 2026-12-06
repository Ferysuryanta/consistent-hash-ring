# Contributing to consistent-hash-ring

Thanks for your interest in improving this library! Bug reports, test cases,
documentation fixes and focused feature proposals are all welcome.

## Before you start

* **Bugs:** search the [existing issues](https://github.com/Ferysuryanta/consistent-hash-ring/issues)
  first. If the bug is new, open an issue with:
  * the library version and Java version,
  * a minimal code snippet or test that reproduces it,
  * what you expected and what happened instead.
* **Features:** open an issue to discuss the idea before writing code. This
  library aims to stay small, dependency-free and easy to reason about, so some
  proposals may be declined.
* **Questions:** open an issue or a discussion rather than emailing.

## Development setup

Requirements: JDK 17 or newer and Maven 3.9+.

```bash
git clone https://github.com/Ferysuryanta/consistent-hash-ring.git
cd consistent-hash-ring
mvn clean verify
```

`mvn clean verify` compiles the code, runs all tests and builds the sources and
Javadoc jars. It must pass before you open a pull request. CI runs the same
command on Java 17 and Java 21.

## Making a change

1. Fork the repository and create a branch from `main`
   (for example `fix/getnodes-empty-ring`).
2. Make your change together with tests.
3. Run `mvn clean verify` and make sure it passes with **no new Javadoc warnings**.
4. Commit with a short, descriptive message. This project uses
   [Conventional Commits](https://www.conventionalcommits.org/) prefixes:
   `feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `chore:`, `ci:`.
5. Open a pull request against `main` and describe what changed and why.
   Mark it as a draft until CI is green.
6. Add a line under **Unreleased** in [CHANGELOG.md](CHANGELOG.md).

## Design rules

The library is built around a few guarantees. Changes must keep them intact.

* **Reads are lock-free.** `getNode`, `getNodes`, `size`, `nodes` and
  `containsNode` read one immutable snapshot and never take a lock.
* **Writes are serialized and copy-on-write.** A write builds a new snapshot and
  publishes it with a single `volatile` write.
* **The ring is a pure function of the node set.** Insertion order and hash
  collisions must never change which node owns a key.
* **No runtime dependencies.** Only the JDK is allowed in `src/main`.
* **Public API is documented.** Every public class and method needs Javadoc with
  a description sentence (not only `@param` / `@return` tags).

## Testing guidelines

* Use JUnit 5. Put tests in the same package as the class under test.
* Every bug fix needs a test that fails without the fix.
* Concurrency tests must be reliable: use latches to start threads together, set
  `@Timeout`, and assert on observable guarantees instead of sleeping and hoping.
* When you change concurrency-related code, also check that your tests can catch
  a real bug: temporarily remove the synchronization (a mutation check) and
  confirm that at least one test fails. Restore it afterwards.
* Run the test suite several times locally; a test that passes only sometimes is
  a bug in the test.

## Code style

* Follow the style of the surrounding code (4-space indentation, braces on all
  blocks, no wildcard imports).
* Keep methods small and names descriptive.
* Prefer immutable data. Never expose internal mutable collections.

## Releasing (maintainer notes)

1. Make sure `main` is green in CI.
2. Set the version in `pom.xml` to the release version (for example `0.2.0`) and
   move the `Unreleased` entries in `CHANGELOG.md` under a new version heading.
3. Commit, push and wait for CI to pass.
4. Create and push the tag: `git tag v0.2.0 && git push origin v0.2.0`.
5. Create a GitHub Release for the tag.
6. Open [JitPack](https://jitpack.io/#Ferysuryanta/consistent-hash-ring) and
   confirm the build for the new tag is green.
7. Bump `pom.xml` to the next `-SNAPSHOT` version.

## License

By contributing you agree that your contributions are licensed under the
[MIT License](LICENSE).
