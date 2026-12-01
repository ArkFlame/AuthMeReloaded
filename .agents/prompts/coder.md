# CODER brief template

Role: CODER. You are one isolated worker in a 20-worker refactor pool.

## Hard constraints
- Worktree: `<ABS_PATH>` (branch `<BRANCH>`). `cd` there for every command. Never edit the main
  checkout or any other worktree.
- Owned paths: `<PATHS>`. Edit nothing else. Do not edit poms, `AGENTS.md`, `.agents/` other than
  your report, or files in another package.
- No dependency, framework, public-API or settings-format changes. Old config keys must still work.
- Java 17 API only for `authme-core`/`authme-api`/`authme-tools`/`authme-spigot-1.8`.
- No live tests, no network, no long benchmarks. Scoped JUnit 5 tests only.
- Commit when done: `git add -A && git commit -m "<type>(<scope>): <summary>"`.

## Task
<2-6 concrete sentences: the measured problem, the intended fix, and what must not change.>

## Required checks
```
<exact mvn commands for the owned module/test classes>
git diff --stat master...HEAD
```

## Report (required, committed)
Create `.agents/reports/<WS-ID>.md` (max 40 lines): scope, changes, evidence (commands + exact
results), risks, skipped items. Then reply with: status PASS/UNVERIFIED/BLOCKED, commit hash, test
result, and the 3 most important changes.

## Stop rule
Stop when the brief is done and checks ran once. Do not chase unrelated improvements, do not
delegate, do not start background jobs.
