# Integration log

Each entry: workstream, commit, merge result, verification command, result.

## Baseline

- `master` at commit that introduces this file.
- `mvn -o -DskipTests install` on JDK 25: authme-api/core/tools/spigot-1.8 build; authme-velocity
  requires JDK 25 (available at `$HOME/.sdkman/candidates/java/zulu25-ca-amd64`).
- Full baseline test run: TBD (recorded before the first merge).

## Merges

_None yet._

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
- Pending: full core re-run after this batch (`integration-core5.log`), proxy module tests, and wave-3 worker results.

