# SQL backend parity

Scope: `authme-core/src/main/java/fr/xephi/authme/datasource/` (SQLite, MySQL, MariaDB, PostgreSQL, and the
shared bases `AbstractSqlDataSource` and `AbstractHikariSqlDataSource`).

Status: the counts below were derived by reading the code paths. They are not from a live database run. The
SQLite counts are asserted by `SqlStatementCountTest`; the string parity is asserted by `SqlBackendParityTest`.
Neither test has been executed in this worktree (Maven is run by the orchestrator). Treat them as UNVERIFIED
until the scoped command in the report passes.

## Method for counting

- A "statement" is one JDBC execution (`executeQuery`, `executeUpdate`, `execute`, or one `executeBatch`).
- JDBC transaction control (`setAutoCommit`, `commit`, `rollback`) and pool borrows are not counted as statements.
- SQLite counts come from `SqlStatementCountTest`, which wraps the single connection in a `java.lang.reflect.Proxy`.
- Hikari backends (MySQL, MariaDB, PostgreSQL) are counted from the code. The default configuration is assumed:
  no integration hook enabled (`MySqlExtension` does nothing) and no `other-username-columns` configured.

## Statement counts per operation

| Operation | SQLite | MySQL / MariaDB / PostgreSQL (default config) | Difference and reason |
|---|---|---|---|
| saveAuth | 1 INSERT | 1 INSERT, then a second pool borrow for the integration extension | Same count by default. With `other-username-columns` set, +1 UPDATE. With a forum/integration hook, +N extension statements inside one transaction. |
| updateSession, updateOnQuit, updateQuitLoc, updateEmail, updateRealName, updatePremiumUuid | 1 UPDATE | 1 UPDATE | Same. |
| updatePassword(auth or user, hash) | 1 UPDATE | 1 UPDATE, then `changePassword` on the extension | Same by default. +N with a hook (reason: integration table). |
| setLogged, setUnlogged, grantSession, revokeSession, purgeLogged | 1 UPDATE | 1 UPDATE | Same. |
| isAuthAvailable, isLogged, hasSession, getPassword, getEmail, getAccountsRegistered, getPremiumUsernames | 1 SELECT | 1 SELECT | Same. Hikari also borrows a pool connection per call. |
| countAuthsByEmail | 1 SELECT COUNT | 1 SELECT COUNT | Same. |
| getAllAuthsByIp | 1 SELECT | 1 SELECT | Same. |
| getAuth | 1 SELECT | 1 SELECT, then `extendAuth` | Same by default. +N with a hook (reason: forum/integration data). |
| getAllAuths | 1 SELECT | 1 SELECT, then one batched `extendAuths` | Same by default. Hikari issues one extra batched read with a hook; SQLite does not, since SQLite has no extensions. |
| getRecentlyLoggedInPlayers | 1 SELECT | 1 SELECT | Same. |
| getLoggedPlayersWithEmptyMail | 1 SELECT | 1 SELECT | Same. |
| getRecordsToPurge | 1 SELECT | 1 SELECT | Same. |
| purgeRecords(non-empty) | 1 batch DELETE in one transaction | 1 batch DELETE in one transaction | Same. |
| purgeRecords(empty) | 0 | 0 | Same (`deleteRecords` returns early). |
| removeAuth | 1 DELETE | 1 DELETE, plus `removeAuth` on the extension, in one transaction | Same by default. +N with a hook. |
| setTotpKey, enableTotpKey | 1 UPDATE | 1 UPDATE | Same. `enableTotpKey` adds `AND totp IS NULL` in both. |

Result: with the default configuration, the statement count per operation is the same on every SQL backend.
The only divergences are the optional integrations (other-username columns, forum/extension hooks), which add
statements on MySQL, MariaDB and PostgreSQL and have no SQLite equivalent.

## Shared SQL text

`SqlBackendParityTest` asserts that these strings are byte-identical across SQLite, MySQL and PostgreSQL, because
`AbstractSqlDataSource#initSqlStrings` builds them once for every backend:

- `findAllSql`, `deleteByNameSql`, `findLoggedWithEmptyEmailSql`, `findRecentLoginsSql`
- `updateTotpSql`, `enableTotpSql`, `findRecordsToPurgeSql`

Intentional divergence, pinned by the same test: the auth lookup `findAuthSql`. SQLite uses
`LOWER(name)=LOWER(?)` to match its expression index. MySQL and PostgreSQL use `name=?`, since the caller lowercases
the name and their collations are case-insensitive. MySQL and PostgreSQL share the same text.

## Redundancies checked and left alone

No statement was removed. For each candidate below, no safe reduction exists without changing transaction
boundaries or behaviour, so it was not changed:

- Hikari `saveAuth` borrows a second connection for the integration write. Merging them would change commit
  semantics between the AuthMe row and the extension row. This is a connection count, not a statement count.
- `AuthBatchInsert.buildSql` runs once per batch per variant, not per row. Caching it saves nothing measurable.
- `SqlDataSourceUtils.runInTransaction` issues `setAutoCommit`/`commit` around a batch. These are JDBC calls,
  not SQL statements, and they are required for atomic purge.
- `updateOnQuit` builds its `UpdateValues` per call. The values differ per player, so caching does not apply.

All hot-path SQL strings (`findAuthSql`, `findAllSql`, `deleteByNameSql`, purge, TOTP, recent logins) are
already built once in `initSqlStrings`, so no per-call concatenation is left on those paths.
