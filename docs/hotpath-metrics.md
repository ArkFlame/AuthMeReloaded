# Auth hot path: DataSource and scheduler counts

Baseline: `d316d0e6f` (pre-optimization). Current: `HEAD` (`c53fac981`).

Status: **UNVERIFIED**. The counts below are not measured. The `before` column comes from
reading the code diffs between the baseline and HEAD. The `after` column is not yet asserted by a
test: `HotPathCountsTest` has not been written or run, because Maven is blocked for this agent.
The orchestrator must run the test before any number here is treated as measured.

## Optimization commits traced (baseline to HEAD)

| Commit | Flow | Change |
| --- | --- | --- |
| `551900ec1` | join, auto-login | Join passes the PlayerAuth it already read to `forceLogin(player, auth)`, so `forceLogin` no longer re-reads it. |
| `564a84899` | register, then forceLogin | `RegistrationParameters.persistedAuth` is passed to `forceLogin(player, persisted)`, so no re-read. |
| `96a98bf49` | password login and forceLogin | `getAllAuthsByIp` runs only when `DISPLAY_OTHER_ACCOUNTS` is set or a login or first-login command is configured, and only after the quit recheck. |
| `faa1940db`, `0b7c5a69d` | quit | Reliability fixes, not optimizations. They add an unauth step and a pending-limbo reset on quit. Counts may rise. |

## Counts by flow

`before` is derived by code reading. `after` is pending the test run.

| Flow | Call | Before (derived by code reading) | After (asserted by test) |
| --- | --- | --- | --- |
| join of registered player, auto-login | `DataSource.getAuth` | 2 (join read, then `forceLogin` re-read) | not asserted yet, expected 1 |
| join of registered player, auto-login | `DataSource.getAllAuthsByIp` | 1 when login completes | not asserted yet, expected 0 unless display or login commands are configured |
| password login (`AsynchronousLogin.login`) | `DataSource.getAuth` | 1 | not asserted yet, expected 1 |
| password login | `DataSource.getAllAuthsByIp` | 1 | not asserted yet, expected 0 with default config |
| password login | `DataSource.updateSession`, `setLogged` | 1 each | not asserted yet, unchanged, expected 1 each |
| forceLogin after register | `DataSource.getAuth` | 1 (re-read after persist) | not asserted yet, expected 0 |
| forceLogin after register | `DataSource.getAllAuthsByIp` | 1 | not asserted yet, expected 0 with default config |
| quit | `DataSource.updateSession`, `updateOnQuit`, `setUnlogged` | 1 each on the traced path | not measured; reliability commits may add calls |
| scheduler hops | `BukkitService.scheduleSyncDelayedTask`, `runTaskOptionallyAsync`, `runTaskLater` | not counted | not measured |

## Not done

- `HotPathCountsTest.java` was not written. It would need the `AsynchronousLoginTest` mock list
  (`@InjectMocks @Spy AsynchronousLogin`) and fixtures from `ProcessTestFixtures` and
  `BukkitServiceTestHelper`. Exact `verify(times(n))` assertions cannot be trusted until a run
  confirms them.
- The join and quit `DataSource` and scheduler counts were not traced end to end. `AsynchronousJoin.processJoinInternal`
  has many config-dependent branches, so the counts depend on settings.

## Command for the orchestrator

Once the test exists, run it from the repo root:

```
JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -pl authme-core -Dtest=HotPathCountsTest -DfailIfNoTests=false
```
