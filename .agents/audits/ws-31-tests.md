# ws-31 — test-suite waste audit (read-only)

Scope: `/run/media/linsaftw/SDD/GitHub/ArkFlame/.worktrees/ws-31` @ `ws/31-test-audit` (pre-wave baseline).
Method: static inventory, 6/8-line normalized block hashing, test-body hashing, grep for waits/scans/state.
No tests were run (audit only); every item below is a static finding, not a measured timing.

## Summary counts

| Metric | Value |
|---|---|
| Test source files | 414 (core 327, tools 33, spigot 22, api 12, bungee 10, velocity 10, spigot-1.8 0) |
| `@Test` methods | ~1067; parameterized files 137; files with `@BeforeEach/@BeforeAll` 129 |
| `@DisplayName` / `@Disabled` / `@Tag` | 0 / 0 / 0 (method-name-only style, consistent) |
| Duplicate 6-line blocks | 171 groups; 8-line blocks repeated across ≥2 files: 30 groups |
| Byte-identical test bodies across different files | 3 groups |
| Tests whose only assertion is `verify(...)` | 504 (review, do not bulk-delete) |
| Reflection field/method accesses in tests | 53 across 22 files |
| Direct waits / async timeouts | 10 sites, up to 5 s each |
| Full source-tree class scans | 6 sites (`ClassCollector` self-describes as "very slow approach") |

## Per-package duplication table

| Package / module | Files | Main waste | Helper to create |
|---|---|---|---|
| `core/security/crypts` | 32 | none — 32 subclasses already share `AbstractEncryptionMethodTest`; keep | – (already clean) |
| `core/listener` | 19 | cancel/no-cancel assertion block ×5; two player-mock helpers | `TestPlayerFixtures`, `assertCancelledOnlyWhen` |
| `core/command` (+30 subpackage) | 30+ | same 5 mocks + handler construction in 2 classes; usage-message test ×6 | `CommandHandlerFixture`, parameterized usage-message contract |
| `core/service` | 25 | same 4 mocks + logger + `new SessionService` in 2 classes | `SessionServiceFixture` parent |
| `core/datasource` | 23+9 | 6 overlapping full-tree scans; shared `jdbc:h2:mem:test` | cached `ClassCollector`, per-test DB reset |
| `core/permission`, `settings/properties` | 11+5 | overlapping source scans | cached `ClassCollector` |
| `spigot/listener` | 19 | listener+mock+`setField` block ×7 in one file; 2 near-identical API variants | `PaperDialogFlowFixture`, shared listener contract |
| `spigot/platform` | 5 | identical listener-list assertion ×4 | `expectedListeners()` |
| `bungee` / `velocity` | 10 / 10 | mirrored fixtures, config YAML, bridge helper, verifier tests | shared proxy test contract + payload assertion |
| `tools` vs `core` | 33 / 327 | `ClassCollector.java` (165 lines) and `TestHelper` copied | one collector, one TestHelper via test-jar/source link |

## Top 30 actionable items (file:line)

1. `core/.../ClassCollector.java:127-165` == `tools/.../ClassCollector.java:127-165` (165 identical lines) — keep one.
2. `core/.../TestHelper.java:53,79,102,118,131` vs `tools/.../TestHelper.java:15-30` — duplicate constants + `returnDefaultsForAllProperties`.
3. `bungee/.../ProxyTestFixtures.java:14-39` vs `velocity/.../ProxyTestFixtures.java:14-50` — `message`/`chunkPayload` identical.
4. `bungee/.../ExternalLoginHookContractTest.java:19-33` vs `velocity/...:19-33` — identical reflection pin, names differ.
5. `bungee/.../premium/ProxyPremiumLoginVerifierTest.java:26-53` vs `velocity/...:18-46` — 3 identical test bodies, TTL only differs.
6. `core/.../command/CommandHandlerTest.java:45-53` vs `CommandParsingEdgeCaseTest.java:29-45` — same mocks + construction.
7. `core/.../service/SessionServiceTest.java:36-50` vs `SessionServicePendingPremiumTest.java:37-53` — same mocks/logger/setup.
8. `bungee/.../BungeeProxyBridgeTest.java:599-607` vs `velocity/.../VelocityProxyBridgeTest.java:728-736` — 5 s sleep-poll.
9. `bungee/.../BungeeProxyBridgeTest.java:644-651` vs `velocity/.../VelocityProxyBridgeTest.java:774-782` — identical HMAC/payload assertion.
10. `bungee/.../BungeeConfigManagerTest.java:44-64` vs `velocity/.../VelocityConfigManagerTest.java:53-70` — duplicated YAML fixture.
11. `spigot/.../PaperPlatformAdapterTest.java:74-77`, `FoliaPlatformAdapterTest.java:76-79`, `Spigot121PlatformAdapterTest.java:66-69`, `core/.../AbstractSpigotPlatformAdapterTest.java:160` — same listener list.
12. `spigot/.../PaperDialogFlowListenerTest.java:96-106,325-335,363-373,404-414,445-459,534-546,569-583` — setup block ×7.
13. `spigot/.../PaperDialogFlowTestSupport.java:39-58` vs `core/.../ReflectionTestUtils.java:29-61` — two `setField` implementations.
14. `core/.../listener/TestPlayerUtils.java:22-40` vs `core/.../service/TestPlayerFactory.java:17-22` — two player helpers in one module.
15. `core/.../EntityPickupItemListenerTest.java:51`, `core/.../EntityListenerTest.java:142,208`, `spigot/.../PlayerSignOpenListenerTest.java:44`, `PlayerOpenSignListenerTest.java:44` — same cancel assertion.
16. `spigot/.../PlayerOpenSignListenerTest.java:33-49` vs `PlayerSignOpenListenerTest.java:33-49` — same test for 2 API variants; parametrize.
17. `spigot/.../PaperPlayerSpawnLocationListenerTest.java:36-50` vs `FoliaPlayerSpawnLocationListenerTest.java:36-48` — duplicate spawn fixture.
18. `velocity/.../VelocityIssue3090Test.java:50-56` vs `Velocity3126Test.java:68-74` — duplicate payload decode; reuse item 9 helper.
19. `core/.../listener/PlayerListenerTest.java` (989 lines) and `spigot/.../PaperDialogFlowListenerTest.java` (889 lines) — split by behavior, cheaper setup.
20. `core/.../util/expiring/ExpiringMapTest.java:67` — `Thread.sleep(300)` for 200 ms TTL; injectable clock.
21. `core/.../security/totp/TotpAuthenticatorTest.java:159` — `Thread.sleep(300)` after latch; use explicit barrier.
22. `core/.../datasource/CacheDataSourceConsistencyTest.java:138` — `Thread.sleep(500)` inside stub; use latch.
23. `core/.../security/totp/GenerateTotpServiceTest.java:101` — `Thread.sleep(2L)`; nondeterministic.
24. `velocity/.../VelocityIssue3116Test.java:48` (`timeout(4000)`), `spigot/.../PaperDialogFlowListenerIssue3146Test.java:80,117` (`timeout(1500)`) — prefer latches.
25. `core/.../ClassesConsistencyTest.java:47`, `ListenerConsistencyTest.java:32`, `PermissionConsistencyTest.java:50`, `SettingsClassConsistencyTest.java:37`, `api/.../ApiEventsConsistencyTest.java:53`, `tools/.../CheckTestMocks.java:33` — cache one scan per module.
26. `core/.../datasource/AbstractH2DataSourceIntegrationTest.java:56` — shared `jdbc:h2:mem:test`; reset schema per test.
27. `core/.../SettingsConsistencyTest.java:38`, `SettingsIntegrationTest.java:38`, `HashAlgorithmIntegrationTest.java:35` — mutable static fields; reset in `@AfterAll`.
28. `core/.../command/executable/{changepassword/ChangePasswordCommandTest.java:158, email/AbstractEmailCommandTest.java:56, email/RecoverEmailCommandTest.java:190, login/LoginCommandTest.java:70, unregister/UnregisterCommandTest.java:106, verification/VerificationCommandTest.java:141}` — one parameterized contract; keeps all 6 assertions.
29. `core/.../AuthMeInitializationTest.java:80,146,199` — mutable static `dataFolder` + verify-only tests; reset state, add behavior assertion.
30. `core/.../listener/ServerListenerTest.java:98,111` — pure forwarding verifies among 504 such methods; sample-review, do not delete wholesale.

## Structural notes

- No live external servers found: MySQL/Postgres tests use in-memory H2 via `SqlDataSourceTestUtil.java:20-26`; `GeoIpServiceTest` mocks `HttpURLConnection` (`:191`). No network dependency.
- Slowest candidates by construction: crypts `Argon2Test`/`BCrypt*`/`Pbkdf2*` (already gated by `project.skipExtendedHashTests`, `AbstractEncryptionMethodTest.java:34-36`), consistency scans (item 25), polling awaits (items 8, 24).
- Wrong-package smell: `service/TestPlayerFactory.java` is used by `command/executable/authme/GetIpCommandTest.java:61,78` and `listener`-adjacent tests; `listener/TestPlayerUtils.java` is used across command/process/security. Consolidate to `fr.xephi.authme` root test package.

## Skipped / risks

- No coverage deletion proposed; every merge above preserves the named assertions.
- Cross-module helpers require a test-jar or shared test source; if that is out of scope, at minimum align names/fixtures per item.
- Timing items 20-24 are static suspicions only — profile before claiming speedup.
