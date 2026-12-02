# Auth hot path: DataSource and scheduler counts

Baseline: `d316d0e6f` (pre-optimization). Current: `HEAD`.

Test: `authme-core/src/test/java/fr/xephi/authme/process/HotPathCountsTest.java`, 4 tests, all passing
in the orchestrator's Maven run. Command:

```
JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o -T1 test -pl authme-core -Dtest=HotPathCountsTest -DfailIfNoTests=false
```

Covered flows: password login, password login with other-accounts display, forceLogin, forceLogin with a
persisted account (the register-then-login path). Join and quit are not covered by this test.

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
| join of registered player, auto-login | `DataSource.getAuth` | 2 (join read, then `forceLogin` re-read) | not covered |
| join of registered player, auto-login | `DataSource.getAllAuthsByIp` | 1 when login completes | not covered |
| quit | `DataSource.updateSession`, `updateOnQuit`, `setUnlogged` | 1 each on the traced path | not covered |

## Notes

- The forceLogin-after-register row calls `AsynchronousLogin.forceLogin(player, persisted)` directly. It does
  not exercise the `AbstractPasswordRegisterExecutor` wrapper that selects the persisted account.
- The join and quit rows are not covered by any count test yet.
