# Migration guide

This page covers two upgrades:

1. From the separate `authme-spigot-1.8` jar to the single Spigot jar.
2. From the separate Bungee and Velocity jars to the universal jar.

Your data and configuration carry over in both cases. Stop the server, swap the jar, and start it again.

## Java requirements

| Platform | Minimum Java | Notes |
|----------|--------------|-------|
| Spigot, Paper, Folia 1.8.8 to 1.21.x | Java 8 | Java 21 adds the dialog adapter. It is optional. |
| BungeeCord, Waterfall | Java 21 | |
| Velocity 4.x | Java 25 | |

The jar does not change these numbers. The Java that runs the server decides what loads.

## Which file to download

| Situation | Download |
|-----------|----------|
| Any server, or you are not sure | `AuthMeRemastered-<version>-<sha>-universal.jar` (default) |
| Spigot-only network, smallest file | `AuthMeRemastered-<version>-<sha>-Spigot.jar` |
| BungeeCord or Velocity only | `-Bungee.jar` or `-Velocity.jar` |

Put exactly one AuthMe jar in each server's `plugins/` folder. Two AuthMe jars on one server make the plugin fail to load.

## 1. From `authme-spigot-1.8` to the single Spigot jar

The separate Spigot 1.8 jar is replaced by `AuthMeRemastered-<version>-<sha>-Spigot.jar`, which covers Spigot 1.8.8 and newer, Paper and Folia.

1. Stop the server.
2. Delete the old `authme-spigot-1.8` jar from `plugins/`.
3. Copy the new `-Spigot.jar` (or the universal jar) into `plugins/`.
4. Start the server and read the startup log. Configuration problems appear as `CONFIGURATION ERROR` lines.

What stays the same:

- The data folder `plugins/AuthMe/`, including `config.yml`, the database, and the message files.
- Configuration keys. Old keys are migrated automatically on start, as before.
- Permissions, commands, and the plugin id `AuthMe`.

Java 8 still works on a 1.8.8 server. You do not need to change the server's Java for this step.

## 2. From separate platform jars to the universal jar

The universal jar contains the Spigot, Bungee and Velocity code in one file. Each server loads only its own platform code.

1. Stop the server or proxy.
2. Delete the old `AuthMeRemastered-*-Spigot.jar`, `-Bungee.jar` or `-Velocity.jar` from `plugins/`.
3. Copy `AuthMeRemastered-<version>-<sha>-universal.jar` into `plugins/`.
4. Start the server and check the log.

Configuration files are read from the same data folder as before. You do not need to edit them just to change the jar, except for the shared secret below.

### Shared secret

The proxy and every backend must use the same `proxySharedSecret` and `Hooks.proxySharedSecret`. The plugin now checks the secret at startup and refuses `perform.login` messages (fail closed) unless it is usable:

- It must not be empty.
- It must not be a placeholder such as `change-me`, `secret` or `password`.
- It must be at least 16 characters.
- It must not repeat a single character.

Generated secrets are 64 hex characters and pass. If an older install has a short or placeholder secret:

1. Clear `proxySharedSecret` in the proxy config, or keep the existing value if it is long enough.
2. Start the proxy once. A new 64-character secret is written.
3. Copy that value to `Hooks.proxySharedSecret` in the `config.yml` of every backend server.
4. Restart the backends, or run `/authme reload`.

Backends with `Hooks.bungeecord: false` are not affected.

## Checking the result

- Look for `CONFIGURATION ERROR` in the startup log. Each line names the key and the problem.
- On a proxy network, a backend that rejects proxy logins logs `Rejected perform.login` with the reason (secret not set, placeholder, too short, or invalid HMAC). Fix the secret on that backend. See [proxies/configuration.md](proxies/configuration.md).
