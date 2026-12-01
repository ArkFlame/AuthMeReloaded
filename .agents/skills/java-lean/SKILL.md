# Java lean-code skill

Apply to every Java change in this repository. The binding commands and JDK requirements are in
[AGENTS.md](../../../AGENTS.md); see also [docs/REMASTER.md](../../../docs/REMASTER.md). Use offline
(`-o`), scoped tests only — no live server tests, no network and no long benchmarks.

## Find the real cost first
- Read the call sites before changing a method; optimize the hot path, not a one-off admin command.
- Prefer evidence: a failing test, a measured O(n²) loop, a per-call allocation, a duplicate query.
- Never trade readability for a micro-optimization the JIT already handles.

## Common wins in this codebase
- **Settings**: cache hot booleans/ints in fields at load/reload instead of `settings.getProperty(...)`
  in listeners and per-tick code. Keep reload semantics identical.
- **Collections**: presize with known counts, use `EnumMap` for enum keys, `computeIfAbsent` instead of
  get/put, iterate `Map.entrySet()` once, avoid `stream().collect()` in hot loops.
- **Strings**: hoist regex `Pattern`s to `static final`; avoid `String.format` in message hot paths;
  use `StringBuilder` for concatenation loops.
- **Data**: bound every cache (size + expiry), reuse immutable objects, avoid defensive copies of
  immutable values, avoid boxing in tight loops.
- **Datasource**: one query instead of N+1, batch writes, reuse prepared statements where the driver
  allows, close every `ResultSet`/`Statement`/`Connection`, keep Hikari pool settings.
- **Concurrency**: use `volatile` for cross-thread flags, `ConcurrentHashMap` for shared maps,
  `AtomicInteger` for counters, avoid `synchronized` on hot methods, never block the main thread.
- **Logging**: avoid building messages that are discarded; include the player/account context.
- **Null/edge cases**: empty names, missing rows, offline players, cancelled tasks, reload during
  operation.

## Shape of a good change
- Delete more than you add where possible; merge near-duplicate helpers.
- One clear responsibility per class; no new layers for a single call.
- Keep diffs reviewable: no whole-file reformatting, no rename storms.
