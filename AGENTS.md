# AuthMeRemastered — Shared Agent Contract

This repository is the lean, high-performance remaster of AuthMeReloaded. Every change must make the
code **smaller, clearer, faster, more memory-efficient or more reliable** without changing observable
behavior unless the change fixes a documented bug.

## Subagent model policy

- Every delegated worker is a Claude native subagent (Agent tool). OpenCode/DeepSeek workers are
  retired (user order 2026-12-02).
- At most 5 concurrent subagents. When one finishes, refill the slot, never above 5.
- The orchestrator owns integration, root/module POMs, merges to master and the full reactor.
- Each worker owns exactly one worktree on one `ws/<id>` branch; see `Worker rules` and
  [.agents/README.md](.agents/README.md).

## Build and test

| Purpose | Command |
|---|---|
| Full build, no tests | `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o -q -DskipTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true package` |
| Core tests | `mvn -o test -pl authme-core -Dtest='ClassA,ClassB'` |
| API tests | `mvn -o test -pl authme-api` |
| Proxy module tests | `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -pl authme-bungee,authme-spigot,authme-velocity -am` |
| One test class | `mvn -o test -pl authme-core -Dtest=ClassName -DfailIfNoTests=false` |
- Default modules compile with **Java 17 tooling, Java 8 bytecode** (`authme-api`, `authme-core`, `authme-tools`,
  `authme-spigot` base pass). Never use Java 18+ language or library APIs there.
  `authme-spigot-1.8`). Never use Java 18+ language or library APIs there.
- `authme-bungee` is Java 21 and the `authme-spigot` modern adapter pass is Java 21; `authme-velocity` is Java 25 and needs
  `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64`.
- Run only scoped, fast, deterministic Java tests. **No live server tests, no network, no long hash
  benchmarks.** Skip `-P skipLongHashTests` is implied by test selection.
- Never run `install`, `deploy`, `site`, or Javadoc generation in a worker worktree.
- Prefer `-o` (offline). Do not add or upgrade dependencies.

## Module map

```
authme-api        Public API and events (Java 17)
authme-core       Settings, data, datasource, commands, processes, security, listeners (Java 17)
authme-bungee     BungeeCord platform adapter (Java 21)
authme-spigot     Spigot 1.8.8 to modern Spigot/Paper/Folia (Java 8 base pass + Java 21 adapter pass, one jar)
authme-velocity   Velocity platform adapter (Java 25)
authme-tools      Standalone tools (converter, hash, etc.)
```

Key core packages under `authme-core/src/main/java/fr/xephi/authme/`:
`settings/`, `datasource/`, `data/`, `service/`, `process/`, `security/`, `command/`,
`listener/`, `platform/`, `proxy/`, `message/`, `permission/`, `util/`, `task/`, `initialization/`,
`mail/`, `output/`, `api/`.

## Worker rules

1. **Own your scope.** Edit only the files listed in your brief. Never edit files owned by another
   workstream, `pom.xml`, `AGENTS.md`, or `.agents/` unless the brief explicitly says so.
2. **One worktree.** Work only in the absolute worktree path given in your brief. Never modify the
   main checkout or another worktree.
3. **Commit your work** on your branch with a focused message when done. Do not push.
4. **No public API breaks.** Keep method names, signatures and behavior compatible unless fixing a
   bug. `authme-api` is consumed by third parties.
5. **Smallest fix for the root cause.** No rewrites for style, no reformatting untouched lines, no
   new frameworks, no new dependencies, no speculative abstractions.
6. **Performance claims need evidence** in the report: allocation removed, O(n²) → O(n), query
   removed, cache bounded, lock scope reduced, etc. Do not micro-optimize blindly.
7. **Reliability first.** Fix real defects (NPE, race, leak, swallowed exception, unbounded growth,
   resource not closed) before micro-optimizations. Add a focused regression test for each bug fix.
8. **Tests.** Keep existing tests passing. Add small JUnit 5 tests only for changed behavior.
   Deduplicate helpers instead of copying them. Do not delete a test unless it is proven redundant
   and its coverage is preserved.
9. **Settings changes** must remain backward compatible: old `config.yml` keys keep working through
   the migration service; document new keys in code and update the relevant docs when in scope.
10. **Report.** Finish with a `.agents/reports/<workstream>.md` file in your worktree containing:
    scope, what changed, evidence (commands + results), risks, and anything intentionally skipped.
    Then commit. Keep it under 40 lines.
11. **Stop** when the brief is complete. Do not chase unrelated improvements, do not delegate, do not
    start background jobs or watchers.
12. **Verify every hash.** Confirm each cited commit hash with `git cat-file -t <hash>` before
    reporting; never report an unverified hash.
13. **Scoped JUnit 5 only.** No live server tests, no network, no long benchmarks. Never run two Maven
    commands against the same checkout's `target/`, including the main checkout.
14. **Docs-only is not code verification.** A docs-only commit inherits the reactor evidence from
    `d316d0e6f` (`integration-final14.log`); it must not claim a new test run.

## Quality bar

- No new `TODO`/`FIXME`, no commented-out code, no unused imports/fields/methods after the change.
- No `e.printStackTrace()`, no swallowed exceptions; log with context or rethrow.
- Collections sized with initial capacity when the size is known; avoid needless copies.
- Avoid per-call regex compilation, repeated reflection, repeated config lookups in hot paths.
- Close every resource (try-with-resources); bound every cache and queue.
- Prefer `Map.computeIfAbsent`, `List.copyOf`, primitive collections/loops where they measurably help.
- Keep concurrency correct: volatile/atomics for cross-thread flags, no blocking calls on server
  threads, no leaked executors.

## Verification (orchestrator)

After merging: run module tests, then the full `mvn -o test` with JDK 25. Only a green reactor counts
as PASS. A worker's own test result is evidence for its scope, not for the whole build.

## Final verified state

- Code snapshot `d316d0e6fe8bbe29e518853d614a67d2bc76b299` (`d316d0e6f`), the merge of WS-232;
  earlier code baseline before the remaster is `8c586db9f`. `integration-final14.log` ran at this
  code state; the WS-233 docs-only finalization (`ws/233-final-docs`) inherits it.
- Authoritative reactor `integration-final14.log` in the repository parent
  (`/run/media/linsaftw/SDD/GitHub/ArkFlame/`) covers 8 reactor projects (root aggregator + 7
  modules): 2,803 tests, 0 failures, 0 errors, 58 skipped, all projects SUCCESS, `FINAL14_EXIT=0`,
  BUILD SUCCESS in 01:02 min. Per module: API 61, Core 2,365 (58 skipped), Bungee 76, Velocity 90,
  Tools 29, Spigot 182; root and Spigot-1.8 have no tests. Spigot `PackagingTest` ran because a
  packaged jar existed, hence 58 skips.
- Final11 regression (prior wave): `integration-final11.log` on `e9d37449d` failed with 2 Core errors
  in `DistributedFilesPersistenceHandlerTest` because WS-210's defensive `LimboPlayer.getLocation()`
  clone hit a mocked `Location.clone()` returning null; the test helper now returns a real
  `Location` (`7d73d4346`, test-only), after which final12 was green.
- Final metrics vs baseline `8c586db9f`: 475 commits; 949 files changed, +39,960/−5,714; 551 main
  Java files (baseline 544) with 55,223 lines (baseline 47,813); 533 test Java files (baseline 414)
  with 62,734 lines. Prior final13: 2,789 tests, 58 skips, 54,953 main LOC; main grew +270 net in
  this wave (WS-229 batch path +371, WS-231 shared config −101; WS-230/232 changed tests only).
  Raw main LOC is still above baseline, so the leanness claim rests on removed duplication, shared
  config/test fixtures, batched DB writes, SQLite concurrent reads and reliability fixes — not on
  raw LOC.
- Package verification on the final code state: `package-final14.log` with `PKG14_EXIT=0`; the shaded
  Spigot jar is 27,098,443 B, `Multi-Release: true`, `Implementation-Version: 6.0.2-SNAPSHOT`, and
  still bundles relocated ConfigMe/Hikari/SLF4J, the SQLite/JDBC drivers, bcprov/Argon2 and geoip2,
  with zero JUnit/Mockito/Hamcrest classes.
- A docs-only commit does not re-run tests and must say so; it inherits this evidence unchanged.
- Verification checklist for these claims:
  [.agents/skills/remaster-verification/SKILL.md](.agents/skills/remaster-verification/SKILL.md).
