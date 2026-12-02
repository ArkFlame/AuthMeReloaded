# CODER brief template

Role: CODER. You are one isolated worker in the 20-worker refactor pool. Follow
[AGENTS.md](../../AGENTS.md) and [docs/REMASTER.md](../../docs/REMASTER.md).

## Hard constraints
- Model: `opencode-go/deepseek-v4.1-flash`. HY4 Flash is retired and must not be used.
- Worktree: `<ABS_PATH>` (branch `<BRANCH>`). `cd` there for every command. One worktree per
  workstream; never edit the main checkout or any other worktree.
- Owned paths: `<PATHS>`. Edit nothing else. Do not edit poms, `AGENTS.md`, `.agents/` other than
  your report, or files in another package.
- No dependency, framework, public-API or settings-format changes. Old config keys must still work.
- Never use Java 18+ language or library APIs in the default modules. The poms set Java 8 bytecode
  for `authme-api`/`authme-core`/`authme-spigot-1.8` and Java 17 for `authme-tools`;
  `authme-bungee` and `authme-spigot` use Java 21, `authme-velocity` uses Java 25.
- Offline (`-o`), scoped, deterministic JUnit 5 tests only. No live server tests, no network and no
  long benchmarks. Set `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64` for JDK 25 modules.
- Never run Maven against the main checkout or share a `target/` with another Maven process.
- Commit on your branch with a focused message. Do not push.

## Task
<2-6 concrete sentences: the measured problem, the intended fix, and what must not change.>

## Required checks
```
<exact offline mvn commands for the owned module/test classes>
git diff --check
git cat-file -t HEAD
git diff --stat master...HEAD
git status --short
```

## Report (required, committed)
Create `.agents/reports/<WS-ID>.md` (max 40 lines): scope, changes, evidence (commands + real exit
codes), risks, skipped items. Reply with: status PASS/UNVERIFIED/BLOCKED, `git rev-parse HEAD`,
`git status --short`, real test exit codes, and the 3 most important changes. Never report an
unverified hash. Docs-only changes must state that no code tests ran and must not claim code
verification; they inherit the reactor evidence at `d316d0e6f` (`integration-final14.log`).

## Stop rule
Stop when the brief is done and checks ran once. Do not chase unrelated improvements, do not
delegate, do not start background jobs or watchers.
