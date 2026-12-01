# Remaster verification skill

Use before reporting a remaster result or citing the final state. Binding rules are in
[AGENTS.md](../../../AGENTS.md); evidence history is in
[.agents/integration.md](../../integration.md).

## Authoritative command

```
JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true
```

Expected at code snapshot `cd0970a9b`; `integration-final13.log` ran at that code state (log in the repository parent):

- 8 reactor projects SUCCESS: root aggregator + `api`, `core`, `bungee`, `velocity`, `tools`,
  `spigot-1.8`, `spigot`.
- 2,789 tests total: API 61, core 2,353 (58 skipped), Bungee 75, Velocity 89, Tools 29, Spigot 182
  (1 skipped).
- 0 failures, 0 errors, 59 skipped, `FINAL13_EXIT=0`, `BUILD SUCCESS` in 01:06 min.
- `spigot-1.8` and the root aggregator have no tests.
- Package check on the same code state: `package-final13.log`, `PKG13_EXIT=0` (shaded Spigot jar
  27,088,934 B, `Multi-Release: true`, `Implementation-Version: 6.0.2-SNAPSHOT`, zero test classes).
- Prior runs: `integration-final12.log` at `7d73d4346` (2,777 tests); `integration-final11.log` failed
  with 2 Core errors in `DistributedFilesPersistenceHandlerTest` and was fixed by the test-only
  `7d73d4346`; `integration-final10.log` (2,664), `integration-final7.log` (2,639) and
  `integration-final6.log` (2,639) with the superseded `fe5c39dfe` / `integration-final4.log`
  (2,616 tests).

## Pre-report checks

1. `git status --short` — clean except files you intend to commit.
2. `git rev-parse HEAD` and `git cat-file -t <hash>` for every cited hash; all must resolve.
3. `git diff --check` — exit 0, no whitespace errors.
4. Docs check: every relative link and every cited path exists (`test -e`); do not cite an unrun
   command or an invented result.
5. Unmerged branch check: `git merge-base --is-ancestor <branch> cd0970a9b` (or
   `git rev-list --count cd0970a9b..<branch>` = 0) for each `ws/*` branch you report as merged.
6. Confirm you ran no live server tests, no network and no long benchmarks.

## Reporting

- **PASS** — scoped checks ran with real exit codes and all pass; a docs-only commit is PASS for docs,
  not a code-verification claim, and inherits `cd0970a9b` / `integration-final13.log`.
- **UNVERIFIED** — work is complete but a required check could not run; name the missing check.
- **BLOCKED** — a required step is impossible; give one-line evidence and stop.

Never report an unverified hash or a command you did not run. Docs-only commits must state that no
tests ran.
