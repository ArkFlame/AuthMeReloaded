# Workstream registry

Status: `planned` | `running` | `reported` | `merged` | `verified` | `blocked` | `failed`.
Hash column: merge commit on `master` (short, resolve with `git rev-parse <hash>`) for merged rows;
for unmerged rows the branch tip is shown when the branch has its own commit.
Snapshot: `master` = `4d54d8a08` (2026-12-01 01:27 -0300). WS-01..WS-61 are `verified` because the
full reactor was green after their merges (`integration-full1.log`); WS-62, 64, 66, 73, 75 and 76
merged after that run and are `merged` only, with no post-merge reactor log. WS-34, WS-35 and WS-65
were never opened.

| ID | Scope (owned paths / theme) | Branch | Worktree | Status | Hash |
|---|---|---|---|---|---|
| WS-01 | `authme-api/src/{main,test}` | ws/01-api | ws-01 | verified | ea96e848c |
| WS-02 | `authme-core/.../settings` | ws/02-settings | ws-02 | verified | b71416dd2 |
| WS-03 | `authme-core/.../datasource` | ws/03-datasource | ws-03 | verified | 3863faeb3 |
| WS-04 | `authme-core/.../data` except `limbo` | ws/04-data | ws-04 | verified | 197f74d02 |
| WS-05 | `authme-core/.../data/limbo` | ws/05-limbo | ws-05 | verified | 20242cb58 |
| WS-06 | `authme-core/.../process` (join, login, quit) | ws/06-process-login | ws-06 | verified | b93bcc4d5 |
| WS-07 | `authme-core/.../process` (register, email, changepassword, logout, unregister) | ws/07-process-account | ws-07 | verified | 069988635 |
| WS-08 | `authme-core/.../security/crypts` | ws/08-crypts | ws-08 | verified | 7b6eea51f |
| WS-09 | `authme-core/.../security` (root, totp) | ws/09-security | ws-09 | verified | 5856f38ab |
| WS-10 | `authme-core/.../command` (root + help) | ws/10-command-core | ws-10 | verified | eafa572b3 |
| WS-11 | `authme-core/.../command/executable/authme` | ws/11-command-admin | ws-11 | verified | 8317fcd0b |
| WS-12 | `authme-core/.../command/executable` (account commands) | ws/12-command-account | ws-12 | verified | c509c18c5 |
| WS-13 | `authme-core/.../command/executable` (captcha, email, premium, verification) | ws/13-command-extra | ws-13 | verified | 90cee80ae |
| WS-14 | `authme-core/.../service` (Bukkit, teleport, session, common, validation, Mojang, GeoIp, AntiBot, backup, migration) | ws/14-service-core | ws-14 | verified | bb9fc6150 |
| WS-15 | `authme-core/.../service` (premium, email, recovery, dialog, proxy, hooks) | ws/15-service-extra | ws-15 | verified | e34f9798b |
| WS-16 | `authme-core/.../listener` | ws/16-listener | ws-16 | verified | 379a758b6 |
| WS-17 | `authme-core/.../platform`, `.../proxy` | ws/17-platform | ws-17 | verified | e550186f1 |
| WS-18 | `authme-core/.../util`, `.../task` | ws/18-util | ws-18 | verified | e4191ebfd |
| WS-19 | `.../initialization`, `AuthMe.java`, `ConsoleLogger.java`, `.../api` (core impl) | ws/19-kernel | ws-19 | verified | ca419493f |
| WS-20 | `authme-core/.../message` | ws/20-message | ws-20 | verified | aca6c1c49 |
| WS-21 | `authme-core/.../permission`, `.../output`, `.../mail` | ws/21-permission | ws-21 | verified | ac99c626f |
| WS-22 | `authme-spigot` module | ws/22-spigot | ws-22 | verified | 119b3f5cf |
| WS-23 | `authme-bungee` module | ws/23-bungee | ws-23 | verified | 8319035ae |
| WS-24 | `authme-velocity` module | ws/24-velocity | ws-24 | verified | f196fd27e |
| WS-25 | `authme-tools` module | ws/25-tools | ws-25 | verified | 417e04126 |
| WS-26 | build: poms, shade, profiles, CI config | ws/26-build | ws-26 | verified | 2b8723db0 |
| WS-27 | tests: shared fixtures, dedup, organization | ws/27-test-infra | ws-27 | verified | 0b8cfc7aa |
| WS-28 | docs: README, ARCHITECTURE, config docs, AGENTS upkeep | ws/28-docs | ws-28 | verified | f91de8c12 |
| WS-29 | read-only perf/memory/reliability audit (`.agents/audits/ws-29.md`) | ws/29-audit | ws-29 | verified | f54c8a490 |
| WS-30 | read-only semantic regression review (`.agents/audits/ws-30-review.md`) | ws/30-review | ws-30 | verified | 2971a6fdb |
| WS-31 | read-only test-suite waste audit (`.agents/audits/ws-31-tests.md`) | ws/31-test-audit | ws-31 | verified | 631100d26 |
| WS-32 | data deep pass | ws/32-data-deep | ws-32 | verified | ec787ae50 |
| WS-33 | purge deep dive | ws/33-purge-deep | ws-33 | verified | 67d6ce77a |
| WS-34 | never opened | — | — | planned | — |
| WS-35 | never opened | — | — | planned | — |
| WS-36 | test-only cleanup: data, message, permission | ws/36-test-data | ws-36 | verified | 62a71ff04 |
| WS-37 | test hygiene: process + security | ws/37-test-process | ws-37 | verified | 03069417f |
| WS-38 | test dedup: datasource, util, API | ws/38-test-ds-util | ws-38 | verified | 4e8a646bd |
| WS-39 | test cleanup: listeners | ws/39-test-listener | ws-39 | verified | 5710390a0 |
| WS-40 | test cleanup: platform, proxy | ws/40-test-platform | ws-40 | verified | 3a6d536bf |
| WS-41 | test dedup: bungee, spigot | ws/41-test-proxy | ws-41 | verified | 630f2e2fd |
| WS-42 | test cleanup: mail, output | ws/42-test-mail | ws-42 | verified | ec4d5ed3c |
| WS-43 | util deep pass | ws/43-util-deep | ws-43 | verified | 59e0ba4ee |
| WS-44 | async backups, buffered console logging | ws/44-backup-console | ws-44 | verified | 1abb15757 |
| WS-45 | quit / session DB work | ws/45-quit-session | ws-45 | verified | 919ef3d17 |
| WS-46 | limbo I/O: remove synchronous JSON writes on join/quit | ws/46-limbo-io | ws-46 | verified | 3f16f6d98 |
| WS-47 | TOTP replay cache | ws/47-totp-lock | ws-47 | verified | 44570c7b7 |
| WS-48 | reuse dialog click processors | ws/48-dialog-proc | ws-48 | verified | 4212b1c5d |
| WS-49 | datasource reliability | ws/49-ds-reliability | ws-49 | verified | fc10261cb |
| WS-50 | config layout and validation | ws/50-config-layout | ws-50 | verified | c21cddf6f |
| WS-51 | deterministic initialization lifecycle | ws/51-init-lifecycle | ws-51 | verified | 7ac134912 |
| WS-52 | changepassword stale-cache race | ws/52-changepw-cache | ws-52 | verified | 8fc84c5ff |
| WS-53 | event-constructor API compatibility | ws/53-api-compat | ws-53 | verified | c88035142 |
| WS-54 | command registration and dispatch | ws/54-command-dispatch | ws-54 | verified | c71ef3d89 |
| WS-55 | crypts charset handling | ws/55-crypts-charset | ws-55 | verified | a813f3f46 |
| WS-56 | service caches and hot-path lookups | ws/56-service-caches | ws-56 | verified | a2a038779 |
| WS-57 | message/output performance and correctness | ws/57-message-output | ws-57 | verified | 5373373eb |
| WS-58 | listener CPU/allocation and event edge cases | ws/58-listeners-deep | ws-58 | verified | c95e5d5e3 |
| WS-59 | docs: remaster guide and agent guidance | ws/59-docs-remaster | ws-59 | verified | 09dceb46f |
| WS-60 | flaky test cleanup | ws/60-test-flake | ws-60 | verified | a6f5e4962 |
| WS-61 | permission and mail hot paths | ws/61-permission-mail | ws-61 | verified | 6ff67c20b |
| WS-62 | data auth cache | ws/62-data-auth-cache | ws-62 | merged | 5f9fc0b3a |
| WS-63 | task scheduler (1 commit, no report yet) | ws/63-task-scheduler | ws-63 | running | b360cccb3 |
| WS-64 | spigot platform | ws/64-spigot-platform | ws-64 | merged | d141aa5b5 |
| WS-65 | never opened | — | — | planned | — |
| WS-66 | AuthMe reload | ws/66-authme-reload | ws-66 | merged | 45ac44e4f |
| WS-67 | proxy deep pass (planned) | ws/67-proxy-deep | ws-67 | planned | — |
| WS-68 | tools hardening (planned) | ws/68-tools-hardening | ws-68 | planned | — |
| WS-69 | database schema (planned) | ws/69-db-schema | ws-69 | planned | — |
| WS-70 | command hot path (planned) | ws/70-command-hotpath | ws-70 | planned | — |
| WS-71 | test dedup, second pass (planned) | ws/71-test-dedup-2 | ws-71 | planned | — |
| WS-72 | startup tests (planned) | ws/72-startup-tests | ws-72 | planned | — |
| WS-73 | API deep pass | ws/73-api-deep | ws-73 | merged | 4d54d8a08 |
| WS-74 | command tests (planned) | ws/74-command-tests | ws-74 | planned | — |
| WS-75 | verification semantics | ws/75-verification-semantics | ws-75 | merged | f58dbb765 |
| WS-76 | proxy HMAC verification | ws/76-proxy-hmac | ws-76 | merged | 2aa21c750 |
| WS-77 | Spigot 1.8 audit (1 commit, no report yet) | ws/77-spigot18 | ws-77 | running | 3967319d8 |
| WS-78 | docs: registry, sessions, integration, remaster guide | ws/78-docs-final | ws-78 | reported | — |

## Merge log

Chronological merge order and verification evidence are in [integration.md](integration.md).
Later waves opened WS-79..WS-82 after this registry snapshot; they are tracked by the orchestrator.
