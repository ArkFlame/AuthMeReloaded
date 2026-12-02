# Integration log

Each entry: workstream, commit, merge result, verification command, result.

## Baseline

- `master` at commit that introduces this file.
- `mvn -o -DskipTests install` on JDK 25: authme-api/core/tools/spigot-1.8 build; authme-velocity
  requires JDK 25 (available at `/usr/lib/jvm/zulu25-ca-amd64`).
- Full baseline test run: TBD (recorded before the first merge).

## Merges

Merged workstreams and their merge hashes are listed in [registry.md](registry.md).

## Baseline verification (before any merge)

Command: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true`
Result: BUILD SUCCESS, all eight modules; authme-core 122 tests in its surefire summary, zero failures/errors.
Log: `/run/media/linsaftw/SDD/GitHub/ArkFlame/baseline-tests.log`.

## Batch 1 (merged before WS-30 review)

Merged: 01, 03, 04, 05, 07, 08, 09, 10, 13, 16, 17, 18, 20, 21, 22, 23.
Scoped verification:
- core security/platform/proxy/util/task: PASS (`integration-batch1.log`, CORE_EXIT=0).
- authme-bungee: PASS, BUILD SUCCESS.
- authme-spigot: PASS, 125 tests, BUILD SUCCESS.
- core full suite after command merge: `integration-core.log` (recorded below).

## Batch 2 (settings, kernel, services, docs, audit)

Merged: 02 (settings), 14 (service core), 19 (kernel), 28 (docs), 31 (test audit).
Verification:
- authme-core full suite before batch 2: 1810 tests, 58 skipped, PASS (`integration-core.log`).
- service core scoped: 137 tests, PASS (exit 0).
- A concurrent full-core run (`integration-core2.log`) failed with NoClassDefFoundError because two Maven
  processes shared authme-core/target; rerun serially is the authoritative check (`integration-core3.log`).
- Read-only test audit merged at `.agents/audits/ws-31-tests.md` (414 test classes, 30 actions).

Authoritative serial core run: 1827 tests, 0 failures, 0 errors, 58 skipped, BUILD SUCCESS (`integration-core3.log`, CORE3_EXIT=0).

## Batch 3: second passes and wave 3

Merged: 11, 06, 24, 26, 27, 36, 40, 42, 29 (audit), 33, 15, 25, 38, 39, 30 (review), 43, 32, 41, 37.

- Full core after wave-2 merges: 1861 tests, 1 error (`AuthMeInitializationTest`), because WS-15 replaced injectable constructors in `DialogStateService` and `PreJoinDialogService` without `@Inject`. Fixed in `11d83ed75`; `AuthMeInitializationTest` 7/7 pass.
- WS-43 redo commit `9099b1527`; `ExpiringSetTest` overlap with WS-38 dedup resolved in `59e0ba4ee` plus `f51a9e8e3`; expiring suite 27/27 pass.
- WS-32 rebased to `8fbc5b00e`, data suite 143/143 pass. WS-37 rebased to `1b9f29425`, process/security 289 pass, 58 skipped.
- WS-25 tools: JDK 25 module test exit 0; default JDK 21 cannot read the pre-existing Java 25 Velocity class.
- WS-30 review found two P2 defects: Hikari extension SQLException swallowed, and stale `cachedAuth` in async password change. Both assigned to WS-49 and WS-52.
- WS-53 restores nullable public event constructors in `authme-api`; API 55 tests pass.
- Post-batch-3 core run: 1873 tests, 0 failures, 0 errors, 58 skipped, BUILD SUCCESS (`integration-core5.log`).

## Batch 4: wave-3 reliability, config, limbo and API fixes

Merged in this order (merge hashes on `master`):
53 `c88035142`, 47 `44570c7b7`, 52 `8fc84c5ff`, 49 `fc10261cb`, 44 `1abb15757`, 51 `7ac134912`,
55 `a813f3f46`, 59 `09dceb46f`, 45 `919ef3d17`, 46 `3f16f6d98`, 48 `4212b1c5d`, 61 `6ff67c20b`.

- One-line evidence: TOTP replay cache (47), stale-password cache fix (52) and datasource reliability (49)
  merged cleanly; limbo persistence (46) kept the existing file format; event constructors accept null
  again (53) without signature changes; deterministic init (51) and console buffering (44) stayed scoped.
- An interim core run was red: 1921 tests, 2 errors in `SessionServicePendingPremiumTest` (null session
  timeout property) in `integration-core6.log`; fixed by `21f21f58b` (`fix(service): tolerate absent
  session settings in SessionService`) before the authoritative run below. No test was deleted.

## Batch 5: final behavior, listeners, tests and command dispatch

Merged in this order (merge hashes on `master`):
50 `c21cddf6f`, 57 `5373373eb`, 58 `c95e5d5e3`, 60 `a6f5e4962`, 54 `c71ef3d89`, 56 `a2a038779`.

- One-line evidence: bounded locale caches and safer fallbacks (57), listener CPU/allocation and event
  edge cases (58), sleep-free/flake-free tests (60), leaner command lookup with non-fatal duplicate
  labels (54), and bounded service caches (56); all merged without conflicts.
- Authoritative core run after batch 5: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -pl authme-core`
  → 1947 tests, 0 failures, 0 errors, 58 skipped, BUILD SUCCESS (`integration-core7.log`).
- Proxy run complete: `mvn -o test -pl authme-bungee,authme-spigot,authme-velocity -am` → Bungee 53,
  Velocity 71, Spigot 127 tests, all zero failures/errors, BUILD SUCCESS (`integration-proxy2.log`).
- Full reactor after batch 5 at `master` `a2a038779`: `mvn -o test` on JDK 25 → all eight modules
  SUCCESS; API 55, core 1963, Bungee 53, Velocity 71, Spigot 127 tests, 0 failures/errors,
  58 skipped in core (`integration-full1.log`). This is the green reactor that earns `verified`.

## Later merges (after the green reactor)

These landed between 01:22 and 01:27 -0300, after `integration-full1.log` (01:19):
76 `2aa21c750` (proxy HMAC), 64 `d141aa5b5` (Spigot platform), 75 `f58dbb765` (verification semantics),
62 `5f9fc0b3a` (data auth cache), 66 `45ac44e4f` (AuthMe reload), 73 `4d54d8a08` (API deep pass).

- Status `merged`, not `verified`: no post-merge reactor log exists at this snapshot
  (`master` `4d54d8a08`). Tests for these six merges remain pending; do not claim them as run.
- Only WS-77 still has an unmerged branch commit with no report; WS-63 was merged at `1a0eac270`
  (verified by the final reactor) and is not outstanding.

Log files live under `/run/media/linsaftw/SDD/GitHub/ArkFlame/` (outside the worktrees).

## Final reactor: `integration-final2.log` (authoritative)

- `master` = `f9a7e72fe` (WS-112, 2026-12-01 02:41 -0300); the WS-112 fixes landed before this run.
- Command: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true`
- Result: exit 0, BUILD SUCCESS, 56.792 s; all eight reactor modules SUCCESS; 0 failures and 0 errors.
- Module test counts: API 59, core 2147 (58 skipped), Bungee 63, Velocity 81, Spigot 138; other
  modules have no tests. Total 2488 tests.
- Log: `/run/media/linsaftw/SDD/GitHub/ArkFlame/integration-final2.log`.
- This run supersedes `integration-full1.log` and earns `verified` for every merged workstream,
  including the six merges that followed the earlier green reactor.

History of the first final run (not authoritative): `integration-final.log` at `master` `646ff72ab`
was BUILD FAILURE in 35.541 s: core 2146 tests, 2 failures and 8 errors in
`AuthMeInitializationTest`, `ClassesConsistencyTest` and `WalkFlySpeedRestoreTypeTest`. WS-112
(`f9a7e72fe`) fixed the four causes:
1. duplicate `PlayerCache` registration in `AuthMeInitializationTest` removed;
2. stale initialization exception expectation replaced with normal completion;
3. `AuthMe.shutdownDrainWaitMillis` made `private final` (reported by `ClassesConsistencyTest`);
4. null `LOG_LEVEL` guarded to `LogLevel.INFO` in `ConsoleLogger` (null log-level NPE).
Focused WS-112 core tests were green (30 + 7 tests, 0 failures/errors); the authoritative evidence is
the full final reactor above. No test was deleted.

## Final reactor: `integration-final3.log` (authoritative)

- Code state = `5d4ddf8cd` (WS-118 merge, 2026-12-01 03:13 -0300). The WS-113 docs refresh and the
  WS-114..WS-118 fixes landed before the run.
- The only changes after the reactor are docs reports: WS-119 fast-forward merged at `5b6ce72a1`
  (registry, sessions, integration and remaster docs) and the WS-77 audit report merged at `8e08421e6`
  (`.agents/reports/ws-77.md` only), plus registry wording corrections. No code, tests or poms
  changed, so `FINAL3_EXIT=0` still applies.
- Command: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true`
- Result: `FINAL3_EXIT=0`, exit 0, BUILD SUCCESS, 53.623 s; all eight reactor modules SUCCESS;
  0 failures and 0 errors.
- Module test counts: API 59, core 2155 (58 skipped), Bungee 63, Velocity 81, Spigot 139; the root,
  Tools and Spigot-1.8 modules have no tests. Total 2497 tests.
- Log: `/run/media/linsaftw/SDD/GitHub/ArkFlame/integration-final3.log`.
- This run supersedes `integration-final2.log` and earns `verified` for every workstream merged through
  `5d4ddf8cd`, including WS-113..WS-118. WS-114 corrected the WS-111 docs drift; WS-115 fixed join
  reconnect against a stale quit marker; WS-116 closed the limbo-write and verification-code races;
  WS-117 moved backup feedback to the main thread; WS-118 kept the logger alive until core disable.
- WS-119 and WS-77 are docs-only: no tests were run for them, and the reactor evidence above is for the
  unchanged code state `5d4ddf8cd` that current `master` still carries.

## Final reactor: `integration-final4.log` (authoritative)

- Code state `fe5c39dfe` (WS-157 merge, 2026-12-01 10:28 -0300). All WS-120..WS-157 merges landed
  before the run; later commits (WS-158) are docs-only and leave this code state unchanged.
- Command: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true`
- Result: `FINAL4_EXIT=0`, exit 0, BUILD SUCCESS, total time 01:39; all eight reactor modules SUCCESS;
  0 failures and 0 errors.
- Module test counts: API 59, core 2,248 (58 skipped), Bungee 68, Velocity 84, Spigot 157 —
  2,616 tests total; the root, Tools and Spigot-1.8 modules have no tests.
- Log: `/run/media/linsaftw/SDD/GitHub/ArkFlame/integration-final4.log`.
- This supersedes `integration-final3.log` and is the final verification for every merged workstream.
- WS-155 is merged but partial: the geoip2 exclusions shipped, while the googleauth HTTP exclusion is
  BLOCKED because TOTP QR generation calls `URIBuilder`; the changes do not affect this reactor.

## Fresh reactor: `integration-final14.log` (current)

- Code state `d316d0e6fe8bbe29e518853d614a67d2bc76b299` (`d316d0e6f`, merge of WS-232). All
  WS-229..WS-232 merges landed before the run; WS-229 is the converter batch path, WS-230/232 are
  test-only dedup, and the WS-233 docs-only finalization inherits this evidence.
- Command: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true`
- Result: `FINAL14_EXIT=0`, exit 0, BUILD SUCCESS, total time 01:02 min; all eight reactor projects
  SUCCESS; 0 failures and 0 errors.
- Module test counts: API 61, Core 2,365 (58 skipped), Bungee 76, Velocity 90, Tools 29, Spigot 182
  — 2,803 tests total; the root and Spigot-1.8 modules have no tests. Spigot `PackagingTest` ran
  because a packaged jar existed, hence 58 skips.
- Log: `/run/media/linsaftw/SDD/GitHub/ArkFlame/integration-final14.log`.
- Package verification: `package-final14.log`, `PKG14_EXIT=0`; the shaded Spigot jar is 27,098,443 B
  with `Multi-Release: true` and `Implementation-Version: 6.0.2-SNAPSHOT`, and still bundles relocated
  ConfigMe/Hikari/SLF4J, the SQLite/JDBC drivers, bcprov/Argon2 and geoip2, with zero
  JUnit/Mockito/Hamcrest classes.
- Wave summary: converter batching through a shared `saveAuthBatch` (WS-229), shared proxy test
  fixtures (WS-230), shared public `ProxyConfiguration` for Bungee/Velocity (WS-231) and core test
  dedup (WS-232) — measured by removed duplicate SQL/fixtures/config and batched DB writes.

## Prior reactor: `integration-final13.log`

- Code state `cd0970a9b5131172e9fe0fcfd2dce9f6337b0c16` (fast-forward of WS-227 from `ab0880829`).
  All WS-217..WS-227 merges landed before the run; WS-218 was blocked with no code, WS-219/223/224
  are report-only, and the WS-228 docs-only finalization inherits this evidence.
- Command: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true`
- Result: `FINAL13_EXIT=0`, exit 0, BUILD SUCCESS, total time 01:06 min; all eight reactor projects
  SUCCESS; 0 failures and 0 errors.
- Module test counts: API 61, Core 2,353 (58 skipped), Bungee 75, Velocity 89, Tools 29, Spigot 182
  (1 skipped) — 2,789 tests total; the root and Spigot-1.8 modules have no tests.
- Log: `/run/media/linsaftw/SDD/GitHub/ArkFlame/integration-final13.log`.
- Package verification: `package-final13.log`, `PKG13_EXIT=0`; the shaded Spigot jar is 27,088,934 B
  with `Multi-Release: true` and `Implementation-Version: 6.0.2-SNAPSHOT`, and still bundles relocated
  ConfigMe/Hikari/SLF4J, the SQLite/MySQL/MariaDB/PostgreSQL drivers, bcprov and geoip2, with zero
  JUnit/Mockito/Hamcrest classes.
- Wave summary: test dedup (WS-217), SQLite read concurrency (WS-220), tools fixes (WS-221), Bungee
  tab completion (WS-222), single-source wire/codec dedup (WS-225), simplification removals (WS-226)
  and allocation fixes (WS-227) — leanness measured by removed duplication and hot-path work.

## Prior reactor: `integration-final12.log`

- Code state `7d73d43463345c4c42538c4d1d33428685fac9c1` (test-only fix on top of the WS-210 merge
  `e9d37449d`). All WS-186..WS-215 merges landed before the run; WS-194 and WS-195 were stopped at
  the 8-worker cap with no commits, and the WS-216 docs-only finalization inherits this evidence.
- Command: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true`
- Result: `FINAL12_EXIT=0`, exit 0, BUILD SUCCESS, total time 01:19 min; all eight reactor projects
  SUCCESS; 0 failures and 0 errors.
- Module test counts: API 61, Core 2,350 (58 skipped), Bungee 72, Velocity 89, Tools 23, Spigot 182
  (1 skipped) — 2,777 tests total; the root and Spigot-1.8 modules have no tests.
- Log: `/run/media/linsaftw/SDD/GitHub/ArkFlame/integration-final12.log`.
- Package verification: `package-final12.log`, `PKG12_EXIT=0`; the shaded Spigot jar still bundles
  relocated ConfigMe/Hikari/SLF4J, the SQLite/MySQL/MariaDB/PostgreSQL drivers, bcprov and geoip2,
  and no test libraries.
- Final11 regression history: `integration-final11.log` on `e9d37449d` failed with 2 Core errors in
  `DistributedFilesPersistenceHandlerTest` because WS-210's defensive `LimboPlayer.getLocation()`
  clone hit a mocked `Location.clone()` returning null; the test helper now returns a real `Location`
  (`7d73d4346`, test-only), then final12 was green.
- Wave summary: read-only audits WS-186..193, 205..209 drove the fixes WS-196..204 and WS-210..215
  (TOTP QR exfiltration removed, command tab completion, copy-on-write auth caches, shutdown quit-save
  executor, NOCASE SQLite email index, listener ordering, message caches, API contract restorations,
  Spigot teleport/Folia shutdown fixes, tools JUnit suite, config migration); WS-203 cleaned up runtime
  findings from the stopped WS-194.

## Prior reactor: `integration-final10.log`

- Code state `fdc1c9c6bdc5f06207ca1eebc36e0c9fb911b1c6` (WS-184 fast-forward). All WS-171..WS-184
  merges landed before the run; WS-175 and WS-164 were never opened, and the historical WS-185
  docs-only finalization inherited this evidence.
- Command: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true`
- Result: `FINAL10_EXIT=0`, exit 0, BUILD SUCCESS, total time 01:05 min; all eight reactor projects
  SUCCESS; 0 failures and 0 errors.
- Module test counts: API 59, Core 2,276 (58 skipped), Bungee 72, Velocity 89, Spigot 168 (0
  skipped) — 2,664 tests total; the root, Tools and Spigot-1.8 modules have no tests.
- Log: `/run/media/linsaftw/SDD/GitHub/ArkFlame/integration-final10.log`.
- Package verification: `package-final10.log`, `PKG10_EXIT=0`; the shaded Spigot jar still bundles
  relocated ConfigMe/Hikari/SLF4J, the SQLite/MySQL/MariaDB/PostgreSQL drivers, bcprov and geoip2,
  and no test libraries.
- Wave summary: read-only audits WS-171/172/178/179/180 drove the trust and packaging fixes
  WS-173/174/177/181/182/183/184; WS-176 deduplicated the command test fixtures.

## Prior code-state reactor: `integration-final7.log`

- HEAD `f8209173e` (docs-only after code snapshot `115639860`).
- Command: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true`
- Result: BUILD SUCCESS, total time 56.372 s; all eight reactor projects SUCCESS; 0 failures and
  0 errors.
- Module test counts: API 59, core 2,271 (58 skipped), Bungee 68, Velocity 84, Spigot 157 —
  2,639 tests total; the root, Tools and Spigot-1.8 modules have no tests.
- Log: `/run/media/linsaftw/SDD/GitHub/ArkFlame/integration-final7.log`.
- The stale `authme-core/target/surefire-reports/TEST-JUnit Jupiter.xml` from a prior concurrent
  build was removed; fresh Surefire XML totals now match the log exactly (2,639 / 0 / 0 / 58).

## Prior code-state reactor: `integration-final6.log`

- Code state `115639860` (WS-169 merge, 2026-12-01 11:42 -0300). All WS-159..WS-169 merges landed
  before the run; WS-164 was never opened and later commits (WS-170) are docs-only.
- Command: `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true`
- Result: `FINAL6_EXIT=0`, exit 0, BUILD SUCCESS, total time 01:53; all eight reactor projects
  SUCCESS; 0 failures and 0 errors.
- Module test counts: API 59, core 2,271 (58 skipped), Bungee 68, Velocity 84, Spigot 157 —
  2,639 tests total; the root, Tools and Spigot-1.8 modules have no tests.
- Log: `/run/media/linsaftw/SDD/GitHub/ArkFlame/integration-final6.log`.
- This supersedes `integration-final4.log` and is the final verification for every merged workstream.
- WS-159 removed Apache HTTPClient from the TOTP QR path with a JDK-only URL builder; WS-160 and
  WS-161 cut test wall time; WS-162 is the read-only audit that drove WS-165..WS-169 (SQLite
  `updateOnQuit` lock, O(1) cache eviction, per-result-set column indexes, limbo write rejection,
  static/config state cleanup). WS-163 updated the binding agent contract only.
