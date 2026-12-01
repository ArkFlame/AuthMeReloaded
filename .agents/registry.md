# Workstream registry

Status: `planned` | `running` | `reported` | `merged` | `verified` | `blocked` | `failed`.
Base: `master` at the commit that added this file (all worktrees branch from it).

| ID | Scope (owned paths) | Branch | Worktree | Status |
|---|---|---|---|---|
| WS-01 | `authme-api/src/{main,test}` | ws/01-api | ws-01 | planned |
| WS-02 | `authme-core/.../settings` | ws/02-settings | ws-02 | planned |
| WS-03 | `authme-core/.../datasource` | ws/03-datasource | ws-03 | planned |
| WS-04 | `authme-core/.../data` except `limbo` | ws/04-data | ws-04 | planned |
| WS-05 | `authme-core/.../data/limbo` | ws/05-limbo | ws-05 | planned |
| WS-06 | `authme-core/.../process` (join, login, quit) | ws/06-process-login | ws-06 | planned |
| WS-07 | `authme-core/.../process` (register, email, changepassword, logout, unregister) | ws/07-process-account | ws-07 | planned |
| WS-08 | `authme-core/.../security/crypts` | ws/08-crypts | ws-08 | planned |
| WS-09 | `authme-core/.../security` (root, totp) | ws/09-security | ws-09 | planned |
| WS-10 | `authme-core/.../command` (root + help) | ws/10-command-core | ws-10 | planned |
| WS-11 | `authme-core/.../command/executable/authme` | ws/11-command-admin | ws-11 | planned |
| WS-12 | `authme-core/.../command/executable` (login, logout, register, changepassword, unregister, totp) | ws/12-command-account | ws-12 | planned |
| WS-13 | `authme-core/.../command/executable` (captcha, email, premium, verification) | ws/13-command-extra | ws-13 | planned |
| WS-14 | `authme-core/.../service` (Bukkit, Teleportation, Session, Common, Validation, Mojang, GeoIp, AntiBot, Backup, Migration) | ws/14-service-core | ws-14 | planned |
| WS-15 | `authme-core/.../service` (premium, email, recovery, dialog, proxy, hooks) | ws/15-service-extra | ws-15 | planned |
| WS-16 | `authme-core/.../listener` | ws/16-listener | ws-16 | planned |
| WS-17 | `authme-core/.../platform`, `.../proxy` | ws/17-platform | ws-17 | planned |
| WS-18 | `authme-core/.../util`, `.../task` | ws/18-util | ws-18 | planned |
| WS-19 | `.../initialization`, `AuthMe.java`, `ConsoleLogger.java`, `.../api` (core impl) | ws/19-kernel | ws-19 | planned |
| WS-20 | `authme-core/.../message` | ws/20-message | ws-20 | planned |
| WS-21 | `authme-core/.../permission`, `.../output`, `.../mail` | ws/21-permission | ws-21 | planned |
| WS-22 | `authme-spigot` module | ws/22-spigot | ws-22 | planned |
| WS-23 | `authme-bungee` module | ws/23-bungee | ws-23 | planned |
| WS-24 | `authme-velocity` module | ws/24-velocity | ws-24 | planned |
| WS-25 | `authme-tools` module | ws/25-tools | ws-25 | planned |
| WS-26 | build: poms, shade, profiles, CI config | ws/26-build | ws-26 | planned |
| WS-27 | tests: shared fixtures, dedup, organization (after behavior work) | ws/27-tests | ws-27 | planned |
| WS-28 | docs: README, ARCHITECTURE, config docs, AGENTS upkeep | ws/28-docs | ws-28 | planned |

## Merge log

Recorded in `integration.md`.
