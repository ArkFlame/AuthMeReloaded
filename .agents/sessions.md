# Worker sessions

Pool ceiling: 20 concurrent CODER workers; a finished worker's slot was refilled from the backlog.
Verified-hash rule: before merge, the orchestrator confirmed the reported hash with
`git cat-file -t <hash>` (or `git rev-parse <hash>`), checked `git status --short` was clean on the
worker branch, and merged in dependency order. `verified` now means the workstream is included in the
authoritative final reactor (`integration-final3.log`, FINAL3_EXIT=0, exit 0); a worker's scoped test
result alone is evidence for its scope only. Snapshot: `master` `5d4ddf8cd` (WS-118). Never run two
Maven commands against the same `authme-core/target`.

Session IDs were recorded for waves 1–3; later waves were launched without a persisted session ID and
are marked `not recorded`. "Done" rows are merged and covered by the final reactor; they are not
pending work.

## Waves 1 and 2 (all done and verified)

| ID | Branch | Worktree | Session |
|---|---|---|---|
| WS-01 | ws/01-api | ws-01 | ses_dd091e2f5ffegZZdvlDJcqTEY3 |
| WS-02 | ws/02-settings | ws-02 | ses_dd091e2eeffebCH7wyq1Bomm0d |
| WS-03 | ws/03-datasource | ws-03 | ses_dd091e2d8ffeRscLF4gZvr7tnV |
| WS-04 | ws/04-data | ws-04 | ses_dd09172a9ffesB9bx1ryIZnCPf |
| WS-05 | ws/05-limbo | ws-05 | ses_dd09172a5ffejlS4iEHV579SB8 |
| WS-06 | ws/06-process-login | ws-06 | ses_dd0900106ffeqoWgUHX35Tr2Ix |
| WS-07 | ws/07-process-account | ws-07 | ses_dd09000ffffe6k6rB7RjZM30F8 |
| WS-08 | ws/08-crypts | ws-08 | ses_dd091e2d2ffeKYU02qSUt4hxKs |
| WS-09 | ws/09-security | ws-09 | ses_dd09000f7ffeUCwi3JAhagEi2o |
| WS-10 | ws/10-command-core | ws-10 | ses_dd09172a2ffeMXgatOJ2SyMox5 |
| WS-11 | ws/11-command-admin | ws-11 | ses_dd088609affe8xjti6A0kVxEYq |
| WS-12 | ws/12-command-account | ws-12 | ses_dd085ca34ffeAWnEgdl8fGhwTs |
| WS-13 | ws/13-command-extra | ws-13 | ses_dd09000f2ffekLNxtzIlpaHuZH |
| WS-14 | ws/14-service-core | ws-14 | ses_dd08fffe8ffe4DBRhiYgcwBPCZ |
| WS-15 | ws/15-service-extra | ws-15 | ses_dd085ca1fffewOS3jgRPbCVkw1 |
| WS-16 | ws/16-listener | ws-16 | ses_dd091e2c9ffehG0ATEGQvjravR |
| WS-17 | ws/17-platform | ws-17 | ses_dd08fff75ffeB9leZPL7uGA9qd |
| WS-18 | ws/18-util | ws-18 | ses_dd092d61cffeTuBul9u1m4oYWM |
| WS-19 | ws/19-kernel | ws-19 | ses_dd08fff72ffeuV1Xag0uLq9r0I |
| WS-20 | ws/20-message | ws-20 | ses_dd091729affeqUbao75mzl2b70 |
| WS-21 | ws/21-permission | ws-21 | ses_dd08ffe9affe79CjmejClycFj6 |
| WS-22 | ws/22-spigot | ws-22 | ses_dd08ffe94ffezzRQPJ4598nap3 |
| WS-23 | ws/23-bungee | ws-23 | ses_dd08ffe8effeRpzHJrBLcptft5 |
| WS-24 | ws/24-velocity | ws-24 | ses_dd0886060ffe1j32uT7s7w5NLX |
| WS-25 | ws/25-tools | ws-25 | ses_dd0818ed9ffeZnqRoNYD9PZ2Ek |
| WS-26 | ws/26-build | ws-26 | ses_dd0818e3cffevpa3OUd4Q2804m |
| WS-27 | ws/27-test-infra | ws-27 | ses_dd0818e34ffeNXCtvFOeWWkOob |
| WS-28 | ws/28-docs | ws-28 | ses_dd0818e22ffeOlHsW7vchlsG65 |
| WS-29 | ws/29-audit | ws-29 | ses_dd0818ddfffetKrslEHHZWEEVu |
| WS-30 | ws/30-review | ws-30 | ses_dd07ed806ffeF0Vmff3bOGJeBT |
| WS-31 | ws/31-test-audit | ws-31 | ses_dd0818dd1ffeyNRPNya5p39gLx |
| WS-32 | ws/32-data-deep | ws-32 | ses_dd07ed7ffffePVcakqyFeh3drV |
| WS-33 | ws/33-purge-deep | ws-33 | ses_dd07ed7f8ffeMRDZGXdQVdrIEZ |
| WS-36 | ws/36-test-data | ws-36 | ses_dd07ed71dffetwLqrpJe765v7X |
| WS-37 | ws/37-test-process | ws-37 | ses_dd0599536ffeL7NZaCIegX0KOy |
| WS-38 | ws/38-test-ds-util | ws-38 | ses_dd07ed70affeSbavVfJffmnJ6d |
| WS-39 | ws/39-test-listener | ws-39 | ses_dd0796a0bffe2jQbkDdAdW3aQ2 |
| WS-40 | ws/40-test-platform | ws-40 | ses_dd0796a00ffeHi639KbIR5DBey |
| WS-41 | ws/41-test-proxy | ws-41 | ses_dd0790f05ffeWY8Yj9zjEzunrx |
| WS-42 | ws/42-test-mail | ws-42 | ses_dd0788e6effeqQkK9tOZ25cqdV |
| WS-43 | ws/43-util-deep | ws-43 | ses_dd074d087ffemv5Gk9nW4rdw0A |

WS-32 and WS-37 were rebased after master advanced; their verified branch heads were merged in
`ec787ae50` and `03069417f`. WS-43's first report was invalid; the redo produced `9099b1527`, merged
through `59e0ba4ee`.

## Wave 3: reliability and performance fixes (all done and verified)

| ID | Branch | Worktree | Session |
|---|---|---|---|
| WS-44 | ws/44-backup-console | ws-44 | ses_dd059deddffeTaYqLPDFrWSaoP |
| WS-45 | ws/45-quit-session | ws-45 | ses_dd059dedbffesW0mShE24KyR54 |
| WS-46 | ws/46-limbo-io | ws-46 | ses_dd059dedaffemVQzwF3kqU7zmg |
| WS-47 | ws/47-totp-lock | ws-47 | ses_dd059ded0ffeoZOBQ1IrHJPXdV |
| WS-48 | ws/48-dialog-proc | ws-48 | ses_dd059dec6ffeUFTHqp6ed1k6yF |
| WS-49 | ws/49-ds-reliability | ws-49 | ses_dd059dec3ffexh04pR8qhuWwau |
| WS-50 | ws/50-config-layout | ws-50 | ses_dd059dec1ffeGBXlYVkh4tT8RE |
| WS-51 | ws/51-init-lifecycle | ws-51 | ses_dd059debeffenugLQTZLbWUQYR |
| WS-52 | ws/52-changepw-cache | ws-52 | ses_dd059debcffeMEf8EO0fBDBi4u |
| WS-53 | ws/53-api-compat | ws-53 | ses_dd059deb9ffecNbVHIYtPvnQ2c |

## Final wave map (all merged and verified unless noted)

Session IDs for these waves were not persisted. Hashes are the merge commits on `master`, verified
with `git cat-file -t`; all are covered by `integration-final3.log`.

| ID | Branch | Hash | ID | Branch | Hash |
|---|---|---|---|---|---|
| WS-54 | ws/54-command-dispatch | c71ef3d89 | WS-83 | ws/83-mail-deep | da9521eb7 |
| WS-55 | ws/55-crypts-charset | a813f3f46 | WS-84 | ws/84-process-register | aee533e4d |
| WS-56 | ws/56-service-caches | a2a038779 | WS-85 | ws/85-util-core | 655c15c96 |
| WS-57 | ws/57-message-output | 5373373eb | WS-86 | ws/86-service-residual | 1edacfe0c |
| WS-58 | ws/58-listeners-deep | c95e5d5e3 | WS-87 | ws/87-process-login | b0b361f5b |
| WS-59 | ws/59-docs-remaster | 09dceb46f | WS-88 | ws/88-process-join | f909dfc48 |
| WS-60 | ws/60-test-flake | a6f5e4962 | WS-89 | ws/89-test-determinism | f7c090174 |
| WS-61 | ws/61-permission-mail | 6ff67c20b | WS-90 | ws/90-spigot-test-fixtures | b244a4493 |
| WS-62 | ws/62-data-auth-cache | 5f9fc0b3a | WS-91 | ws/91-captcha | cbcb44904 |
| WS-63 | ws/63-task-scheduler | 1a0eac270 | WS-92 | ws/92-process-root | 5344dabf1 |
| WS-64 | ws/64-spigot-platform | d141aa5b5 | WS-93 | ws/93-session-lock | 924500d15 |
| WS-66 | ws/66-authme-reload | 45ac44e4f | WS-94 | ws/94-quit-batch | 9ce7b1e42 |
| WS-67 | ws/67-proxy-deep | b880d18f3 | WS-95 | ws/95-db-rowmap | 3778735ab |
| WS-68 | ws/68-tools-hardening | c258b3a57 | WS-96 | ws/96-shutdown-lifecycle | 646ff72ab |
| WS-69 | ws/69-db-schema | 2cd23a6d8 | WS-97 | ws/97-packet-pearls | d9211b22b |
| WS-70 | ws/70-command-hotpath | 99dccd58f | WS-98 | ws/98-cache-locks | 30a0a91dc |
| WS-71 | ws/71-test-dedup-2 | b5d98f1e9 | WS-99 | ws/99-message-hotpath | 04e190804 |
| WS-72 | ws/72-startup-tests | 8fad4da5d | WS-100 | ws/100-geoip-cache | b03543354 |
| WS-73 | ws/73-api-deep | 4d54d8a08 | WS-101 | ws/101-ds-query-batch | fbf45117c |
| WS-74 | ws/74-command-tests | 94d28b740 | WS-102 | ws/102-proxy-retry-cap | 562e9b4ce |
| WS-75 | ws/75-verification-semantics | f58dbb765 | WS-103 | ws/103-reflection-logs | 8adb9e500 |
| WS-76 | ws/76-proxy-hmac | 2aa21c750 | WS-104 | ws/104-limbo-io-check | e11d7a0a3 |
| WS-78 | ws/78-docs-final | 07f7e78fd | WS-105 | ws/105-debt-sweep | a848f09ef |
| WS-79 | ws/79-debt-audit | 5b310d59f | WS-106 | ws/106-hygiene | 0fa43181b |
| WS-80 | ws/80-concurrency-audit | 21b31a9cd | WS-107 | ws/107-dialog-sweep | ea34c13d8 |
| WS-81 | ws/81-perf-audit | 6715621b1 | WS-108 | ws/108-command-purge | 857ff9092 |
| WS-82 | ws/82-test-audit | 99aa49fc9 | WS-109 | ws/109-premium-cleanup | 8fedfb0cc |
| — | — | — | WS-112 | ws/112-final-fixes (direct commit) | f9a7e72fe |

WS-110 (`ws/110-final-review`) produced no own commit; WS-111 (`ws/111-config-docs-audit`) has an
unmerged audit commit `b78680570`. WS-34, WS-35 and WS-65 were never opened.

## Final wave: docs refresh and last fixes (WS-113..WS-119)

Session IDs for this wave were not recorded; status reflects the final reactor at `master` `5d4ddf8cd`.
Hashes are merge commits on `master` for merged rows and the branch tip for WS-119.

| ID | Branch | Worktree | Session | Hash | Status |
|---|---|---|---|---|---|
| WS-113 | ws/113-docs-refresh | ws-113 | not recorded | cc5b4a0cc | merged, verified by `integration-final3.log`. |
| WS-114 | ws/114-docs-fix | ws-114 | not recorded | 83bb073f7 | merged, verified by `integration-final3.log`. |
| WS-115 | ws/115-join-reconnect | ws-115 | not recorded | a5ae35d54 | merged, verified by `integration-final3.log`. |
| WS-116 | ws/116-limbo-verification | ws-116 | not recorded | ed428aa3d | merged, verified by `integration-final3.log`. |
| WS-117 | ws/117-backup-feedback | ws-117 | not recorded | 9ea288cb2 | merged, verified by `integration-final3.log`. |
| WS-118 | ws/118-logger-disable | ws-118 | not recorded | 5d4ddf8cd | merged, verified by `integration-final3.log`. |
| WS-119 | ws/119-final-docs | ws-119 | not recorded | see registry | docs-only branch, reported (not merged). |

## Outstanding work (only genuinely pending rows)

| ID | Branch | Hash | State | What remains |
|---|---|---|---|---|
| WS-77 | ws/77-spigot18 | 3967319d8 | running | Legacy adapter audit commit on branch; no report, never merged. |
| WS-111 | ws/111-config-docs-audit | b78680570 | reported | Read-only config/docs audit on branch; never merged. |
| WS-119 | ws/119-final-docs | see registry | reported | Final docs refresh; committed on this branch, no tests needed. |

WS-110 was closed with no commit; nothing is pending there. WS-113..WS-118 were merged before the
final reactor and are done; no other workstream has an open branch commit.
