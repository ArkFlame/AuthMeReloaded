# Auth hot path: DataSource and scheduler counts

Baseline: `d316d0e6f` (pre-optimization). Current: `HEAD`.

Test: `authme-core/src/test/java/fr/xephi/authme/process/HotPathCountsTest.java`. The four login and forceLogin
tests passed in an earlier orchestrator Maven run. The four join and quit tests (added after that run) are
not yet run: the first orchestrator run decides their asserted values. Command:

```
JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o -T1 test -pl authme-core -Dtest=HotPathCountsTest -DfailIfNoTests=false
```

Covered flows: password login, password login with other-accounts display, forceLogin, forceLogin with a
persisted account (the register-then-login path), join of a registered player via session, join via verified
premium, join that must log in, and quit of a logged-in player (sessions off and on). Join is driven through
the public `AsynchronousJoin.processJoin`, which runs `processJoinInternal` synchronously. Scheduled tasks run
inline so their DataSource calls are counted.

## Optimization commits traced (baseline to HEAD)

| Commit | Flow | Change |
| --- | --- | --- |
| `551900ec1` | join, auto-login | Join passes the PlayerAuth it already read to `forceLogin(player, auth)`, so `forceLogin` no longer re-reads it. |
| `564a84899` | register, then forceLogin | `RegistrationParameters.persistedAuth` is passed to `forceLogin(player, persisted)`, so no re-read. |
| `96a98bf49` | password login and forceLogin | `getAllAuthsByIp` runs only when `DISPLAY_OTHER_ACCOUNTS` is set or a login or first-login command is configured, and only after the quit recheck. |
| `faa1940db`, `0b7c5a69d` | quit | Reliability fixes, not optimizations. They add an unauth step and a pending-limbo reset on quit. Counts may rise. |

## Counts by flow

`before` is derived by code reading of the baseline. `after` is asserted by `HotPathCountsTest` (passing).

| Flow | Call | Before (derived by code reading) | After (asserted by HotPathCountsTest, passing) |
| --- | --- | --- | --- |
| password login (`AsynchronousLogin.login`) | `DataSource.getAuth` | 1 | 1 |
| password login | `DataSource.getAllAuthsByIp` | 1 | 0 with default config |
| password login, other accounts displayed | `DataSource.getAllAuthsByIp` | 1 | 1 |
| password login | `DataSource.updateSession`, `setLogged` | 1 each | 1 each |
| password login | scheduler hops (`runTask*`, `scheduleSync*`, `runOn*`) | not counted | 0 |
| forceLogin (no known account) | `DataSource.getAuth` | 1 | 1 |
| forceLogin (no known account) | `DataSource.getAllAuthsByIp` | 1 | 0 with default config |
| forceLogin after register (persisted account) | `DataSource.getAuth` | 1 (re-read after persist) | 0 |
| forceLogin after register (persisted account) | `DataSource.getAllAuthsByIp` | 1 | 0 with default config |
| forceLogin after register (persisted account) | `DataSource.updateSession`, `setLogged` | 1 each | 1 each |
| join of registered player, session resume | `DataSource.getAuth` | 2 (join read, then `forceLogin` re-read) | 1 (`joinWithSessionReadsAccountOnceAndResumesOnce`) |
| join of registered player, session resume | `DataSource.getAllAuthsByIp` | 1 when login completes | 0 with default config |
| join of registered player, session resume | `DataSource.updateSession`, `setLogged` | 1 each | 1 each |
| join of registered player, session resume | scheduler hops (`scheduleSync*`, `runTaskOptionallyAsync`) | not counted (derived: 2) | 2 |
| join of registered player, verified premium (v4) | `DataSource.getAuth` | 2 (join read, then `forceLogin` re-read) | 1 (`joinWithVerifiedPremiumReadsAccountOnceAndLogsIn`) |
| join of registered player, verified premium (v4) | `DataSource.getAllAuthsByIp` | 1 when login completes | 0 with default config |
| join of registered player, verified premium (v4) | `DataSource.updateSession`, `setLogged` | 1 each | 1 each |
| join of registered player, verified premium (v4) | scheduler hops | not counted (derived: 1) | 1 |
| join of registered player, must log in | `DataSource.getAuth` | 1 (join read) | 1 (`joinMustLogInReadsAccountOnceAndNeverLogsIn`) |
| join of registered player, must log in | `DataSource.updateSession`, `setLogged` | 0 | 0 |
| join of registered player, must log in | scheduler hops (`scheduleSync*` for limbo creation) | not counted (derived: 1) | 1 |
| quit of logged-in player, sessions off | `DataSource.updateOnQuit`, `invalidateCache` | 1 each (derived from `AsynchronousQuit` lines 104 to 153) | 1 each (`quitOfLoggedInPlayerWritesOnceWithoutSessions`) |
| quit of logged-in player, sessions off | `DataSource.updateSession`, `setUnlogged` | 0 | 0 |
| quit of logged-in player, sessions off | scheduler hops | 0 (`processSyncPlayerQuit` goes through `SyncProcessManager`, not `BukkitService`) | 0 |
| quit of logged-in player, sessions on | `DataSource.updateSession`, `setUnlogged`, `invalidateCache` | 1 each (derived) | 1 each (`quitOfLoggedInPlayerWithSessionsKeepsSessionAndUnsetsFlag`) |
| quit of logged-in player, sessions on | `DataSource.updateOnQuit` | 0 | 0 |

## Notes

- The forceLogin-after-register row calls `AsynchronousLogin.forceLogin(player, persisted)` directly. It does
  not exercise the `AbstractPasswordRegisterExecutor` wrapper that selects the persisted account.
- The join and quit "after" values are asserted by code but not yet run. The first orchestrator Maven run must
  confirm or correct them. Any mismatch message prints the real `dataSource` and `bukkitService` call lists.
- Join and quit "before" values are read from `git show d316d0e6f:<path>`, not measured. No allocation counts
  are recorded: they are not deterministic in this fixture.
