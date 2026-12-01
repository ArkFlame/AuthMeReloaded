# Multi-agent workflow

AuthMeRemastered is refactored by an orchestrator plus a pool of up to 20 isolated CODER workers.
This directory is the shared memory of that process.

## Layout

```
.agents/
  README.md              this file
  registry.md            live workstream table: scope, branch, status, evidence
  integration.md         merge order, verification log, known cross-cutting decisions
  prompts/coder.md       the brief template the orchestrator fills for every worker
  prompts/reviewer.md    read-only review brief
  skills/java-lean/SKILL.md      Java cleanup and performance rules
  skills/test-hygiene/SKILL.md   test dedup/organization rules
  reports/<workstream>.md         worker reports (one per workstream, merged with its branch)
```

## Isolation model

- `master` is the integration branch.
- Every workstream runs in its own git worktree under
  `/run/media/linsaftw/SDD/GitHub/ArkFlame/.worktrees/<id>` on branch `ws/<id>`.
- A worker may edit only its briefed paths. This keeps merges conflict-free by construction.
- The orchestrator merges workstream branches into `master` in dependency order and runs the full
  reactor tests. Worker commits are the unit of integration.

## Status vocabulary

`planned` → `running` → `reported` → `merged` → `verified`; or `blocked` / `failed`.

## Cross-cutting rules

- Shared files (`AGENTS.md`, poms, `.agents/`, `AuthMe.java`, `util/`) belong to explicit
  workstreams only. Other workers must not touch them.
- If a worker needs a change outside its scope, it records the need in its report and stops short of
  editing; the orchestrator assigns a follow-up.
- Test-only cleanup runs only after behavior work has merged, to avoid rewriting fixtures twice.
