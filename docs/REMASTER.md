# Remaster guide

AuthMeRemastered is the lean remaster of AuthMeReloaded. Changes are expected to make the code
smaller, clearer, faster, more memory-efficient or more reliable **without changing observable
behavior**, unless they fix a documented bug. Configuration keys and defaults, messages,
permissions, plugin id/name and package names are part of that contract.

- Module and platform design: [ARCHITECTURE.md](ARCHITECTURE.md) and [MODULES.md](MODULES.md).
- Build and tooling commands: [build.md](build.md) (the canonical command reference).
- User-facing configuration: [config.md](config.md) (generated from `authme-core`).

## Final metrics

Final verified delta from baseline `8c586db9f` at code state `d316d0e6f`, where the authoritative
`integration-final14.log` ran: 475 commits, 949 files changed, +39,960/−5,714 lines, 551 main Java
files (baseline 544) and 533 test Java files (baseline 414); main Java lines 47,813 baseline → 55,223
final, test lines 62,734. Main LOC grew +270 net in this wave (WS-229 batch path +371, WS-231 shared
config −101; WS-230/232 changed tests only), so raw main LOC is still above baseline. The leanness
claim rests on removed duplication, shared config/test fixtures, batched DB writes, SQLite concurrent
reads and reliability fixes — not on raw LOC. Every opened workstream is
merged into `master`; WS-34, WS-35, WS-65, WS-164 and WS-175 were never opened, WS-194 and WS-195 were
stopped at the worker cap, WS-218 was blocked then superseded by WS-229, and the WS-158, WS-170,
WS-185, WS-216, WS-228 and WS-233 finalizations are docs-only. See
[.agents/registry.md](../.agents/registry.md) for the per-workstream record.

The final performance and reliability systems are:

- **Async backups and limbo persistence** — backups run on a bounded daemon executor with feedback on
  the main thread (ws-44, ws-117); limbo state is persisted through serialized segment writes with a
  bounded snapshot reader, and stale writes or in-flight verification codes cannot survive a reload
  (ws-05, ws-46, ws-104, ws-116).
- **Bounded caches** — player, GeoIP, message, pending-connection and TOTP replay caches are capped and
  swept; cache reloads are serialized and late refreshes are guarded (ws-47, ws-57, ws-62, ws-100,
  ws-143, ws-147).
- **Database batching and indexes** — quit writes and auth lookups are batched, row mapping resolves
  column indices once, and scanned `LAST_IP`, `LAST_LOGIN` and `EMAIL` columns are indexed (ws-69,
  ws-94, ws-95, ws-101, ws-124).
- **TOTP and cache locks** — replay codes are claimed atomically, the session monitor no longer spans
  JDBC, and limbo locks are striped by segment (ws-09, ws-47, ws-93, ws-98).
- **Proxy HMAC fail-closed** — blank HMAC/type/name inputs are rejected, secret migration is shared by
  Bungee and Velocity, and retries, shutdown futures and channel teardown are bounded (ws-76, ws-102,
  ws-142, ws-153, ws-157).
- **SQLite runtime fix** — the JDBC driver is delivered at runtime on Spigot 1.8, Spigot, Bungee and
  Velocity instead of relying on a compile-time classpath (ws-148).
- **Deterministic tests** — injected clocks, isolated static globals, shared fixtures and bounded waits
  replace wall-clock, sleep and fixed-timeout assertions (ws-60, ws-89, ws-120, ws-127, ws-130,
  ws-150, ws-152, ws-153).

## Architecture

`authme-core` holds the platform-independent authentication logic and compiles to Java 8 bytecode,
so one copy is shaded into every server jar. Platform differences live behind the small
`fr.xephi.authme.platform.PlatformAdapter` contracts, discovered with `ServiceLoader` and selected at
startup by `AuthMe.loadPlatformAdapter()` through capability detection. `authme-api` publishes the
public events surface; `authme-tools` is build-time tooling with no server jar. Spigot 1.8.8 and newer,
Paper and Folia share one two-pass `-Spigot.jar`, the BungeeCord and Velocity proxies stay standalone
because they target different APIs, and `authme-universal` packages all three into one default download. See
[ARCHITECTURE.md](ARCHITECTURE.md) for the adapter and scheduler design.

The final refactor wave kept those boundaries while hardening the hot paths: configuration values are
validated at load time while old keys keep working through migration (ws-02, ws-50); backups and the
console log writer run off the server thread (ws-44); limbo state is persisted through serialized,
atomic segment writes (ws-05, ws-46); TOTP replay codes are claimed from a bounded cache (ws-09,
ws-47); and command registration/lookup is a dispatch table instead of repeated scanning (ws-54).
The public events surface stayed compatible throughout (ws-53).

The last fixes (ws-115..ws-118) closed the remaining reliability gaps: a reconnect stalled by a stale
quit marker now retries instead of being dropped (ws-115), stale limbo writes and in-flight
verification codes can no longer survive a reload or unverify (ws-116), backup success/failure
feedback is dispatched from the main thread instead of the backup executor (ws-117), and the shared
logger stays alive until core disable so the final "disabled!" line is not lost (ws-118).

## Goal and outcome

The remaster works toward a single Java 8 server jar that selects platform behavior through runtime
capability detection instead of separate bytecode builds. What exists today (final outcome):

- `authme-core` compiles to Java 8 bytecode and is shared by every server jar; Spigot 1.8.8 remains
  supported inside the single `authme-spigot` jar.
- Spigot, Paper and Folia already share one `-Spigot.jar`; the adapter is chosen at startup.
- The universal jar (`-universal.jar`) is the default download and packages Spigot, Bungee and Velocity.
- The BungeeCord and Velocity proxies stay separate jars because they target different APIs.

## Module map

Four submodules in the default reactor and the `java21-modules` profile (JDK 21+) adds the proxy,
universal and Velocity modules, plus the root aggregator.

| Module | Reactor | Java release | Deliverable |
| --- | --- | --- | --- |
| `authme-api` | default | 8 (tests on the reactor JDK) | API jar, events only |
| `authme-core` | default | 8 (`core.java.version=8`) | shaded into every server jar |
| `authme-tools` | default | 17 | converter/tooling, no server jar |
| `authme-spigot` | default | 8 base pass + 21 adapter pass | `-Spigot.jar`, Spigot/Paper/Folia 1.8.8+ |
| `authme-bungee` | `java21-modules` | 21 | `-Bungee.jar` |
| `authme-universal` | `java21-modules` | 25 | `-universal.jar`, packages Spigot, Bungee and Velocity |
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

The default reactor runs on Java 17; `authme-api`, `authme-core` and `authme-spigot` emit Java 8
bytecode (the Spigot jar adds Java 21 adapter classes), `authme-tools` uses Java 17, `authme-bungee`
uses Java 21, and `authme-universal` and `authme-velocity` need Java 25. Set
`JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64` for the full reactor. A worker's passing tests are evidence
for its scope only; after merging, the orchestrator runs module tests and then the full
`mvn -o test` with JDK 25. Only a green reactor counts as PASS.

Merge rules: the orchestrator merges workstream branches into `master` in dependency order, using
each worker's single commit as the unit of integration. Every worker commits its own branch with a
focused message, writes `.agents/reports/<workstream>.md` (max 40 lines) and never pushes. Never run
two Maven processes against the same `authme-core/target`.

## Shared state and reports

- `.agents/registry.md` — live workstream table: scope, branch, status, evidence.
- `.agents/integration.md` — merge order, verification log and cross-cutting decisions.
- `.agents/reports/<workstream>.md` — one report per workstream, committed with its branch.
- `.agents/prompts/` — coder and reviewer brief templates; `.agents/skills/` — Java and test rules.
- `.agents/sessions.md` — worktree/session assignments and the 20-worker pool ceiling.
- [.agents/README.md](../.agents/README.md) — workflow summary and directory layout.
- [AGENTS.md](../AGENTS.md) — the binding build, test and quality contract for every worker.

A worker writes only its own report under `.agents/reports/`.

## Lean changelog (highlights)

- **Settings and config validation**: migration no longer re-adds deprecated keys or pollutes shared
  defaults; reload snapshots (email messages, command replacers) publish atomically; enum and spawn
  lookups are parsed once per reload; impossible values are rejected at load time while old keys keep
  working (ws-02, ws-50).
- **Data caches**: captcha and verification codes are single-use and serialized; tempban counting is
  one atomic map operation; limbo snapshots are frozen against caller mutation; expiring caches stay
  bounded and swept (ws-04, ws-32).
- **Backup and console async**: backups run off the server thread and the MySQL backup uses the
  configured host and port; the console log writer is buffered and publishes safely across threads,
  and help flags are volatile (ws-44).
- **Limbo persistence**: segment writes are serialized and atomic, migrated files survive a failed
  write, and disabled tasks are cancelled so concurrent setters cannot leak a running task (ws-05,
  ws-46).
- **TOTP replay cache**: replay codes are bounded and claimed atomically, failed-attempt counting is
  atomic, and key changes and admin database work run off the server thread (ws-09, ws-47).
- **Command dispatch**: command registration and lookup use one dispatch table instead of repeated
  scans, duplicate labels are non-fatal, and lookups reuse a cached result (ws-10, ws-54).
- **API compatibility**: 13 event constructors accept null again instead of throwing, restoring
  pre-validation behavior without changing any signature (ws-01, ws-53).
- **Session and quit paths**: the session-claim monitor no longer spans JDBC or third-party callbacks;
  quit writes are batched into one statement and row mapping resolves column indices once per result
  set (ws-93, ws-94, ws-95).
- **Shutdown and event registration**: disable drains workers on a daemon thread with a bounded join,
  packet setup no longer holds a monitor across database reads, and ender pearls are tracked by shooter
  instead of scanned per world (ws-96, ws-97).
- **Bounded caches and retries**: limbo locks are striped by segment, GeoIP lookups use a bounded
  positive cache with the reader built outside the lock, premium-name flushes are coalesced, and proxy
  handshakes retry at most ten times (ws-98, ws-100, ws-109, ws-102).
- **Query and message hot paths**: auth lookups are batched, message settings are cached on reload,
  reflection failures are logged once, command-label warnings are one per rejected command, and purge
  counts only what can be proven (ws-101, ws-99, ws-103, ws-108).
- **Platform trust boundaries (WS-171..184)**: the Spigot jar now shades its runtime libraries
  (ws-177); proxy login trust is hardened, including Bungee verified-premium UUID retries (ws-184)
  and Velocity logout/ACK handling (ws-183); password reset revokes sessions and refreshes the cache
  (ws-174); Folia one-shot tasks are retained and dialog disable completes pending futures (ws-181);
  pre-join uses a single claim with forwarding retries and expired-claim pruning (ws-182); command
  test fixtures are shared (ws-176).
- **Audit-driven hardening (WS-186..215)**: the final TOTP QR exfiltration path is removed (ws-198);
  command tab completion and dispatch are fixed (ws-196, ws-213); session caches are copy-on-write and
  offline permission fallbacks are restored (ws-210); async join claims no longer leak (ws-199); the
  session monitor and cache-poisoning paths are cleaned up (ws-203); listener ordering is corrected
  (ws-202); message regexes and caches are fixed (ws-197); shutdown runs the quit-save executor
  (ws-200) and Spigot teleport/Folia shutdown are repaired (ws-214); the SQLite email index uses
  NOCASE (ws-201); settings validation, docs and config migration are aligned (ws-204); API contract
  restorations land (ws-211); the tools module gains a JUnit suite and reproducible docs (ws-215);
  lifecycle fixes land (ws-212).
- **Conversion, concurrency, dedup and allocation fixes (WS-217..227)**: test fixtures are
  deduplicated (ws-217); converters cannot batch through the single-row `DataSource.saveAuth`
  without changing semantics, so converter batching stays blocked in this wave (ws-218, later
  implemented by WS-229); a dead-code sweep found
  every candidate reflection/test-referenced and removed nothing (ws-219); SQLite gains read-only
  point/bulk connections with WAL deliberately off (ws-220); tools fixes cover DrawDependency output,
  FQN keys and a JDK 21 guard (ws-221); Bungee `/abreloadproxy` gains completion (ws-222); audits
  recorded allocation and simplification candidates (ws-223, ws-224); a single `ProxyMessageType`
  and wire-id source plus shared core AES/CFB8 codecs remove Bungee duplication (ws-225); Folia
  overrides, scheduler handles, Bungee config and command/BCrypt helpers are simplified (ws-226); and
  allocation fixes cut notification hops, limbo reads, lowercasing, Bungee chunk strings and tempban
  cleanup passes (ws-227).
- **Batching, shared proxy config and test dedup (WS-229..232)**: converter auth writes go through
  `DataSource.saveAuthBatch` — one-transaction Hikari/SQLite INSERT batches with rollback and cache
  invalidation, converters chunking 200 rows with per-row fallback, and a shared `AuthBatchInsert`
  that removes ~85 duplicate SQL/bind lines (ws-229); the batch path replaces 3–5 single-row
  statements per converted account and the duplicate SQL is gone. Bungee/Velocity share the proxy
  test fixtures (−130 lines) and the public core `ProxyConfiguration` (config classes 294→193 lines)
  (ws-230, ws-231); core command/persistence/join test helpers are consolidated (ws-232). SQLite
  point/bulk reads run off the write monitor (ws-220 carried into this wave).

## Final verification

The authoritative full reactor ran at code state `d316d0e6f` (merge of WS-232). The WS-233
finalization changes only documentation, so the code evidence below still applies:

```
JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests -Dcheckstyle.skip -Dmaven.javadoc.skip=true
```

BUILD SUCCESS in 01:02 min, `FINAL14_EXIT=0`, all eight reactor projects SUCCESS; API 61 tests,
core 2,365 (58 skipped), Bungee 76, Velocity 90, Tools 29, Spigot 182 — 2,803 tests
total, 0 failures and 0 errors. Spigot `PackagingTest` ran because a packaged jar existed, hence 58
skips. Evidence: `integration-final14.log` in
`/run/media/linsaftw/SDD/GitHub/ArkFlame/`. The prior reactor `integration-final13.log` at
`cd0970a9b` reported 2,789 tests; `integration-final12.log` at
`7d73d4346` reported 2,777 tests; `integration-final11.log` on `e9d37449d` failed with 2 Core errors
in `DistributedFilesPersistenceHandlerTest` (a mocked `Location.clone()` returned null against
WS-210's defensive limbo snapshot clone), fixed test-only at `7d73d4346`. `integration-final10.log`
reported 2,664 tests, and `integration-final7.log` / `integration-final6.log` reported 2,639. Package
verification on the final state: `package-final14.log`, `PKG14_EXIT=0` (shaded Spigot jar
27,098,443 B). Earlier history is in
[.agents/integration.md](../.agents/integration.md).

## Current status

Workstream statuses, owners and evidence are recorded in
[.agents/registry.md](../.agents/registry.md); merge and verification results are in
[.agents/integration.md](../.agents/integration.md). Final reactor totals are recorded above and are
not repeated per workstream. Every `ws/*` branch is merged, the worker pool is closed at 0 active, and
no further code changes are pending. WS-155 is the one partial workstream: the geoip2 exclusions are
merged, but excluding googleauth's HTTP stack is blocked because TOTP QR generation needs
`URIBuilder`; WS-159 later replaced that QR path with a JDK-only URL builder, so the dependency no
longer ships.
