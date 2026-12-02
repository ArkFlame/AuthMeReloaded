# Workstream registry

Snapshot: final code state `d316d0e6f` (merge of WS-232); verified by
`integration-final14.log` (2,803 tests, 0 failures/errors, 58 skipped). This registry is current for
the WS-233 docs-only finalization, which inherits that reactor.
Every hash below
was checked with `git cat-file -t <hash>`; merged rows use the merge/first-landing commit on `master`
(fast-forwards use the tip itself), and the outcome names the branch tip where it differs. `n/a`
means no own commit. WS-158, WS-170, WS-185, WS-216, WS-228 and WS-233 are docs-only, so the code
evidence is unchanged.

Statuses: `verified` = merged and covered by the earlier authoritative reactor
(`integration-final3.log`, FINAL3_EXIT=0); `merged` = landed and covered by an authoritative reactor
(`integration-final4.log` for rows through WS-157, `integration-final12.log` at `7d73d4346` for
WS-159..WS-215, `integration-final13.log` at `cd0970a9b` for WS-217..WS-228, `integration-final14.log`
at `d316d0e6f` for WS-229..WS-232), including docs-only
rows; `audit` = read-only report merged with the same coverage;
`reported` = commit/report on a branch, never merged; `planned` = never opened; `n/a` = opened but
produced no own commit.

| ID | Scope (owned paths / theme) | Branch | Hash | Status | Outcome (one line) |
|---|---|---|---|---|---|
| WS-01 | `authme-api/src/{main,test}` | ws/01-api | ea96e848c | verified | Event constructors gained documented non-null guards; WS-53 later restored intentional nulls. |
| WS-02 | `authme-core/.../settings` | ws/02-settings | b71416dd2 | verified | Deprecated-key migration fixed and settings reload made atomic without changing keys or defaults. |
| WS-03 | `authme-core/.../datasource` | ws/03-datasource | 3863faeb3 | verified | SQLite migration connection leak closed and reflective access removed. |
| WS-04 | `authme-core/.../data` except `limbo` | ws/04-data | 197f74d02 | verified | Captcha codes serialized and single-use; data caches made consistent and bounded. |
| WS-05 | `authme-core/.../data/limbo` | ws/05-limbo | 20242cb58 | verified | Disabled limbo tasks are cancelled and stored state cannot leak through stale tasks. |
| WS-06 | `authme-core/.../process` (join, login, quit) | ws/06-process-login | b93bcc4d5 | verified | Bounded quit-in-progress marker shared by join, login and quit paths. |
| WS-07 | `authme-core/.../process` (register, email, changepassword, logout, unregister) | ws/07-process-account | 069988635 | verified | Password change revokes the resumable session and account processes reuse lookups. |
| WS-08 | `authme-core/.../security/crypts` | ws/08-crypts | 7b6eea51f | verified | SaltBytes uses one shared thread-safe SecureRandom instead of per-hash generators. |
| WS-09 | `authme-core/.../security` (root, totp) | ws/09-security | 5856f38ab | verified | TOTP inputs guarded before cache access; replay handling hardened. |
| WS-10 | `authme-core/.../command` (root + help) | ws/10-command-core | eafa572b3 | verified | Case-insensitive alias lookup maps built once in the CommandMapper constructor. |
| WS-11 | `authme-core/.../command/executable/authme` | ws/11-command-admin | 8317fcd0b | verified | Admin commands normalize names once with `Locale.ROOT`. |
| WS-12 | `authme-core/.../command/executable` (account commands) | ws/12-command-account | c509c18c5 | verified | TOTP confirmation looks up the pending key once and validates against that value. |
| WS-13 | `authme-core/.../command/executable` (captcha, email, premium, verification) | ws/13-command-extra | 90cee80ae | verified | Verification command avoids needless player lookups on the mail failure path. |
| WS-14 | `authme-core/.../service` (Bukkit, teleport, session, common, validation, Mojang, GeoIp, AntiBot, backup, migration) | ws/14-service-core | bb9fc6150 | verified | Floodgate reflection handles resolved once instead of per call. |
| WS-15 | `authme-core/.../service` (premium, email, recovery, dialog, proxy, hooks) | ws/15-service-extra | e34f9798b | verified | Proxy login requests reject non-Mojang UUIDs and nameless players before trust. |
| WS-16 | `authme-core/.../listener` | ws/16-listener | 379a758b6 | verified | Pre-login listener rejects null addresses with the existing kick message. |
| WS-17 | `authme-core/.../platform`, `.../proxy` | ws/17-platform | e550186f1 | verified | Lazy packet-interception adapter uses safe double-checked locking. |
| WS-18 | `authme-core/.../util`, `.../task` | ws/18-util | e4191ebfd | verified | AtomicIntervalCounter replaced synchronized methods with a lock-free CAS loop. |
| WS-19 | `.../initialization`, `AuthMe.java`, `ConsoleLogger.java`, `.../api` (core impl) | ws/19-kernel | ca419493f | verified | Idempotent enable, separated startup phases and deterministic adapter selection. |
| WS-20 | `authme-core/.../message` | ws/20-message | aca6c1c49 | verified | Message placeholder replacement dropped a redundant scan. |
| WS-21 | `authme-core/.../permission`, `.../output`, `.../mail` | ws/21-permission | ac99c626f | verified | Mail template values are HTML-escaped before substitution. |
| WS-22 | `authme-spigot` module | ws/22-spigot | 119b3f5cf | verified | ViaVersion API reflection resolved at most once with a small support listener. |
| WS-23 | `authme-bungee` module | ws/23-bungee | 8319035ae | verified | Bungee bridge handlers and schedulers guarded against shutdown. |
| WS-24 | `authme-velocity` module | ws/24-velocity | f196fd27e | verified | Velocity bridge unregisters channels and blocks post-shutdown retries. |
| WS-25 | `authme-tools` module | ws/25-tools | 417e04126 | verified | TagReplacer quotes regex replacements and caches tag results. |
| WS-26 | build: poms, shade, profiles, CI config | ws/26-build | 2b8723db0 | verified | Reproducible builds via a pinned `project.build.outputTimestamp`. |
| WS-27 | tests: shared fixtures, dedup, organization | ws/27-test-infra | 0b8cfc7aa | verified | ClassCollector caches immutable per-root class snapshots. |
| WS-28 | docs: README, ARCHITECTURE, config docs, AGENTS upkeep | ws/28-docs | f91de8c12 | verified | Created `docs/REMASTER.md` with the module map and lean goals. |
| WS-29 | read-only perf/memory/reliability audit (`.agents/audits/ws-29.md`) | ws/29-audit | f54c8a490 | audit | Baseline perf/reliability backlog; several findings drove later WS-43..56 fixes. |
| WS-30 | read-only semantic regression review (`.agents/audits/ws-30-review.md`) | ws/30-review | 2971a6fdb | audit | Found swallowed Hikari SQLException and stale password cache; assigned to WS-49 and WS-52. |
| WS-31 | read-only test-suite waste audit (`.agents/audits/ws-31-tests.md`) | ws/31-test-audit | 631100d26 | audit | Catalogued 414 test classes and 30 dedup actions for later test waves. |
| WS-32 | data deep pass | ws/32-data-deep | ec787ae50 | verified | Tempban counting and purge guard made atomic; data suite 143/143. |
| WS-33 | purge deep dive | ws/33-purge-deep | 67d6ce77a | verified | Purge guard claimed atomically before the asynchronous database lookup. |
| WS-34 | never opened | — | n/a | planned | No branch, no commit; slot intentionally unused. |
| WS-35 | never opened | — | n/a | planned | No branch, no commit; slot intentionally unused. |
| WS-36 | test-only cleanup: data, message, permission | ws/36-test-data | 62a71ff04 | verified | Added concurrent test support helper and deduplicated data tests. |
| WS-37 | test hygiene: process + security | ws/37-test-process | 03069417f | verified | Shared process/security test fixtures replaced repeated mocks. |
| WS-38 | test dedup: datasource, util, API | ws/38-test-ds-util | 4e8a646bd | verified | SqlDataSourceTestUtil became the single fixture for shared datasource concepts. |
| WS-39 | test cleanup: listeners | ws/39-test-listener | 5710390a0 | verified | `TestPlayerUtils.mockInline` replaced 76 inline mock-maker call sites. |
| WS-40 | test cleanup: platform, proxy | ws/40-test-platform | 3a6d536bf | verified | Shared PremiumNames fixture for proxy test families. |
| WS-41 | test dedup: bungee, spigot | ws/41-test-proxy | 630f2e2fd | verified | Bungee/Spigot test fixtures consolidated without changing test coverage. |
| WS-42 | test cleanup: mail, output | ws/42-test-mail | ec4d5ed3c | verified | Mail/output tests halved wall time with shared fixtures and more cases. |
| WS-43 | util deep pass | ws/43-util-deep | 59e0ba4ee | verified | Expiring caches accept an injected clock for deterministic tests. |
| WS-44 | async backups, buffered console logging | ws/44-backup-console | 1abb15757 | verified | Backups moved to a bounded daemon executor; console writer buffered. |
| WS-45 | quit / session DB work | ws/45-quit-session | 919ef3d17 | verified | Quit path uses one cached PlayerAuth snapshot instead of two lookups. |
| WS-46 | limbo I/O: remove synchronous JSON writes on join/quit | ws/46-limbo-io | 3f16f6d98 | verified | Limbo persistence fronts a bounded LRU cache and single-thread writer. |
| WS-47 | TOTP replay cache | ws/47-totp-lock | 44570c7b7 | verified | Replay codes claimed atomically from a bounded cache instead of a global monitor. |
| WS-48 | reuse dialog click processors | ws/48-dialog-proc | 4212b1c5d | verified | Dialog click processors reused instead of allocated per click. |
| WS-49 | datasource reliability | ws/49-ds-reliability | fc10261cb | verified | SQLException from `sqlExtension.extendAuth` is logged with context, not swallowed. |
| WS-50 | config layout and validation | ws/50-config-layout | c21cddf6f | verified | Deterministic config grouping and validation; keys and defaults unchanged. |
| WS-51 | deterministic initialization lifecycle | ws/51-init-lifecycle | 7ac134912 | verified | Settings loaded once; initialization phases are deterministic and logged. |
| WS-52 | changepassword stale-cache race | ws/52-changepw-cache | 8fc84c5ff | verified | Async password change re-reads auth and updates the cache with the player name. |
| WS-53 | event-constructor API compatibility | ws/53-api-compat | c88035142 | verified | Thirteen public event constructors accept null again with no signature changes. |
| WS-54 | command registration and dispatch | ws/54-command-dispatch | c71ef3d89 | verified | Duplicate command labels are non-fatal; lookup uses one dispatch table. |
| WS-55 | crypts charset handling | ws/55-crypts-charset | a813f3f46 | verified | Reviewed charset defect already fixed on this branch; no observable change. |
| WS-56 | service caches and hot-path lookups | ws/56-service-caches | a2a038779 | verified | Country lists and other service lookups read once per validation. |
| WS-57 | message/output performance and correctness | ws/57-message-output | 5373373eb | verified | Bounded message caches split by language with safe fallbacks. |
| WS-58 | listener CPU/allocation and event edge cases | ws/58-listeners-deep | c95e5d5e3 | verified | Listeners early-return on blank names before cache, DB and permission lookups. |
| WS-59 | docs: remaster guide and agent guidance | ws/59-docs-remaster | 09dceb46f | verified | README and remaster guide refreshed with platform and test baselines. |
| WS-60 | flaky test cleanup | ws/60-test-flake | a6f5e4962 | verified | Sleep-based synchronization replaced with deterministic test fixtures. |
| WS-61 | permission and mail hot paths | ws/61-permission-mail | 6ff67c20b | verified | LuckPerms primary-group lookup reduced to one manager call. |
| WS-62 | data auth cache | ws/62-data-auth-cache | 5f9fc0b3a | verified | PlayerCache bounded to 10,000 entries; later follow-up merge `163fa70e7` added report/cache notes. |
| WS-63 | task scheduler | ws/63-task-scheduler | 1a0eac270 | verified | PeriodicTaskRegistry gives keyed, idempotent task registration. |
| WS-64 | spigot platform | ws/64-spigot-platform | d141aa5b5 | verified | Velocity forwarding access resolved reflectively for Paper platforms. |
| WS-65 | never opened | — | n/a | planned | No branch, no commit; slot intentionally unused. |
| WS-66 | AuthMe reload | ws/66-authme-reload | 45ac44e4f | verified | Single-pass `reloadPlugin()` refreshes config, logger and warnings together. |
| WS-67 | proxy deep pass | ws/67-proxy-deep | b880d18f3 | verified | Bridge pending maps and sets bounded to 256 entries. |
| WS-68 | tools hardening | ws/68-tools-hardening | c258b3a57 | verified | TagReplacer append paths preserve each tag body without regex corruption. |
| WS-69 | database schema | ws/69-db-schema | 2cd23a6d8 | verified | Index migrations added for scanned LAST_IP, LAST_LOGIN and EMAIL columns. |
| WS-70 | command hot path | ws/70-command-hotpath | 99dccd58f | verified | CommandMapper registration uses ordered, first-wins label maps. |
| WS-71 | test dedup, second pass | ws/71-test-dedup-2 | b5d98f1e9 | verified | Shared SessionService test fixture removed duplicated mock setup. |
| WS-72 | startup tests | ws/72-startup-tests | 8fad4da5d | verified | StartupTestExtension centralizes logger setup and teardown. |
| WS-73 | API deep pass | ws/73-api-deep | 4d54d8a08 | verified | Shared API event fixtures for addresses and item stacks. |
| WS-74 | command tests | ws/74-command-tests | 94d28b740 | verified | CommandTestFixtures consolidates sender, permission and player mocks. |
| WS-75 | verification semantics | ws/75-verification-semantics | f58dbb765 | verified | Public Result enum replaces ambiguous verification outcomes. |
| WS-76 | proxy HMAC verification | ws/76-proxy-hmac | 2aa21c750 | verified | performLogin rejects blank type, name and HMAC before processing. |
| WS-77 | Spigot 1.8 audit | ws/77-spigot18 | 8e08421e6 | verified | Branch `3967319d8` merged as a docs-only audit report at `8e08421e6`; no source defects found. |
| WS-78 | docs: registry, sessions, integration, remaster guide | ws/78-docs-final | 07f7e78fd | verified | Registry rebuilt from verified branches, merges and report files. |
| WS-79 | read-only remaining technical-debt audit | ws/79-debt-audit | 5b310d59f | audit | 19 findings (4 P1) catalogued; P1 items later fixed by WS-94..97 and WS-102. |
| WS-80 | read-only concurrency and lifecycle audit | ws/80-concurrency-audit | 21b31a9cd | audit | Found session monitor, limbo lifecycle, shutdown waits and lock contention; drove WS-93..98. |
| WS-81 | read-only perf/allocation/DB audit | ws/81-perf-audit | 6715621b1 | audit | 13 findings; confirmed earlier fixes and isolated remaining join/login hot paths. |
| WS-82 | read-only post-dedup test audit | ws/82-test-audit | 99aa49fc9 | audit | 6 findings; two flaky assertions and four duplication items for later test waves. |
| WS-83 | mail deep pass | ws/83-mail-deep | da9521eb7 | verified | Email templates rendered in one pass into one immutable result. |
| WS-84 | process register / email | ws/84-process-register | aee533e4d | verified | Registration snapshots the player name once; later merge fixed a test fixture. |
| WS-85 | util core | ws/85-util-core | 655c15c96 | verified | IP helpers guard null/blank input and avoid needless address resolution. |
| WS-86 | residual service hardening | ws/86-service-residual | 1edacfe0c | verified | FloodgateService uses constructor injection and SettingsDependent. |
| WS-87 | login hot path, second pass | ws/87-process-login | b0b361f5b | verified | Login success messages no longer repeat per-player lookups. |
| WS-88 | join hot path, second pass | ws/88-process-join | f909dfc48 | verified | Per-process joining set prevents overlapping joins and clears in `finally`. |
| WS-89 | test determinism cleanup | ws/89-test-determinism | f7c090174 | verified | Negative wall-clock assertions removed from platform adapter tests. |
| WS-90 | Spigot dialog/platform test fixtures | ws/90-spigot-test-fixtures | b244a4493 | verified | One PaperDialogFlow fixture replaces repeated inline mocks. |
| WS-91 | captcha hardening | ws/91-captcha | cbcb44904 | verified | Captcha codes can be cleared by normalized name on shared paths. |
| WS-92 | process root | ws/92-process-root | 5344dabf1 | verified | Force-login normalization computed only where needed. |
| WS-93 | SessionService monitor scope | ws/93-session-lock | 924500d15 | verified | Synchronization narrowed to the session-claim block; no JDBC under the monitor. |
| WS-94 | batched quit update | ws/94-quit-batch | 9ce7b1e42 | verified | One `updateOnQuit` statement replaces up to four quit writes. |
| WS-95 | DB row mapping | ws/95-db-rowmap | 3778735ab | verified | Column indices resolved once from metadata instead of per row by name. |
| WS-96 | shutdown/reload lifecycle | ws/96-shutdown-lifecycle | 646ff72ab | verified | Disable drains workers on a daemon thread with a bounded 2 s join. |
| WS-97 | packet setup lock and ender pearl tracking | ws/97-packet-pearls | d9211b22b | verified | `setup()` lock narrowed; pearls tracked by shooter instead of world scans. |
| WS-98 | cache/disk lock contention | ws/98-cache-locks | 30a0a91dc | verified | Limbo file locks stripped by segment and write flags kept consistent. |
| WS-99 | message hot path | ws/99-message-hotpath | 04e190804 | verified | Messages caches settings once as SettingsDependent; lookups reuse cached state. |
| WS-100 | GeoIP cache and reader lifecycle | ws/100-geoip-cache | b03543354 | verified | Bounded 512-entry GeoIP positive cache with reader built outside the lock. |
| WS-101 | datasource query batching | ws/101-ds-query-batch | fbf45117c | verified | `getAllAuths` batches lookups into one id-keyed map instead of per-row queries. |
| WS-102 | proxy.started handshake retry cap | ws/102-proxy-retry-cap | 562e9b4ce | verified | Deferred handshake retries capped at 10 with one terminal warning. |
| WS-103 | reflection failure diagnostics | ws/103-reflection-logs | 8adb9e500 | verified | Reflection failures logged once at FINE instead of repeated stack traces. |
| WS-104 | limbo I/O continuation | ws/104-limbo-io-check | e11d7a0a3 | verified | Limbo reads served from a bounded snapshot with off-thread persistence. |
| WS-105 | debt sweep | ws/105-debt-sweep | a848f09ef | verified | Converter builder duplication removed and stale debt items swept. |
| WS-106 | test-only hygiene | ws/106-hygiene | 0fa43181b | verified | Unused test imports removed and silent catches replaced with assertions. |
| WS-107 | dialog close sweep + logger reset | ws/107-dialog-sweep | ea34c13d8 | verified | Dialog close removes one session by UUID in O(1); logger reset made testable. |
| WS-108 | command purge accuracy | ws/108-command-purge | 857ff9092 | verified | Duplicate labels warn once and purge logs counts it can actually prove. |
| WS-109 | premium cleanup | ws/109-premium-cleanup | 8fedfb0cc | verified | Premium-name flush coalesced behind a dirty flag with at most one queued task. |
| WS-110 | final review | ws/110-final-review | n/a | n/a | Read-only final review; branch has no own commit beyond the WS-101 merge. |
| WS-111 | config/docs consistency audit | ws/111-config-docs-audit | 435bfb0e1 | audit | Tip `b78680570`: ten config/doc findings (14 stale generated keys) merged; WS-114 corrected the drift. |
| WS-112 | final reactor fixes | ws/112-final-fixes | f9a7e72fe | verified | Four final reactor defects fixed; focused core tests green and final reactor green. |
| WS-113 | docs: registry, sessions, integration, remaster guide | ws/113-docs-refresh | cc5b4a0cc | verified | Branch tips `258f749bd`/`c073154d6` merged; final docs refresh for WS-01..112. |
| WS-114 | docs: config/build consistency | ws/114-docs-fix | 83bb073f7 | verified | Branch `781a6ad09` merged: regenerated config docs, fixed module counts, added empty-config defaults test. |
| WS-115 | join reconnect with stale quit marker | ws/115-join-reconnect | a5ae35d54 | verified | Branch `974f167cd` merged: reconnect retries a stale quit marker five times instead of dropping the join. |
| WS-116 | limbo/verification races | ws/116-limbo-verification | ed428aa3d | verified | Branch `f43ae3ab1` merged: stale limbo writes and in-flight verification codes cannot survive reload/unverify. |
| WS-117 | backup feedback thread | ws/117-backup-feedback | 9ea288cb2 | verified | Branch `496521264` merged: backup feedback runs on the main thread, not the backup executor. |
| WS-118 | logger shutdown ordering | ws/118-logger-disable | 5d4ddf8cd | verified | Branch `ae3a72d51` merged: logger stays alive until core disable so the final disabled line is logged. |
| WS-119 | docs: final registry, sessions, integration, remaster guide | ws/119-final-docs | 5b6ce72a1 | verified | Docs-only branch fast-forward merged at `5b6ce72a1`; reactor evidence is for code state `5d4ddf8cd`. |
| WS-120 | deterministic AtomicIntervalCounter test | ws/120-test-determinism | faeeb75ea | merged | Fast-forward of tip `faeeb75ea`: injected clock seam replaces wall-clock dependence. |
| WS-121 | command execution, second pass | ws/121-command-exec | 06b364dde | merged | Tip `6a8b8cbea`: null/blank-safe command arguments and one name snapshot per command. |
| WS-122 | security core hardening | ws/122-security-core | 042d39445 | merged | Tip `d8c8a3cc5`: null/blank hash, HMAC and name inputs rejected; seven new cases. |
| WS-123 | catch/resource reliability debt | ws/123-catch-resources | 96fde9eb2 | merged | Tip `a8555c765`: silent catches logged with context; SQLite connection closed on failed init. |
| WS-124 | cached quit batching | ws/124-cache-batch | effa14ab7 | merged | Tip `b612aa5d3`: cached quit writes use one snapshot and one delegate call. |
| WS-125 | recurring/background task audit | ws/125-task-cleanup | ce000f0f5 | merged | Tip `4501f8130`: per-handle failure isolation; `close()` cancels every registry handle. |
| WS-126 | settings migration completeness | ws/126-settings-migration | abf77fdb0 | merged | Tip `dad5d58f0`: one comment snapshot; generated config covers every plugin property. |
| WS-127 | proxy test deduplication | ws/127-proxy-tests | 213f897a8 | merged | Tip `7ef5f7019`: shared proxy fixtures; fixed-timeout waits removed. |
| WS-128 | Spigot listener hot paths, second pass | ws/128-spigot-listeners | ef77fe00f | merged | Tip `421eab78a`: ViaVersion probe and chat predicate cached; blank spawn names guarded. |
| WS-129 | read-only dead/duplicate code audit | ws/129-dead-code-audit | 21b41f11e | audit | Tip `1fc3104fb`: eight ranked findings; drove WS-154, WS-156 and WS-157. |
| WS-130 | slow test setup/allocation cleanup | ws/130-slow-tests | 394ed63c8 | merged | Tip `3c85b453f`: static Ipb4/hash fixtures replace repeated slow setup. |
| WS-131 | listener hot path, second deep pass | ws/131-listener-hotpath | a04cb0545 | merged | Tip `9a154de5d`: irrelevant events exit early; hot-path lookups cached. |
| WS-132 | email recall lifecycle | ws/132-email-recall | f6f042141 | merged | Tip `48600f3cb`: keyed `PeriodicTaskRegistry`; recall failures isolated. |
| WS-133 | read-only dependency/jar-size audit | ws/133-dependency-audit | 799c27448 | audit | Tip `f71ea4202`: ranked dependency and shaded-jar reduction candidates. |
| WS-134 | read-only async executor audit | ws/134-executor-audit | 1bead59b3 | audit | Tip `5f85b709a`: executor leaks and shutdown hazards; drove WS-142 and WS-143. |
| WS-135 | Bukkit hooks and capability caching | ws/135-bukkit-hooks | 6659a2407 | merged | Tip `16c461c6f`: server/PluginManager lookups cached; hook lifecycle synchronized. |
| WS-136 | external-database converter hardening | ws/136-converters | 4f40d4f65 | merged | Tip `5529b233d`: per-row isolation with context; JDBC resources always closed. |
| WS-137 | crypts parameter hardening | ws/137-crypts-hardening | 71aa5d4ec | merged | Tip `b1be3c079`: untrusted hash parameters bounded; blank passwords rejected. |
| WS-138 | PacketEvents integration hardening | ws/138-packet-listener | 2fdad0ffc | merged | Tip `df94d31c6` (alias `ws/138-packet-deep`): environment probes cached; cheap listener exits. |
| WS-139 | read-only review of WS-120..138 | ws/139-wave-review | 8fc6a97fb | audit | Tip `87fbd4ae8`: regression review; gaps restored by WS-150 and WS-151. |
| WS-140 | read-only memory/lifecycle audit | ws/140-memory-audit | 784876112 | audit | Tip `fcbd41fe6`: retention and leak findings; drove WS-146 and WS-147. |
| WS-141 | read-only test-quality audit | ws/141-test-quality | 51374edd8 | audit | Tip `069cad052`: inspected findings and XML timings; drove WS-152. |
| WS-142 | Bungee premium futures on shutdown | ws/142-bungee-futures | ddc131be4 | merged | Tip `fb7f5de90`: bounded outstanding verifications; no login hang on shutdown. |
| WS-143 | bounded cache reload executor | ws/143-cache-executor | d922161a6 | merged | Tip `e82cfcf42`: reloads serialized on one bounded executor; late refreshes guarded. |
| WS-144 | premium-name disk I/O isolation | ws/144-premiumnames-io | 77b129f8f | merged | Tip `24b47ec7a`: flushes on a bounded daemon executor with idempotent `shutdown()`. |
| WS-145 | packet cleanup on disable | ws/145-packet-cleanup | 5585f04bc | merged | Tip `907de64d0`: packet service captured before injector reset; log-once diagnostics re-armed. |
| WS-146 | Paper pending teleport futures | ws/146-teleport-futures | 73b6e3c39 | merged | Fast-forward of merged tip `73b6e3c39`: pending teleports cleared on quit and disable. |
| WS-147 | bounded pending cache and log-once reset | ws/147-pending-cache | ce2b945a5 | merged | Tip `16b98436d`: pending cache capped at 10,000; reset reload/disable-safe. |
| WS-148 | SQLite runtime availability | ws/148-sqlite-runtime | be33933d9 | merged | Tip `1b08291e9`: SQLite JDBC delivered at runtime on all platforms. |
| WS-149 | conditional cache removal findings | ws/149-cache-uuid | cf75b28f6 | merged | Tip `f08756d80`: conditional drops atomic; reloaded entries preserved. |
| WS-150 | restore two coverage gaps | ws/150-test-coverage | 2c0e4d497 | merged | Tip `4dd0e2781`: late-dialog completion and shutdown handshake-retry tests restored. |
| WS-151 | ViaVersion reset on unload/reload | ws/151-viaversion-reset | c00f7b39a | merged | Tip `02c162d0a`: cached accessor fails closed and clears both fields on reset. |
| WS-152 | test isolation fixes | ws/152-test-isolation | d398ad52d | merged | Tip `1ce677680`: static globals snapshotted; shared `await` helper; worker latches bounded. |
| WS-153 | proxy shutdown-order tests | ws/153-proxy-shutdown-tests | d5ff7681b | merged | Tip `82935b95d`: shutdown-ordering coverage consolidated into bridge test classes. |
| WS-154 | verified dead-code audit redo | ws/154-dead-code-audit | 3a63ff305 | audit | Tip `aaf8fea14`: verified redo of WS-129 findings; read-only, no code change. |
| WS-155 | geoip2 transitive HTTP exclusions | ws/155-geoip-deps | d204c0a23 | merged | Partial: tip `779584b63`; geoip2 exclusions shipped, googleauth HTTP exclusion BLOCKED (TOTP QR `URIBuilder`). |
| WS-156 | verified dead-code cleanup | ws/156-dead-code-cleanup | 2b089d500 | merged | Fast-forward of tip `2b089d500`: unused accessor/imports/fixture removed; proxy doc refreshed. |
| WS-157 | cross-module dedup | ws/157-cross-module-dedup | fe5c39dfe | merged | Tip `0fc44d0b4`: shared core HMAC secret migration; AES handler dedup skipped for readerIndex safety. |
| WS-159 | TOTP QR URL without Apache HTTP | ws/159-otp-url | a45a6722e | merged | Tip `28a96b6ea`: JDK-only `OtpAuthUrlBuilder`; `httpclient`/`httpcore`/`commons-logging` excluded, Spigot-1.8 jar 34,751,735→33,618,195 bytes. |
| WS-160 | Paper dialog test speed | ws/160-dialog-test-speed | 553c51fc2 | merged | Direct landing of tip `553c51fc2`: late-answer delay 1200→75 ms; PaperDialog class 7.5→4.3 s. |
| WS-161 | IPB4/hash test speed | ws/161-hash-test-speed | 975fb525f | merged | Tip `0926063d5`: same-salt and case assertions once per class; Ipb4 15.6→10.1 s, every-password generation kept. |
| WS-162 | read-only final performance/reliability audit | ws/162-final-audit | d39fe79af | audit | Tip `0b3f5c565`: ranked P0–P3 findings; drove WS-165..WS-169, no code change. |
| WS-163 | binding agent contract after remaster | ws/163-agent-contract | d657b98cd | merged | Tip `d7576e2b6`: DeepSeek-only model policy, hash-verification and docs-only rules, remaster-verification skill. |
| WS-165 | SQLite `updateOnQuit` lock | ws/165-sqlite-lock | 82244c401 | merged | Tip `5f498cbd6`: synchronized override delegating to super closes the async-quit interleave on the single connection. |
| WS-166 | O(1) cache eviction and flush latch | ws/166-cache-eviction | 4ca7c2b2b | merged | Direct landing of tip `4ca7c2b2b`: `evictOne` O(1), no insertion-order scan; `flushScheduled` cleared on rejection. |
| WS-167 | per-result-set column indexes | ws/167-column-indexes | 263122157 | merged | Tip `daf04c6d9`: global synchronized `WeakHashMap` removed; indexes resolved once per result set. |
| WS-168 | limbo write backpressure | ws/168-limbo-backpressure | a7cf59dac | merged | Tip `cda574127`: abort policy classifies load/write/delete, rejected writes retained, load wait 10 s→500 ms. |
| WS-169 | static/config state polish | ws/169-static-config-polish | 115639860 | merged | Merge of tip `dfe9c4c28`: `blankItems` instance field, config headers, `cachedAuthSize()` for statistics. |
| WS-171 | security trust-boundary audit | ws/171-security-audit | 78d7415d3 | audit | Direct landing of tip `78d7415d3`: read-only trust-boundary audit, no code change. |
| WS-172 | packaging/runtime audit | ws/172-packaging-audit | 8945924da | audit | Tip `1974795ae`: read-only packaging/runtime audit, no code change. |
| WS-173 | proxy login trust hardening | ws/173-proxy-trust | 9260d6dfb | merged | Tip `149cf1581`: proxy login trust-boundary hardening. |
| WS-174 | password-reset revocation | ws/174-password-reset | 939a65977 | merged | Tip `195d69963`: password reset revokes sessions and refreshes the cache. |
| WS-176 | command test fixture dedup | ws/176-command-test-dedup | bbc4dd0ae | merged | Tip `f162a8bd8`: shared executable-command test fixtures. |
| WS-177 | Spigot runtime shading | ws/177-spigot-shade | 344d1a166 | merged | Tip `177081042`: runtime libraries shaded into the Spigot jar; PackagingTest skips a stale jar. |
| WS-178 | Bungee runtime audit | ws/178-bungee-audit | 4efdf129c | audit | Tip `6ba50bfea`: read-only Bungee audit (4 findings). |
| WS-179 | Velocity runtime audit | ws/179-velocity-audit | 65e0ff454 | audit | Tip `f287b6785`: read-only Velocity audit (5 findings). |
| WS-180 | Spigot runtime audit | ws/180-spigot-audit | e869f658f | audit | Tip `dc3ff30a2`: read-only Spigot audit. |
| WS-181 | Folia task and dialog shutdown | ws/181-folia-dialog | f5fc311cf | merged | Tip `6910161b6`: Folia one-shot task retention; dialog disable completes pending futures. |
| WS-182 | pre-join claim and forwarding | ws/182-prejoin-forwarding | d7eff7171 | merged | Tip `1083918bf`: pre-join double-click claim, forwarding probe retry, off-thread IP limit query, expired claim pruning. |
| WS-183 | Velocity login trust | ws/183-velocity-trust | 158212496 | merged | Tip `c50b9281f`: pending premium across enrollment kick, logout clears verified premium, stale ACK ignored, reload-disabled autoLogin, malformed reload keeps the bridge usable. |
| WS-184 | Bungee login trust | ws/184-bungee-trust | fdc1c9c6b | merged | Fast-forward of tip `fdc1c9c6b`: verified premium UUID reused on every auto-login retry, no auth mark for offline login message, handshake retry token released, reload reports success only when applied. |

## Wave 9: final read-only audits (WS-186..195)

All rows are read-only reports merged with the final12 coverage unless noted. WS-194 and WS-195 were
stopped at the 8-worker cap and produced no commits.

| ID | Scope | Branch | Hash | Status | Outcome |
|---|---|---|---|---|---|
| WS-186 | Core process audit | ws/186-core-process-audit | 5a3ee5fdb | audit | Tip `be2fa9b54`: read-only process audit. |
| WS-187 | Core service audit | ws/187-core-service-audit | 46d28d633 | audit | Tip `6bf36e234`: read-only service audit. |
| WS-188 | Core datasource audit | ws/188-core-datasource-audit | 5c7407bfa | audit | Tip `8d68982c9`: read-only datasource audit. |
| WS-189 | Core security audit | ws/189-core-security-audit | a038fefd9 | audit | Tip `ff21d806e`: read-only security audit. |
| WS-190 | Core listener audit | ws/190-core-listener-audit | a72debc03 | audit | Tip `3080e4da8`: read-only listener audit. |
| WS-191 | Core command audit | ws/191-core-command-audit | 3efb0d198 | audit | Tip `ffebdadaa`: read-only command audit. |
| WS-192 | Settings layout audit | ws/192-settings-layout-audit | 1bfbe1972 | audit | Tip `41a2ac86e`: read-only settings audit. |
| WS-193 | Core util/message/output audit | ws/193-core-util-audit | c20c7fdf0 | audit | Fast-forward of tip `c20c7fdf0` (no separate merge): read-only util/message/output audit. |
| WS-194 | Core runtime audit | ws/194-core-runtime-audit | 631d66e5a | stopped | No commit; stopped at the 8-worker cap; partial findings covered by WS-203. |
| WS-195 | Test dedup audit | ws/195-test-dedup-audit | 631d66e5a | stopped | No commit; stopped at the 8-worker cap; partial findings covered by later audit/fix waves. |

## Wave 10: audit-driven fixes (WS-196..215)

All rows landed and are covered by `integration-final12.log` at `7d73d4346`.

| ID | Scope | Branch | Hash | Status | Outcome |
|---|---|---|---|---|---|
| WS-196 | Command fixes | ws/196-command-fixes | 90c34c0d7 | merged | Tip `ebe4b47c6`: command tab completion and dispatch fixes. |
| WS-197 | Message/util fixes | ws/197-message-util-fixes | a0831f200 | merged | Tip `cab40ce29`: message regex and cache fixes. |
| WS-198 | Security fixes | ws/198-security-fixes | 90097757c | merged | Tip `6e9723157`: TOTP QR exfiltration path removed. |
| WS-199 | Service fixes | ws/199-service-fixes | 4c5c4b0a0 | merged | Tip `bda741eb8`: async join claim leak fixed. |
| WS-200 | Process fixes | ws/200-process-fixes | 7df9470b1 | merged | Tip `9b960b0e3`: shutdown quit-save executor fix. |
| WS-201 | Datasource fixes | ws/201-datasource-fixes | d1d604c6c | merged | Tip `3e657adf3`: NOCASE SQLite email index. |
| WS-202 | Listener fixes | ws/202-listener-fixes | e5ed0aa2f | merged | Tip `bff43b94c`: listener ordering and registration fixes. |
| WS-203 | Runtime cleanup | ws/203-runtime-cleanup | 923e36438 | merged | Tip `6d1da6545`: session monitor and cache-poisoning fixes. |
| WS-204 | Settings fixes | ws/204-settings-fixes | 37638e28f | merged | Tip `f5032adcf`: settings validation, docs and config migration. |
| WS-205 | Data/permission audit | ws/205-data-permission-audit | f21453285 | audit | Tip `3a4623431`: read-only data/permission audit. |
| WS-206 | API audit | ws/206-api-audit | 64af49a03 | audit | Tip `e26959f53`: read-only API audit. |
| WS-207 | Lifecycle audit | ws/207-lifecycle-audit | 5194bd51c | audit | Tip `1a89a50ef`: read-only lifecycle audit. |
| WS-208 | Tools/legacy audit | ws/208-tools-audit | 415d220b5 | audit | Tip `abd164a65`: read-only tools/legacy audit. |
| WS-209 | Spigot platform audit | ws/209-spigot-platform-audit | 6742910ff | audit | Tip `6e5cdcc20`: read-only Spigot platform audit. |
| WS-210 | Data/permission fixes | ws/210-data-permission-fixes | e9d37449d | merged | Tip `815a61b41`: copy-on-write auth cache and offline permission fallbacks. |
| WS-211 | API contract fixes | ws/211-api-contract-fixes | ef18441ca | merged | Tip `257a3fcab`: API contract restorations. |
| WS-212 | Lifecycle fixes | ws/212-lifecycle-fixes | dcad51523 | merged | Tip `f50680e51`: lifecycle fixes. |
| WS-213 | Command cache fixes | ws/213-command-cache-fixes | 1a55de88b | merged | Tip `c03ea7f6d`: command cache fixes. |
| WS-214 | Spigot platform fixes | ws/214-spigot-platform-fixes | 7e39e8e06 | merged | Tip `078e08ba1`: Spigot teleport and Folia shutdown fixes. |
| WS-215 | Tools fixes | ws/215-tools-fixes | 598eea09d | merged | Tip `69af4ceff`: tools JUnit suite and reproducible docs. |

## Wave 10: conversion, concurrency, dedup and allocation fixes (WS-217..228)

All rows are based on `fb44e9ac4` unless noted and covered by `integration-final13.log` at
`cd0970a9b`; no unmerged `ws/*` branch remains.

| ID | Scope | Branch | Hash | Status | Outcome |
|---|---|---|---|---|---|
| WS-217 | Test dedup | ws/217-test-dedup | 3c0e1fde4 | merged | Tip `8be1e6b27`: removed duplicate `CacheDataSourceCloseTest.auth`, shared `PersistenceTestFixtures.mockPlayer`; 30 scoped tests. |
| WS-218 | Converter batching | ws/218-converter-batching | n/a | blocked | No code: converters cannot batch through single-row `DataSource.saveAuth`, and schema SQL duplication would change semantics; report only, 95 scoped tests. Superseded: WS-229 later implemented the batch path. |
| WS-219 | Dead-code sweep | ws/219-dead-code | ab0880829 | audit | Tip `4ea0b48cb`: report only, eight sweeps found every candidate reflection/test-referenced; 2,353 Core tests, zero code removed. |
| WS-220 | SQLite concurrency | ws/220-sqlite-concurrency | df028b176 | merged | Tip `515edc0bb`: read-only point/bulk connections, WAL deliberately off; 161 scoped tests. |
| WS-221 | Tools fixes | ws/221-tools-fixes | 86c9e0348 | merged | Tip `2bdfb5d1f`: DrawDependency output under target, FQN keys, YamlFileLoader, JDK21 guard, prefix constant; 29 tools tests. |
| WS-222 | Bungee tab completion | ws/222-bungee-tab | 039b4c6ff | merged | Tip/merge `039b4c6ff`: Bungee `TabExecutor` for `/abreloadproxy`; backend `/authme` completion remains backend-owned; 60 scoped tests. |
| WS-223 | Allocation audit | ws/223-allocation-audit | eafb6c661 | audit | Tip `abf4a7cd3`: report-only audit, 2 P2 + 8 P3 allocation findings; 517 scoped tests. |
| WS-224 | Simplification audit | ws/224-simplification-audit | 60710fa0c | audit | Tip/merge `60710fa0c`: report-only audit, 4 P2 + 4 P3 safe simplification candidates; 772 scoped tests. |
| WS-225 | Wire/codec dedup | ws/225-wire-codec-dedup | 11225fe35 | merged | Tip `29ba2036b`: single `ProxyMessageType`/wire-id source, core AES/CFB8 codecs reused by Bungee; 16 files +89/−160, 145 scoped tests. |
| WS-226 | Simplification fixes | ws/226-simplification-fixes | 64b77cd6f | merged | Tip `dfd8e2043`: five Folia overrides removed, per-adapter scheduler handle, uncached Bungee config, shared command target helper, shared BCrypt compare, extracted `restrictionsFor`; 14 files +97/−54, 445 scoped tests. |
| WS-227 | Allocation fixes | ws/227-allocation-fixes | cd0970a9b | merged | Tip/merge `cd0970a9b` (fast-forward): one global hop for other-account/admin notifications, single limbo location read, lazy limbo fallback, no duplicate lowercasing, StringBuilder Bungee chunks, String/null locale, one-pass tempban cleanup; 24 files +222/−70, 731 scoped tests. |
| WS-228 | Final docs | ws/228-final-docs | n/a | merged | Docs commit: final13 reconciliation, docs-only, inherits `integration-final13.log`. |

## Wave 11: batching, shared proxy config and test dedup (WS-229..233)

All rows are based on `e38376e0e` unless noted and covered by `integration-final14.log` at
`d316d0e6f`; no unmerged `ws/*` branch remains. WS-230 and WS-232 are test-only dedup work, so they
change no production code.

| ID | Scope | Branch | Hash | Status | Outcome |
|---|---|---|---|---|---|
| WS-229 | Converter batching | ws/229-converter-batch | 56efa57a5 | merged | Tip `dff319e7d`: `DataSource.saveAuthBatch` with one-transaction Hikari/SQLite INSERT batches, extension writes on the same connection, rollback, cache invalidation on success; converters chunk 200 with per-row fallback; new `AuthBatchInsert` shares SQL/bind (−85 duplicate lines); 13 files +633/−22, 271 scoped tests. Replaces the WS-218 blocked outcome. |
| WS-230 | Proxy fixture dedup | ws/230-proxy-fixture-dedup | 9994a0097 | merged | Tip/merge `9994a0097`: core test-jar `ProxyMessageTestFixtures`; Bungee fixture 121→56 lines, Velocity 209→144; local mock-maker-inline resources; 200 scoped core/bungee/velocity tests. Test-only. |
| WS-231 | Shared proxy config | ws/231-shared-proxy-config | d645df7e7 | merged | Tip/merge `d645df7e7`: public core `ProxyConfiguration`; Bungee/Velocity config classes −125 lines each, 294→193 total; 216 scoped tests. |
| WS-232 | Core test dedup | ws/232-core-test-dedup | d316d0e6f | merged | Tip `f338e1491`: shared command builder, persistence `mockPlayer` and join-event helper; deleted `TestPlayerFactory`; 99 added/137 deleted = −38 test lines; 2,365 core tests. Test-only. |
| WS-233 | Final docs | ws/233-final-docs | n/a | merged | This docs commit: final14 reconciliation, docs-only, inherits `integration-final14.log`. |

WS-119's hash is the fast-forward merge on `master`; the branch's own docs commits are `554713d079`
and `5b6ce72a1`. WS-120, WS-146 and WS-156 were fast-forwarded; WS-160 and WS-166 landed directly on
`master` without a merge commit. WS-155 is merged but only partial because the googleauth HTTP
exclusion is unsafe for TOTP QR generation (WS-159 then removed that dependency path instead).
`d316d0e6f` is the final code state; the WS-233 docs-only finalization on `ws/233-final-docs`
inherits `integration-final14.log`. WS-158, WS-170, WS-185, WS-216, WS-228 and WS-233 are docs-only,
WS-175 and WS-164 were never opened, WS-184 and WS-227 landed by fast-forward, WS-171 landed directly
on `master`, WS-229 landed with merge `56efa57a5`, and no `ws/*` branch is unmerged.
Merges and verification evidence are in [integration.md](integration.md); worker sessions are in
[sessions.md](sessions.md).
