# Worker sessions

All delegated work runs on `opencode-go/deepseek-v4.1-flash`; HY4 Flash is retired and must not be
used again. The pool ceiling stays at 20 concurrent workers, and a freed slot is refilled when a
worker finishes. The pool is now closed at 0 active and no unmerged `ws/*` branch remains.

Verified-hash rule: before merge, the orchestrator confirmed the reported hash
with `git cat-file -t <hash>` (or `git rev-parse <hash>`), checked `git status --short` was clean on
the worker branch, and merged in dependency order. `verified` means the workstream is included in the
authoritative final reactor (`integration-final14.log`, BUILD SUCCESS, exit 0); a worker's scoped
test result alone is evidence for its scope only. Final code state: `d316d0e6f`, covered by
`integration-final14.log`; the WS-233 docs-only finalization inherits that evidence. Never run two
Maven commands against the same `authme-core/target`.

Session IDs were recorded for waves 1–3; later waves were launched without a persisted session ID and
are marked `not recorded`. Every row below is finished; no row is pending work.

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
with `git cat-file -t`; all are also covered by the current `integration-final12.log`.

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

WS-110 (`ws/110-final-review`) has only a read-only audit commit; WS-111's audit `b78680570` was
merged at `435bfb0e1`. WS-34, WS-35 and WS-65 were never opened.

## Final wave: docs refresh and last fixes (WS-113..WS-119)

Session IDs for this wave were not recorded; these rows are historical merges before the final code
state `7d73d4346`. Hashes are merge commits on `master` for merged rows.

| ID | Branch | Worktree | Session | Hash | Status |
|---|---|---|---|---|---|
| WS-113 | ws/113-docs-refresh | ws-113 | not recorded | cc5b4a0cc | merged, verified by `integration-final3.log`. |
| WS-114 | ws/114-docs-fix | ws-114 | not recorded | 83bb073f7 | merged, verified by `integration-final3.log`. |
| WS-115 | ws/115-join-reconnect | ws-115 | not recorded | a5ae35d54 | merged, verified by `integration-final3.log`. |
| WS-116 | ws/116-limbo-verification | ws-116 | not recorded | ed428aa3d | merged, verified by `integration-final3.log`. |
| WS-117 | ws/117-backup-feedback | ws-117 | not recorded | 9ea288cb2 | merged, verified by `integration-final3.log`. |
| WS-118 | ws/118-logger-disable | ws-118 | not recorded | 5d4ddf8cd | merged, verified by `integration-final3.log`. |
| WS-119 | ws/119-final-docs | ws-119 | not recorded | 5b6ce72a1 | docs-only, fast-forward merged; `integration-final3.log` still applies. |
| WS-77 | ws/77-spigot18 | ws-77 | not recorded | 8e08421e6 | docs-only audit report merged; no source defects found. |

## Wave 5: optimization and hardening (WS-120..138)

Session IDs were not recorded. `Merge` is the first landing commit on `master` (a tip hash where the
branch was fast-forwarded); every row is completed/merged. All are covered by the current reactor
`integration-final12.log` at code state `7d73d4346`.

| ID | Branch | Tip | Merge | Status |
|---|---|---|---|---|
| WS-120 | ws/120-test-determinism | faeeb75ea | faeeb75ea | completed/merged |
| WS-121 | ws/121-command-exec | 6a8b8cbea | 06b364dde | completed/merged |
| WS-122 | ws/122-security-core | d8c8a3cc5 | 042d39445 | completed/merged |
| WS-123 | ws/123-catch-resources | a8555c765 | 96fde9eb2 | completed/merged |
| WS-124 | ws/124-cache-batch | b612aa5d3 | effa14ab7 | completed/merged |
| WS-125 | ws/125-task-cleanup | 4501f8130 | ce000f0f5 | completed/merged |
| WS-126 | ws/126-settings-migration | dad5d58f0 | abf77fdb0 | completed/merged |
| WS-127 | ws/127-proxy-tests | 7ef5f7019 | 213f897a8 | completed/merged |
| WS-128 | ws/128-spigot-listeners | 421eab78a | ef77fe00f | completed/merged |
| WS-129 | ws/129-dead-code-audit | 1fc3104fb | 21b41f11e | completed/merged (audit) |
| WS-130 | ws/130-slow-tests | 3c85b453f | 394ed63c8 | completed/merged |
| WS-131 | ws/131-listener-hotpath | 9a154de5d | a04cb0545 | completed/merged |
| WS-132 | ws/132-email-recall | 48600f3cb | f6f042141 | completed/merged |
| WS-133 | ws/133-dependency-audit | f71ea4202 | 799c27448 | completed/merged (audit) |
| WS-134 | ws/134-executor-audit | 5f85b709a | 1bead59b3 | completed/merged (audit) |
| WS-135 | ws/135-bukkit-hooks | 16c461c6f | 6659a2407 | completed/merged |
| WS-136 | ws/136-converters | 5529b233d | 4f40d4f65 | completed/merged |
| WS-137 | ws/137-crypts-hardening | b1be3c079 | 71aa5d4ec | completed/merged |
| WS-138 | ws/138-packet-listener | df94d31c6 | 2fdad0ffc | completed/merged |

## Wave 6: review, reliability and final dedup (WS-139..157)

Same hash convention as Wave 5. WS-155 is completed/merged but only partial: the googleauth HTTP
exclusion is BLOCKED because TOTP QR generation needs `URIBuilder`.

| ID | Branch | Tip | Merge | Status |
|---|---|---|---|---|
| WS-139 | ws/139-wave-review | 87fbd4ae8 | 8fc6a97fb | completed/merged (audit) |
| WS-140 | ws/140-memory-audit | fcbd41fe6 | 784876112 | completed/merged (audit) |
| WS-141 | ws/141-test-quality | 069cad052 | 51374edd8 | completed/merged (audit) |
| WS-142 | ws/142-bungee-futures | fb7f5de90 | ddc131be4 | completed/merged |
| WS-143 | ws/143-cache-executor | e82cfcf42 | d922161a6 | completed/merged |
| WS-144 | ws/144-premiumnames-io | 24b47ec7a | 77b129f8f | completed/merged |
| WS-145 | ws/145-packet-cleanup | 907de64d0 | 5585f04bc | completed/merged |
| WS-146 | ws/146-teleport-futures | 73b6e3c39 | 73b6e3c39 | completed/merged (fast-forward) |
| WS-147 | ws/147-pending-cache | 16b98436d | ce2b945a5 | completed/merged |
| WS-148 | ws/148-sqlite-runtime | 1b08291e9 | be33933d9 | completed/merged |
| WS-149 | ws/149-cache-uuid | f08756d80 | cf75b28f6 | completed/merged |
| WS-150 | ws/150-test-coverage | 4dd0e2781 | 2c0e4d497 | completed/merged |
| WS-151 | ws/151-viaversion-reset | 02c162d0a | c00f7b39a | completed/merged |
| WS-152 | ws/152-test-isolation | 1ce677680 | d398ad52d | completed/merged |
| WS-153 | ws/153-proxy-shutdown-tests | 82935b95d | d5ff7681b | completed/merged |
| WS-154 | ws/154-dead-code-audit | aaf8fea14 | 3a63ff305 | completed/merged (audit) |
| WS-155 | ws/155-geoip-deps | 779584b63 | d204c0a23 | completed/merged (partial) |
| WS-156 | ws/156-dead-code-cleanup | 2b089d500 | 2b089d500 | completed/merged (fast-forward) |
| WS-157 | ws/157-cross-module-dedup | 0fc44d0b4 | fe5c39dfe | completed/merged |

The pool is closed at 0 active. Every local `ws/*` branch through WS-215 is an ancestor of
`7d73d4346`; no unmerged workstream branch remains. WS-158 is the docs-only finalization on
`ws/158-final-docs`.

## Wave 7: post-remaster fixes, speed and audit (WS-159..169)

Same hash convention as Wave 6. Session IDs were not recorded for this wave. WS-162 is read-only;
WS-164 was never opened.

| ID | Branch | Tip | Merge | Status |
|---|---|---|---|---|
| WS-159 | ws/159-otp-url | 28a96b6ea | a45a6722e | completed/merged |
| WS-160 | ws/160-dialog-test-speed | 553c51fc2 | 553c51fc2 | completed/merged (direct) |
| WS-161 | ws/161-hash-test-speed | 0926063d5 | 975fb525f | completed/merged |
| WS-162 | ws/162-final-audit | 0b3f5c565 | d39fe79af | completed/merged (audit) |
| WS-163 | ws/163-agent-contract | d7576e2b6 | d657b98cd | completed/merged |
| WS-165 | ws/165-sqlite-lock | 5f498cbd6 | 82244c401 | completed/merged |
| WS-166 | ws/166-cache-eviction | 4ca7c2b2b | 4ca7c2b2b | completed/merged (direct) |
| WS-167 | ws/167-column-indexes | daf04c6d9 | 263122157 | completed/merged |
| WS-168 | ws/168-limbo-backpressure | cda574127 | a7cf59dac | completed/merged |
| WS-169 | ws/169-static-config-polish | dfe9c4c28 | 115639860 | completed/merged |

The pool is closed at 0 active and the final reactor `integration-final12.log` ran at code state
`7d73d4346`. WS-216 is the docs-only finalization on `ws/216-final-docs` and inherits that evidence.

## Wave 8: post-remaster audits and platform fixes (WS-171..184)

Same hash convention as Wave 7. WS-175 and WS-164 were never opened; session IDs were not recorded
except where listed. All rows are completed/merged and covered by `integration-final12.log`.

| ID | Branch | Tip | Merge | Session | Status |
|---|---|---|---|---|---|
| WS-171 | ws/171-security-audit | 78d7415d3 | 78d7415d3 | not recorded | completed/merged (audit, direct) |
| WS-172 | ws/172-packaging-audit | 1974795ae | 8945924da | not recorded | completed/merged (audit) |
| WS-173 | ws/173-proxy-trust | 149cf1581 | 9260d6dfb | not recorded | completed/merged |
| WS-174 | ws/174-password-reset | 195d69963 | 939a65977 | not recorded | completed/merged |
| WS-176 | ws/176-command-test-dedup | f162a8bd8 | bbc4dd0ae | not recorded | completed/merged |
| WS-177 | ws/177-spigot-shade | 177081042 | 344d1a166 | not recorded | completed/merged |
| WS-178 | ws/178-bungee-audit | 6ba50bfea | 4efdf129c | ses_dcd1f3744ffemG91UCARIt1bBh | completed/merged (audit) |
| WS-179 | ws/179-velocity-audit | f287b6785 | 65e0ff454 | ses_dcd1f3744ffemqQzvZiH6s8MdB | completed/merged (audit) |
| WS-180 | ws/180-spigot-audit | dc3ff30a2 | e869f658f | not recorded | completed/merged (audit) |
| WS-181 | ws/181-folia-dialog | 6910161b6 | f5fc311cf | ses_dcd18135dffekoyd3lf5ZKlAQx | completed/merged |
| WS-182 | ws/182-prejoin-forwarding | 1083918bf | d7eff7171 | ses_dcd181359ffeDsdWfJS9sbsR3a | completed/merged |
| WS-183 | ws/183-velocity-trust | c50b9281f | 158212496 | ses_dcd13d8a0ffeBrxl54aEMf4D6f | completed/merged |
| WS-184 | ws/184-bungee-trust | fdc1c9c6b | fdc1c9c6b | ses_dcd09e1d1ffethIRBsYKb29FLO | completed/merged (fast-forward) |

WS-171 landed directly on `master`; WS-184 was fast-forwarded. The pool is closed at 0 active, and
no unmerged `ws/*` branch remains.

## Wave 9: final read-only audits (WS-186..195)

Same hash convention as Wave 8. WS-194 and WS-195 were stopped at the 8-worker cap and produced no
commits; their partial findings are covered by WS-203 and the later audit/fix waves.

| ID | Branch | Worktree | Session | Status |
|---|---|---|---|---|
| WS-186 | ws/186-core-process-audit | ws-186 | ses_dcce45236ffe0a2i2QXEgsFOrJ | completed/merged (audit) |
| WS-187 | ws/187-core-service-audit | ws-187 | ses_dcce45234ffe5Dt648G0cDYsAr | completed/merged (audit) |
| WS-188 | ws/188-core-datasource-audit | ws-188 | ses_dcce45231ffehpQLYjhYzPvkse | completed/merged (audit) |
| WS-189 | ws/189-core-security-audit | ws-189 | ses_dcce4522fffejXJHUO9S6KLaxk | completed/merged (audit) |
| WS-190 | ws/190-core-listener-audit | ws-190 | ses_dcce45228ffe9XM4N4zTBqIbMf | completed/merged (audit) |
| WS-191 | ws/191-core-command-audit | ws-191 | ses_dcce45226ffepANq7eWZnp56gn | completed/merged (audit) |
| WS-192 | ws/192-settings-layout-audit | ws-192 | ses_dcce45224ffee0JpX4JAoVBbku | completed/merged (audit) |
| WS-193 | ws/193-core-util-audit | ws-193 | ses_dcce45223ffeGB5ViGOvNhMQa6 | completed/merged (audit, fast-forward) |
| WS-194 | ws/194-core-runtime-audit | ws-194 | ses_dcce45220ffecpQQgpaNXz2c7X | stopped at the 8-worker cap; no commit |
| WS-195 | ws/195-test-dedup-audit | ws-195 | ses_dcce4521effewkrOqI6k21a1hl | stopped at the 8-worker cap; no commit |

## Wave 10: audit-driven fixes (WS-196..215)

Same hash convention as Wave 8. WS-204's session ID was not recorded. All rows are completed and
merged; WS-205..209 are read-only audits. All are covered by `integration-final12.log`.

| ID | Branch | Worktree | Session | Status |
|---|---|---|---|---|
| WS-196 | ws/196-command-fixes | ws-196 | ses_dccd13cb7ffeUrH2Yzn07h9FGA | completed/merged |
| WS-197 | ws/197-message-util-fixes | ws-197 | ses_dccd13cb0ffeeM5MhxvLSmWfbj | completed/merged |
| WS-198 | ws/198-security-fixes | ws-198 | ses_dcccb87c9ffe1hggvuCrbOwx6X | completed/merged |
| WS-199 | ws/199-service-fixes | ws-199 | ses_dcccb87c4ffeuUuMjG1S7Pdb46 | completed/merged |
| WS-200 | ws/200-process-fixes | ws-200 | ses_dccc728d8ffeLYZV5TxIAlT5zt | completed/merged |
| WS-201 | ws/201-datasource-fixes | ws-201 | ses_dcc9fee52ffeRHA1pZRcBSExG8 | completed/merged |
| WS-202 | ws/202-listener-fixes | ws-202 | ses_dccc0be30ffeFcwP3Az7Dezfc2 | completed/merged |
| WS-203 | ws/203-runtime-cleanup | ws-203 | ses_dccbe251affez13aDW7eLkWU3S | completed/merged |
| WS-204 | ws/204-settings-fixes | ws-204 | not recorded | completed/merged |
| WS-205 | ws/205-data-permission-audit | ws-205 | ses_dcca3c053ffe26DjS5zwCJNmgp | completed/merged (audit) |
| WS-206 | ws/206-api-audit | ws-206 | ses_dcca3c049ffeEbQ6vxteKJF70f | completed/merged (audit) |
| WS-207 | ws/207-lifecycle-audit | ws-207 | ses_dcca3c042ffea3OGrGMqh76L26 | completed/merged (audit) |
| WS-208 | ws/208-tools-audit | ws-208 | ses_dcc9a881cffecYW5CEK1tJTSXC | completed/merged (audit) |
| WS-209 | ws/209-spigot-platform-audit | ws-209 | ses_dcc9a8813ffe4InljiR7Icn3Db | completed/merged (audit) |
| WS-210 | ws/210-data-permission-fixes | ws-210 | ses_dcc97b81effeJyS5u2e6vTXNnx | completed/merged |
| WS-211 | ws/211-api-contract-fixes | ws-211 | ses_dcc97b803ffetGhr1cpqYjmNGP | completed/merged |
| WS-212 | ws/212-lifecycle-fixes | ws-212 | ses_dcc9294ecffeVT41g1aEQ2QlTL | completed/merged |
| WS-213 | ws/213-command-cache-fixes | ws-213 | ses_dcc9032abffe615GkOIJt657NM | completed/merged |
| WS-214 | ws/214-spigot-platform-fixes | ws-214 | ses_dcc81fa25ffeou3c9bwsKTV6Qw | completed/merged |
| WS-215 | ws/215-tools-fixes | ws-215 | ses_dcc89d4baffeD36yNtf5MSWaqP | completed/merged |

## Wave 10: conversion, concurrency, dedup and allocation fixes (WS-217..227)

All rows are based on `fb44e9ac4` unless noted and are completed/merged; WS-218 was blocked with no
code, WS-219/223/224 are report-only, and WS-222/224/227 landed by fast-forward. Every row is covered
by `integration-final13.log` at `cd0970a9b`.

| ID | Branch | Worktree | Session | Status |
|---|---|---|---|---|
| WS-217 | ws/217-test-dedup | ws-217 | ses_dcc5bd74dffemXhlO0DegTA5Hg | completed/merged |
| WS-218 | ws/218-converter-batching | ws-218 | ses_dcc5bd748ffeHQ6MC8tSSEMQmu | blocked/report-only, no code |
| WS-219 | ws/219-dead-code | ws-219 | ses_dcc16f843ffevbEHOcn5C5v1cg | completed/merged (report-only) |
| WS-220 | ws/220-sqlite-concurrency | ws-220 | ses_dcc5b2997ffeLdbPleaDNg7V8S | completed/merged |
| WS-221 | ws/221-tools-fixes | ws-221 | ses_dcc5b298dffe1KxpHujkum87NR | completed/merged |
| WS-222 | ws/222-bungee-tab | ws-222 | ses_dcc5aeda1ffeF2RKbgo609YYE0 | completed/merged (fast-forward) |
| WS-223 | ws/223-allocation-audit | ws-223 | ses_dcc16b264ffepyDO2sd3UvRe3G | completed/merged (audit) |
| WS-224 | ws/224-simplification-audit | ws-224 | ses_dcc16b262ffeHbwxG9mV91PL4u | completed/merged (audit, fast-forward) |
| WS-225 | ws/225-wire-codec-dedup | ws-225 | ses_dcc11b452ffe2TQ3lJd98k8avg | completed/merged |
| WS-226 | ws/226-simplification-fixes | ws-226 | ses_dcc11b447ffe41wgJQ9KHjCl82 | completed/merged |
| WS-227 | ws/227-allocation-fixes | ws-227 | ses_dcc043ffcffehfP2gAco7BPynU | completed/merged (fast-forward) |
| WS-228 | ws/228-final-docs | ws-228 | this session | docs-only finalization |

## Wave 11: batching, shared proxy config and test dedup (WS-229..232)

All rows are based on `e38376e0e` and are completed/merged; WS-230 and WS-232 are test-only dedup,
WS-229 landed with merge `56efa57a5`, and every row is covered by `integration-final14.log` at
`d316d0e6f`. WS-229's original session was interrupted; the continuation finished and committed.

| ID | Branch | Worktree | Session | Status |
|---|---|---|---|---|
| WS-229 | ws/229-converter-batch | ws-229 | ses_dcba54d33ffeMsTxglBglpq5IM (continuation) | completed/merged |
| WS-230 | ws/230-proxy-fixture-dedup | ws-230 | ses_dcbb1706bffeYs54NoeuSgFtEp | completed/merged (test-only) |
| WS-231 | ws/231-shared-proxy-config | ws-231 | ses_dcba3f56affeQWCcedu98iERMe | completed/merged |
| WS-232 | ws/232-core-test-dedup | ws-232 | ses_dcb9abd44ffeCsvVuErS4sQ7Xd | completed/merged (test-only) |
| WS-233 | ws/233-final-docs | ws-233 | this session | docs-only finalization |

The pool is closed at 0 active. The final reactor `integration-final14.log` ran at code state
`d316d0e6f` with `FINAL14_EXIT=0` and BUILD SUCCESS in 01:02; WS-233 is the docs-only finalization on
`ws/233-final-docs` and inherits that evidence. No unmerged `ws/*` branch remains.
