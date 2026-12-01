# Worker sessions

Pool ceiling: 20 concurrent CODER workers; a finished worker's slot is refilled from the backlog.
Verified-hash rule: before merge, the orchestrator confirms the reported hash with
`git cat-file -t <hash>` (or `git rev-parse <hash>`), checks `git status --short` is clean on the
worker branch, merges, then requires a green full reactor (`integration-full1.log`) for `verified`.
A worker's scoped test result is evidence for its scope only. Snapshot: `master` `4d54d8a08`.

## Wave 1 and 2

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

## Wave 3: reliability and performance fixes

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

## Wave 4: final behavior and test passes (all merged)

| ID | Branch | Worktree | Session |
|---|---|---|---|
| WS-54 | ws/54-command-dispatch | ws-54 | not recorded |
| WS-55 | ws/55-crypts-charset | ws-55 | not recorded |
| WS-56 | ws/56-service-caches | ws-56 | not recorded |
| WS-57 | ws/57-message-output | ws-57 | not recorded |
| WS-58 | ws/58-listeners-deep | ws-58 | not recorded |
| WS-59 | ws/59-docs-remaster | ws-59 | not recorded |
| WS-60 | ws/60-test-flake | ws-60 | not recorded |
| WS-61 | ws/61-permission-mail | ws-61 | not recorded |

## Remaining active wave (WS-62..WS-78)

Planned slots use no session yet. Active and reported rows are the only ones with commits.

| ID | Branch | Worktree | Session | State |
|---|---|---|---|---|
| WS-62 | ws/62-data-auth-cache | ws-62 | not recorded | merged (`5f9fc0b3a`) |
| WS-63 | ws/63-task-scheduler | ws-63 | not recorded | running (`b360cccb3`) |
| WS-64 | ws/64-spigot-platform | ws-64 | not recorded | merged (`d141aa5b5`) |
| WS-66 | ws/66-authme-reload | ws-66 | not recorded | merged (`45ac44e4f`) |
| WS-67 | ws/67-proxy-deep | ws-67 | — | planned |
| WS-68 | ws/68-tools-hardening | ws-68 | — | planned |
| WS-69 | ws/69-db-schema | ws-69 | — | planned |
| WS-70 | ws/70-command-hotpath | ws-70 | — | planned |
| WS-71 | ws/71-test-dedup-2 | ws-71 | — | planned |
| WS-72 | ws/72-startup-tests | ws-72 | — | planned |
| WS-73 | ws/73-api-deep | ws-73 | not recorded | merged (`4d54d8a08`) |
| WS-74 | ws/74-command-tests | ws-74 | — | planned |
| WS-75 | ws/75-verification-semantics | ws-75 | not recorded | merged (`f58dbb765`) |
| WS-76 | ws/76-proxy-hmac | ws-76 | not recorded | merged (`2aa21c750`) |
| WS-77 | ws/77-spigot18 | ws-77 | not recorded | running (`3967319d8`) |
| WS-78 | ws/78-docs-final | ws-78 | ses_dd02f6037ffeXR04KKT182cIqn | reported |

## Notes

- WS-32 and WS-37 were rebased after master advanced; their reported hashes are branch heads verified before merge.
- WS-43's first report was invalid; the redo produced verified commit `9099b1527`, merged through `59e0ba4ee`.
- WS-62, 64, 66, 73, 75 and 76 merged after the last full-reactor run, so they are `merged`, not `verified`.
- WS-79..WS-82 were opened after this snapshot; their sessions are tracked by the orchestrator.
- Never run two Maven commands against the main `authme-core/target` at the same time.
