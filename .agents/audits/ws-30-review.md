# WS-30 — semantic regression audit of merged refactor wave

Scope: all 16 first-parent merges after `f18ee5766` (baseline), diffed against each merge's
first parent. Read-only review; no source edits. Full reactor test run executed on merged tree.

## Test result (required check)

`JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o test -P skipLongHashTests`
- Exit code: **0**, `BUILD SUCCESS`. All 8 reactor modules SUCCESS.
- Totals per module (tests / failures / errors / skipped):
  `56/0/0/0` (root), `1810/0/0/58` (api), `53/0/0/0` (bungee), `65/0/0/0` (velocity),
  `125/0/0/0` (spigot), plus tools/spigot-1.8 modules with no tests.
- Aggregate: **2109 tests, 0 failures, 0 errors, 58 skipped**.

## Findings

`authme-core/src/main/java/fr/xephi/authme/datasource/AbstractHikariSqlDataSource.java:143-148` — P2 — `SQLException` from `sqlExtension.extendAuth` is now swallowed and the partially built `PlayerAuth` is returned. For `XfBcryptExtension` the authoritative password lives in the XenForo table, so a failed extension lookup yields an auth carrying the stale main-table hash; the login decision is made on wrong data. Previously the exception made `getAuth` return `null` (fail closed). — Fix: return `null` (or an explicitly "incomplete" marker that blocks comparison) when the extension read fails; keep the new test but assert no authentication is possible.

`authme-core/src/main/java/fr/xephi/authme/process/changepassword/AsyncChangePassword.java:80-92` — P2 — `cachedAuth` is captured before an expensive hash + DB write, then mutated into the cache at line 92. A concurrent join/quit can replace the cache entry in that window, leaving the cache holding the old password while the DB has the new one (online player locked out until cache reload). The old code re-read `playerCache.getAuth()` immediately before mutating. — Fix: re-fetch `playerCache.getAuth(lowerCaseName)` at the point of update, or call `playerCache.updatePlayerIfPresent` with a freshly built auth.

`authme-core/src/main/java/fr/xephi/authme/datasource/AbstractSqlDataSource.java:269-272` — P3 — the `finally { con.setAutoCommit(true); }` runs even when `rollback()` failed. On a JDBC driver where rollback fails but the connection is still usable, flipping autoCommit to true commits the partially applied delete batch, defeating the atomicity promised by the new javadoc. — Fix: when rollback fails, close/invalidate the connection instead of toggling autoCommit back.

`authme-api/src/main/java/fr/xephi/authme/events/LoginEvent.java:20` (and 16 sibling event constructors) — P3 — public API behavior change: `Objects.requireNonNull` now throws NPE where constructors previously accepted null (e.g. `EmailChangedEvent.newEmail`, `PlayerPreAuthEvent.source`, `LoginEvent.player`). Documented as "never null", but third-party plugins passing null now break at construction. — Fix: keep null-tolerance for the 6.0 line, or list this explicitly as a breaking change in release notes.

`authme-core/src/main/java/fr/xephi/authme/command/CommandDescription.java:240-249` — P3 — `register()` now throws `IllegalStateException` for a duplicate sibling label. Third-party code registering a command with a colliding alias now fails at startup instead of silently shadowing. — Fix: log a warning and keep the first registration, or gate the strict check behind a setting.

`authme-core/src/main/java/fr/xephi/authme/security/crypts/Pbkdf2.java:29-30` — P3 — `salt.getBytes()` (platform default charset) changed to `getBytes(StandardCharsets.UTF_8)` in both `computeHash` and `comparePassword`. On a JVM whose default charset is not ASCII-compatible, newly generated hashes differ from the old format and previously stored hashes become unverifiable. — Fix: retain platform charset for verification of legacy hashes; apply UTF-8 only to new hash generation, or document a migration.

`authme-core/src/main/java/fr/xephi/authme/security/totp/TotpAuthenticator.java:79-100` — P3 — `authorize()` moved outside the `usedCodes` monitor. Correctness of exactly-one-accept now depends on the injected `GoogleAuthenticator` being side-effect-free and thread-safe; a custom/`@Inject` replacement could let two concurrent checks both accept the same code before the second CAS. — Fix: document the thread-safety contract at the injection point or keep a per-name lock around authorize+record.

`authme-core/src/main/java/fr/xephi/authme/data/VerificationCodeManager.java:171-173` — P3 — a correct code is now removed from `verificationCodes` immediately. A duplicated/retried `/verification <code>` request within the TTL now takes the wrong-code branch, increments `failedAttempts`, and after 5 such retries purges the code and locks the player out — a benign retry can become a denial. — Fix: keep a short-lived consumed-code set and treat a repeat of a just-consumed code as idempotent success.

`authme-core/src/main/java/fr/xephi/authme/process/changepassword/AsyncChangePassword.java:62,93` — P3 — newly added `sessionService.revokeSession` invalidates stored sessions on every password change. This is a user-visible behavior change (session users are logged out on next join) with no config gate and no non-mock test for the session-enabled path. — Fix: document the behavior and add a test asserting the stored `HAS_SESSION` flag is cleared.

`authme-core/src/main/java/fr/xephi/authme/proxy/ProxyMessages.java:25` — P3 — null `hmac` is now silently encoded as an empty string instead of throwing NPE. Callers that forget to sign a message now emit a well-formed but unauthenticated packet that the backend silently drops, turning a loud bug into a silent failure. — Fix: keep `Objects.requireNonNull(hmac)` (or log at error level) at the protocol boundary.

`authme-core/src/main/java/fr/xephi/authme/data/QuickCommandsProtectionManager.java:34,48` — P3 — join and check paths now lowercase names, so `isAllowed` is case-insensitive where it previously matched exact case. Any caller passing a differently cased name is now newly blocked from quick commands. — Fix: confirm all callers pass normalized names and document the contract, or revert if case-sensitive behavior was intentional.

`authme-core/src/main/java/fr/xephi/authme/command/CommandMapper.java:44-60` — P3 — alias maps and the executable-class set are snapshotted at construction; the old code held a live view of `CommandInitializer.getCommands()`. If any third-party code registers commands after `CommandMapper` is built they are silently undiscoverable. — Fix: document that all commands must be registered before mapper construction, or rebuild maps on `reload()`.

`authme-core/src/test/java/fr/xephi/authme/process/email/AsyncChangeEmailTest.java:128-140` — P3 — the parameterized case `authenticated=true, registered=true -> LOGIN_MESSAGE` was removed when stubs switched from `isAuthenticated` to `getAuth`. That path is no longer exercised by this test (other tests cover authenticated players generally). — Fix: restore the case with a `getAuth` stub so the message-selection branch stays covered.

## Notes / intentionally not reported as defects

- Null guards in crypts, listener, bungee and email paths turn previously thrown exceptions into `false`/early return; all have new focused tests and match the documented contracts.
- `TwoFactor` MAC reuse is safe under the JCA `doFinal` reset contract; `AtomicIntervalCounter` CAS loop preserves exact threshold semantics under contention (new concurrency test added).
- `TotpAuthenticator` double-check, `PacketEventsService.registerOnce/unregister`, Bungee claimPending, Limbo task cancellation and SQLite migration connection handling all appear correct and are covered by added tests.
- No test file was deleted; removed stubs/verifications reflect intentional single-lookup refactors.
