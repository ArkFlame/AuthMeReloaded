# Upstream decisions (AuthMe/AuthMeReloaded)

Fork point: `upstream/master` = `56e9a66b6` (2026-11-11). Our history contains it, so every
upstream PR merged before that date is already in `HEAD`. Scope reviewed: 13 upstream branches,
9 open non-dependabot PRs, 11 open dependabot PRs, 37 open issues (6 triaged by content, the
rest only by title).

Status of this log: decisions are based on patch-id (`git cherry`), path/file inspection and
reading the diffs. The one integration candidate (ForceSpawnLocOnJoin) was NOT applied because
the Maven test run could not be executed in this session (see "Test status").

## Branches

| Upstream ref | Summary | Decision | Our commit / file |
| --- | --- | --- | --- |
| `5.6` | 0 commits ahead of master | covered | in history |
| `fix/batch-of-things` | 0 ahead, 4 behind | covered | in history |
| `feat/bouncycastle` `e0f1f9bd9` | BouncyCastle for recent hash impls | covered | patch-id present in HEAD |
| `fix/prejoin-proxy-config-autologin` `de5cc8749` | suppress pre-join dialog via config auto-login | covered | patch-id present in HEAD |
| `fix/timing` `3d5fe0010`, `03c90332d`, `0ef6fc457` | Paper pending-connection claim, session-keyed pre-join state | covered | patch-id present in HEAD |
| `refactor/premium` `86975e45f` | normalise premium names in proxy list | covered | `authme-core/.../service/bungeecord/BungeeSender.java:154` lowercases names |
| `refactor/premium` `328175ec6` | reject empty proxy sharedSecret | covered | `authme-core/.../service/bungeecord/BungeeReceiver.java:283` |
| `refactor/premium` `b9622c42e` | premium cache on proxy side (bungee/velocity + AsynchronousJoin) | handoff | touches `process/join/**` (restricted) and both proxy modules |
| `refactor/premium` `d70c3432b` | AES-CFB8 premium verification in bungee, feature flag for offline UUID | handoff | large new subsystem in `authme-bungee`, needs its own review |
| `unfinished-sgdc3-changes` `95ee9b883` | SMTP custom port: set sslSmtpPort in default branch | reject (obsolete) | our `authme-core/.../mail/SendMailSsl.java` `setPropertiesForPort`: default branch is STARTTLS only, SMTP port is set once at line ~81; no SSL-on-connect path uses the default port |
| `unfinished-sgdc3-changes` `c8f1a6422` | make email sending async (EmailService, recovery, register) | handoff | `authme-core/.../mail/EmailService.java` still sends on caller thread; behaviour change in recovery/register flow needs its own red-green pass |
| `unfinished-sgdc3-changes` `003d73e53` | ForceSpawnLocOnJoin ignored when SaveQuitLocation: use stored quit world for force-spawn check | integrated, test run by coordinator: 7 errors on first run (strict stubbing), fixed by reasoning, re-run pending | `authme-core/.../service/TeleportationService.java` `teleportOnLogin` prefers `auth.getWorld()` unless it is the schema default (`hasDefaultStoredQuitLocation`). Test `TeleportationServiceTest.shouldUseStoredQuitWorldForForceSpawnAfterLogin`. Relates to issue 3094 |
| `unfinished-sgdc3-changes` `1b7b693ac` | "Unfinished changes": spawn teleport events, PlayerListener Pre/Post 1.21.7 split, pom changes | reject (bundle) | bundles a PlayerListener Pre/Post version split (`PlayerListenerPost1217` etc. are absent from the fork) and a pom change; not portable as one unit. Not compared file by file |
| `unfinished-sgdc3-changes` `73eff00a6` | codebase cleanup, drop pre-1.18.2 support | reject | policy change, not a fix; removes supported versions |
| `bug/dialog-race` `2497c023c` | [Security] bind dialog requests to InetSocketAddress | covered (round 3 check) | our `authme-spigot/.../listener/PaperDialogFlowListener.java` keys pending responses by session id (lines 65-67), tracks `connectionSessions` by connection object (165, 195, 312-321), and `PreJoinDialogEventBridge.java:31` / `PreJoinRegisterProcessor.java:103` use `connection.getClientAddress()`. No UUID-keyed clear remains |
| `fix/quit-auth-bypass` `cce0a8354`, `e23621ea0` | fail-closed quit processing; discard previous connection's authentic state | handoff (security, priority) | touches `data/limbo/**`, `process/quit/**` (restricted), `initialization/**`, `platform/**`, `PlayerListener` |
| `feat/gsw-translation` `28054a7fe`, `ce6345ee3` | new Swiss German locale `messages_gsw` | reject | no `messages_gsw` in fork; new locale is Crowdin-managed upstream, not a fix |
| `junit-5-cleanup` (5 unapplied) | JUnit 5 cleanup of test packages | reject (covered) | fork has 0 JUnit 4 `org.junit.Test` usages in `authme-core/src/test` |
| `junit5-migration` (17 unapplied) | 2019-2023 JUnit 4 to 5 migration | reject (covered, stale) | same as above; branch is 193 commits behind master |
| `velocity-support` `88c5e6fdc` | 2021 velocity plugin channel | reject (superseded) | `authme-velocity` module replaces it |

## Open PRs (non-dependabot)

| Upstream ref | Summary | Decision | Our commit / file |
| --- | --- | --- | --- |
| PR 3185 | save recovery password only after mail is sent | covered | `authme-core/.../service/PasswordRecoveryService.java` `generateAndSendNewPassword` (updatePassword after sendPasswordMail) |
| PR 3204 | Paper dialog timeouts and email argument parsing | handoff | authme-paper-common in upstream; fork equivalent is `authme-spigot/**` (restricted). Scoped tests cannot run the Paper module |
| PR 3128 | restore 1.8 legacy support | handoff | `authme-spigot-1.8/**` (restricted) |
| PR 3143 | send premium list via triggering player, persist non-chunked list | part covered, part handoff (round 3) | triggering-player fallback already in `authme-core/.../service/bungeecord/BungeeReceiver.java` `sendPremiumList` (carrier = player when no online player). The non-chunked persistence lives in `VelocityProxyBridge`/`BungeeProxyBridge` (proxy bridges, avoided this round) |
| PR 3173 | Floodgate auto login/register hook | handoff (feature) | `process/join/**` restricted; new feature, needs maintainer decision |
| PR 3151 | postpone prompt | handoff (round 3: not doable in core+spigot; needs authme-bungee, authme-velocity and `data/limbo/**`, restricted) |
| PR 3150 | per-player session disable permission | reject for now (feature) | new permission node, needs policy decision |
| PR 3096 | login/logout event tracking in proxy modules | reject for now (feature) | new API events, not a fix |
| PR 3196 | Czech translation rewrite | reject | translation churn of `messages_cz.yml`, owned by translators |

## Dependabot PRs (11 open)

| Upstream ref | Summary | Decision | Note |
| --- | --- | --- | --- |
| #3190-#3200 (11 PRs) | paper-api, sqlite-jdbc, checker-qual, enforcer, surefire, jacoco, mariadb, mysql, packetevents, velocity-api 3.4.0 to 4.3.1 | handoff | pom.xml is off-limits in this task. velocity-api 4.3.1 is an upgrade and is allowed; never downgrade to 3.x |

## Issues (37 open)

| Issue | Summary | Decision | Our commit / file |
| --- | --- | --- | --- |
| #3153 | password recovery changes DB before email send | covered | `PasswordRecoveryService.generateAndSendNewPassword` |
| #3094 | teleportUnAuthedToSpawn / ForceSpawnLocOnJoin | integrate pending | see `003d73e53` row |
| #3157, #3067 | `/email add` completion broken, cannot add email | handoff (round 3) | #3157 completion is generated by the Paper brigadier registrar in `authme-spigot/.../platform/PaperBrigadierCommandRegistrar.java` (spigot, avoided). #3067 runs through `process/email/AsyncAddEmail.java` and `Management.performAddEmail` (restricted/avoided). Command args in `CommandInitializer.java:321-323` are `MANDATORY` and look correct; no provable core-only defect found |
| #3205, #3112, #3100, #3088, #3081, #3055, #3031 | feature requests and open UX/security questions | backlog | not triaged in depth |
| #3159, #3126, #3090, #3086 | Velocity premium and keepOfflineUuid problems | handoff (round 3: not provable in core-only scope; proxy bridges avoided) |

## Test status

- Drafted red-green test for `003d73e53` in `TeleportationServiceTest` was reverted; nothing from it is committed.
- Scoped Maven runs (`JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64 mvn -o -T1 test -pl authme-core -Dtest=...`) were blocked in this session by a Bash PreToolUse hook that requires build output to go through ctx_execute, which the operator rules forbid. No test was run, so no pass is claimed.
- Next step: run the scoped test red on the drafted case, port the 8-line change, then run green.

## Round 4: PR 3151, issues 3157, 3067, 3159, 3126, 3090, 3086

Checked against upstream `AuthMe/AuthMeReloaded` (read-only) and this branch's sources.

| Item | Decision | Evidence |
| --- | --- | --- |
| PR 3151 (postpone login/register prompt) | already covered | Registration reminder already delays via `RegistrationSettings.REGISTER_MESSAGE_DELAY`, checks `DataSource.isAuthAvailable` async and re-checks auth before sending (`LimboPlayerTaskManager.RegistrationMessageTaskHandle`), with the upstream delay/suppress tests in `LimboPlayerTaskManagerTest`. `PreJoinDialogService` already keys state by session (`openSession`/`consumeSession`). `OnJoinVerifier.checkSingleSession` already compares online names case-insensitively. Bungee `PreLoginEvent` and `PremiumVerificationManagers` (PacketEvents optional) are already present. Upstream's remaining hunks are the same refactor. |
| #3157 (Paper Brigadier `/email add` completion) | rejected, not reproduced | `PaperBrigadierCommandRegistrar` already routes `email add` to a greedy fallback. `CommandMapper.getTabCompletions` returns nothing past two parts, which is the expected result after a trailing space. Static reading found no defect a unit test can pin. Needs a live Paper client check before any fix. |
| #3067 (`/email add` with `@`) | already covered | `PaperBrigadierCommandRegistrarTest.shouldAcceptAtSignInEmailAddArguments` pins the greedy `email add` fallback that accepts `@`. |
| #3159 (after auto login, no chat/commands) | already covered / not a Velocity defect | Reporter runs a standalone Paper server with no proxy, so the Velocity code path does not apply. Auto-login acknowledgement is covered by `VelocityIssue3159Test`. |
| #3126 (pets and skin heads with keepOfflineUuidCompatibility on Velocity) | already covered | `Velocity3126Test` covers forwarding the offline UUID while keeping premium identity for verification. |
| #3090 (premium verification fails with keepOfflineUuidCompatibility on Velocity) | already covered | `VelocityIssue3090Test` checks that `perform.login` carries the premium UUID to non-auth backends during configuration. |
| #3086 (keepOfflineUuidCompatibility missing from generated Velocity config) | integrated (test added, UNVERIFIED) | Added `VelocityConfigManagerTest.shouldWriteKeepOfflineUuidCompatibilityKeyToGeneratedConfig` and `shouldAddKeepOfflineUuidCompatibilityKeyToExistingConfigWithoutIt`. The key is already a `VelocityConfigProperties` property, so the fix only applies if ConfigMe does not persist it. Orchestrator must run the test; if it fails red, the fix is an explicit save in `VelocityConfigManager`. |
