# AuthMeRemastered universal jar: setup and migration

The **universal jar** (`AuthMeRemastered-<version>-<sha>-universal.jar`) is the default download. One file
carries three platform entrypoints:

| Server | Descriptor inside the jar | Main class | Runtime |
|--------|---------------------------|------------|---------|
| Spigot, Paper, Folia 1.16-1.21.x | `plugin.yml` | `fr.xephi.authme.AuthMe` | Java 17+ (Java 21 enables the dialog adapter) |
| BungeeCord, Waterfall | `bungee.yml` | `fr.xephi.authme.bungee.AuthMeBungeePlugin` | Java 21+ |
| Velocity 4.x | `velocity-plugin.json` | `fr.xephi.authme.velocity.AuthMeVelocityPlugin` | Java 25 |

Each server reads only its own descriptor and loads only its own platform package. The shared
`fr.xephi.authme` core is included once, and the Spigot libraries stay relocated under `fr.xephi.authme.libs`.

Platform-only jars (`-Spigot`, `-Bungee`, `-Velocity`) are still published for servers that want the smaller file.
The API jar `AuthMeRemastered-API-<version>-<sha>.jar` is separate and unchanged.

## Choosing a jar

1. Start with `-universal.jar`. It is the only file most servers need.
2. Use `-Spigot.jar`, `-Bungee.jar` or `-Velocity.jar` only when a size-sensitive or audited deployment requires
   the single-platform artifact. Behavior and configuration are identical.
3. Do not put two AuthMe jars in one `plugins/` folder. Spigot, BungeeCord and Velocity each load their own copy,
   and two copies of the same plugin id conflict.

## Setup checklist

- Confirm the server version before installing: Spigot/Paper/Folia 1.16-1.21.x, Waterfall or BungeeCord 1.21,
  Velocity 4.x on Java 25.
- Java: Spigot runs on Java 8+ (Java 21 enables the dialog adapter), BungeeCord needs Java 21+, Velocity needs Java 25.
  The universal jar does not change these requirements; the server's own Java decides what loads.
- Start the server once so AuthMe writes its default `config.yml` into its data folder, then stop it.
- Secrets (database password, mail password, Discord tokens): fill them in before the first real start, and keep
  them out of version control. Do not commit `config.yml` files that contain real passwords.
- Proxy setups: install AuthMe on the proxy (BungeeCord or Velocity) and on each backend Spigot server that
  authenticates players, using the same database settings for shared data.

## Migrating from separate jars

1. Stop the server.
2. Remove the old platform jar (`AuthMeRemastered-<version>-<sha>-Spigot.jar`, `-Bungee.jar` or `-Velocity.jar`).
3. Copy `AuthMeRemastered-<version>-<sha>-universal.jar` into the same `plugins/` folder.
4. Keep `plugins/AuthMe/` unchanged. Configuration keys, messages, permissions and database files are the same.
5. Start the server and check the log for `AuthMe` enabling without errors.

Spigot servers from 1.8.8 upward use the Spigot module inside the universal jar. There is no separate
Spigot 1.8 jar any more.

## For maintainers

- `authme-universal` shades `authme-spigot`, `authme-bungee` and `authme-velocity`. It copies no sources.
- `UniversalJarIT` runs in `verify` and checks: no test classes, descriptors and main classes present, class file
  versions per platform (`universal.*.max.major` properties in `authme-universal/pom.xml`), no conflicting duplicate
  entries across the three inputs, every input entry kept, Multi-Release header, classloader isolation with one
  platform API per classpath, and a size report at `authme-universal/target/universal-size-report.txt`.
- Run it with `mvn -o -pl authme-universal -am verify` on Java 25 after `package` of the upstream modules.
