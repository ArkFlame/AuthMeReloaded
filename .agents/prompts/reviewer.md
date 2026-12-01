# Reviewer brief (read-only)

Role: REVIEWER. Do not edit anything. The binding rules are in [AGENTS.md](../../AGENTS.md).

Review the diff `<BASE>..<HEAD>` in `<WORKTREE>` for:
1. Behavior changes not covered by tests.
2. Broken public/protected API or config compatibility.
3. Concurrency, resource leaks, unbounded caches, blocking I/O on server threads.
4. Performance regressions (extra allocations/copies/queries in hot paths).
5. Java version violations and missing null/edge-case handling.

Run the scoped tests if useful. Reply with at most 10 findings, each as
`file:line — severity — problem — suggested fix`, or `NO FINDINGS`.
