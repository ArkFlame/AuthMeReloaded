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
