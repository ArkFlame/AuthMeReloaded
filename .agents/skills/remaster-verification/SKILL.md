# Remaster verification skill

Use before reporting a remaster result or citing the final state. Binding rules are in
[AGENTS.md](../../../AGENTS.md); evidence history is in
[.agents/integration.md](../../integration.md).

## Authoritative command

```
JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true
```

Expected at code state `fe5c39dfe` (log: `integration-final4.log` in the repository parent):

- 8 reactor projects SUCCESS: root aggregator + `api`, `core`, `bungee`, `velocity`, `tools`,
  `spigot-1.8`, `spigot`.
- 2,616 tests total: API 59, core 2,248 (58 skipped), Bungee 68, Velocity 84, Spigot 157.
- 0 failures, 0 errors, 58 skipped, `BUILD SUCCESS`, `FINAL4_EXIT=0`.
- `tools`, `spigot-1.8` and the root aggregator have no tests.

## Pre-report checks

1. `git status --short` — clean except files you intend to commit.
2. `git rev-parse HEAD` and `git cat-file -t <hash>` for every cited hash; all must resolve.
3. `git diff --check` — exit 0, no whitespace errors.
4. Docs check: every relative link and every cited path exists (`test -e`); do not cite an unrun
   command or an invented result.
5. Unmerged branch check: `git merge-base --is-ancestor <branch> fe5c39dfe` (or
   `git rev-list --count fe5c39dfe..<branch>` = 0) for each `ws/*` branch you report as merged.
6. Confirm you ran no live server tests, no network and no long benchmarks.

## Reporting

- **PASS** — scoped checks ran with real exit codes and all pass; a docs-only commit is PASS for docs,
  not a code-verification claim, and inherits `fe5c39dfe`.
- **UNVERIFIED** — work is complete but a required check could not run; name the missing check.
- **BLOCKED** — a required step is impossible; give one-line evidence and stop.

Never report an unverified hash or a command you did not run. Docs-only commits must state that no
tests ran.
