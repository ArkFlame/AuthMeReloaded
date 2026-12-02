# Multi-agent workflow

AuthMeRemastered is refactored by an orchestrator plus a pool of up to 20 isolated CODER workers.
The pool is closed at 0 active after the remaster. This directory is the shared memory of that
process. The binding contract for scope, commands and quality rules is [AGENTS.md](../AGENTS.md);
[docs/REMASTER.md](../docs/REMASTER.md) records the architecture and the lean-change history.

## Model and final state

- Every delegated worker runs on `opencode-go/deepseek-v4.1-flash`; HY4 Flash is retired. The pool
  ceiling stays at 20 concurrent workers and a freed slot is refilled when a worker finishes.
- Final code snapshot `d316d0e6f`; `integration-final14.log` ran at that code state; baseline
  `8c586db9f`. The authoritative reactor is `integration-final14.log` (8 reactor projects, 2,803
  tests, 0 failures/errors, 58 skipped, BUILD SUCCESS in 01:02 min). See [../AGENTS.md](../AGENTS.md)
  and [skills/remaster-verification/SKILL.md](skills/remaster-verification/SKILL.md).

## Layout

```
.agents/
  README.md              this file
  registry.md            live workstream table: scope, branch, worktree, status, merge hash
  integration.md         merge order, batch evidence, verification logs, known decisions
  sessions.md            worktree/session assignments, pool ceiling, active wave
  prompts/coder.md       the brief template the orchestrator fills for every worker
  prompts/reviewer.md    read-only review brief
  skills/java-lean/SKILL.md      Java cleanup and performance rules
  skills/test-hygiene/SKILL.md   test dedup/organization rules
  skills/remaster-verification/SKILL.md   final-state verification checklist
  reports/<workstream>.md         worker reports (one per workstream, merged with its branch)
```

## Isolation model

- `master` is the integration branch.
- Every workstream runs in its own git worktree under
  `/run/media/linsaftw/SDD/GitHub/ArkFlame/.worktrees/<id>` on branch `ws/<id>`.
- A worker may edit only its briefed paths. This keeps merges conflict-free by construction.
- The orchestrator merges workstream branches into `master` in dependency order and runs the full
  reactor tests. Worker commits are the unit of integration.

## Worker cycle

1. The orchestrator briefs a worker with its owned paths, branch and worktree.
2. The worker edits only those paths, runs the scoped offline checks once, and commits its branch
   with a focused message; it never pushes.
3. It writes `.agents/reports/<WS-ID>.md` (max 40 lines) and replies with status plus
   `git rev-parse HEAD` and `git status --short`.
4. The orchestrator checks the reported hash exists (`git cat-file -t <hash>`) and that
   `git status --short` is clean, merges in dependency order, then runs module tests and the full
   `mvn -o test` with JDK 25. Only a green reactor is PASS; see `integration.md` for the logs.
   Docs-only commits never claim code verification; they inherit the reactor at `d316d0e6f`
   (`integration-final14.log`).

## Commands

Use the offline (`-o`) command table in [AGENTS.md](../AGENTS.md). The full reactor needs JDK 25 at
`/usr/lib/jvm/zulu25-ca-amd64`; never run two Maven processes against the same `authme-core/target`,
and never run Maven in the main checkout while a worker builds. Worker runs are scoped and
deterministic: JUnit 5 only, no live server tests, no network calls and no long hash benchmarks.

## Status vocabulary

`planned` → `running` → `reported` → `merged` → `verified`; or `blocked` / `failed`.

## Cross-cutting rules

- Shared files (`AGENTS.md`, poms, `.agents/`, `AuthMe.java`, `util/`) belong to explicit
  workstreams only. Other workers must not touch them.
- If a worker needs a change outside its scope, it records the need in its report and stops short of
  editing; the orchestrator assigns a follow-up.
- Test-only cleanup runs only after behavior work has merged, to avoid rewriting fixtures twice.
