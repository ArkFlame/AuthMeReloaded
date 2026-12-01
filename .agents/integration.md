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
