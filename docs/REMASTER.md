# Remaster guide

AuthMeRemastered is the lean remaster of AuthMeReloaded. Changes are expected to make the code
smaller, clearer, faster, more memory-efficient or more reliable **without changing observable
behavior**, unless they fix a documented bug. Configuration keys and defaults, messages,
permissions, plugin id/name and package names are part of that contract.

- Module and platform design: [ARCHITECTURE.md](ARCHITECTURE.md) and [MODULES.md](MODULES.md).
- Build and tooling commands: [build.md](build.md) (the canonical command reference).
- User-facing configuration: [config.md](config.md) (generated from `authme-core`).

## Goal

The remaster works toward a single Java 8 server jar that selects platform behavior through runtime
capability detection instead of separate bytecode builds. What exists today:

- `authme-core` compiles to Java 8 bytecode and is shared by every server jar; Spigot 1.8 remains
  supported through `authme-spigot-1.8`.
- Spigot, Paper and Folia already share one `-Spigot.jar`; the adapter is chosen at startup.
- The BungeeCord and Velocity proxies stay separate jars because they target different APIs.

## Module map

Seven modules: four in the default reactor and three added by the `java21-modules` profile on
JDK 21+.

| Module | Reactor | Java release | Deliverable |
| --- | --- | --- | --- |
| `authme-api` | default | 8 (tests on the reactor JDK) | API jar, events only |
| `authme-core` | default | 8 (`core.java.version=8`) | shaded into every server jar |
| `authme-tools` | default | 17 | converter/tooling, no server jar |
| `authme-spigot-1.8` | default | 8 | `-Spigot-1.8.jar`, Spigot 1.8.8–1.15.2 |
| `authme-bungee` | `java21-modules` | 21 | `-Bungee.jar` |
| `authme-spigot` | `java21-modules` | 17 pass + 21 pass | `-Spigot.jar`, Spigot/Paper/Folia 1.16–1.21.x |
| `authme-velocity` | `java21-modules` | 25 | `-Velocity.jar` |

The two-pass Spigot compile and the `ServiceLoader` adapter order are described in
[MODULES.md](MODULES.md).

## Multi-agent workflow

An orchestrator splits refactor work among up to 20 isolated CODER workers:

- `master` is the integration branch. Each workstream runs in its own git worktree under
  `/run/media/linsaftw/SDD/GitHub/ArkFlame/.worktrees/<id>` on branch `ws/<id>`.
- Every brief lists the paths a worker owns. Other paths — including shared files such as
  `AGENTS.md`, poms, `.agents/`, `AuthMe.java` and `util/` — are out of scope; a worker records a
  need for them in its report instead of editing them.
- Each worker commits on its own branch. The orchestrator merges branches in dependency order and
  runs the full reactor; worker commits are the unit of integration.
- Status moves `planned` → `running` → `reported` → `merged` → `verified`, or to `blocked`/`failed`.

## Verification

Use offline, scoped, deterministic Java tests. No live server tests, no network calls and no long
hash benchmarks in worker runs.

| Purpose | Command |
| --- | --- |
| Full build, no tests | `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o -q -DskipTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true package` |
| Core tests | `mvn -o test -pl authme-core -Dtest='ClassA,ClassB'` |
| API tests | `mvn -o test -pl authme-api` |
| Proxy modules | `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -pl authme-bungee,authme-spigot,authme-velocity -am` |
| One core test class | `mvn -o test -pl authme-core -Dtest=ClassName -DfailIfNoTests=false` |

Default modules build with Java 17, `authme-bungee` and `authme-spigot` with Java 21, and
`authme-velocity` with Java 25 (set `JAVA_HOME` to the JDK 25 install). A worker's passing tests are
evidence for its scope only; after merging, the orchestrator runs module tests and then the full
`mvn -o test` with JDK 25. Only a green reactor counts as PASS.

## Shared state and reports

- `.agents/registry.md` — live workstream table: scope, branch, status, evidence.
- `.agents/integration.md` — merge order, verification log and cross-cutting decisions.
- `.agents/reports/<workstream>.md` — one report per workstream, committed with its branch.
- `.agents/prompts/` — coder and reviewer brief templates; `.agents/skills/` — Java and test rules.

A worker writes only its own report under `.agents/reports/`.

## Current status

Live workstream statuses, owners and evidence are recorded in
[.agents/registry.md](../.agents/registry.md); merge and verification results are in
[.agents/integration.md](../.agents/integration.md). This page does not duplicate those volatile
numbers.
