# Modules

AuthMeReloaded is built as several Maven modules. The plugin deliverables are the
**universal** jar (the default download: Spigot, Bungee and Velocity in one file), the
standalone **Spigot**, **Bungee** and **Velocity** jars, and the standalone **API** jar
from `authme-api`. Paper and Folia are supported by the single `Spigot` jar, not by
separate modules. This page lists the modules and explains how the Spigot jar is built
and how it picks a platform adapter at startup.

[ARCHITECTURE.md](ARCHITECTURE.md) describes the platform layer and scheduler
design; [build.md](build.md) covers build commands and JDK requirements.

## Module list

| Module | Artifact | Purpose |
| --- | --- | --- |
| `authme-api` | API jar | Public API other plugins compile against |
| `authme-core` | — | Platform-independent plugin code; Java 8 bytecode |
| `authme-tools` | — | Build-time tooling |
| `authme-spigot` | `<name>-<version>-Spigot.jar` | Single Spigot jar for 1.8.8 and newer (Spigot, Paper, Folia) |
| `authme-bungee` | `<name>-<version>-Bungee.jar` | BungeeCord proxy plugin |
| `authme-velocity` | `<name>-<version>-Velocity.jar` | Velocity 4.x proxy plugin (Java 25) |
| `authme-universal` | `<name>-<version>-universal.jar` | Packages the Spigot, Bungee and Velocity module outputs into one jar; copies no sources |

Each platform module keeps a thin main artifact (`-<Platform>-thin.jar`, not shipped) and
attaches its self-contained shaded jar under the platform classifier at the standalone file
name shown above. `authme-universal` depends on those classified jars.

## The unified Spigot jar

`authme-spigot` produces one jar, `<name>-<version>-Spigot.jar`, covering Spigot 1.8.8
and newer. It compiles in two passes into one output:

1. **Java 8 base pass** — the bytecode every server loads, including the legacy adapter
   for Spigot 1.8.8 through 1.15.2.
2. **Java 21 pass** — `Spigot121PlatformAdapter`, `SpigotDialogHelper`,
   `DialogApiAvailability`, `PlayerSignOpenListener` and the other modern adapter classes.

Only the Java 21 classes are compiled at Java 21 bytecode. On a server running an older
Java version they are never loaded, because the adapter selection below skips them.

`plugin.yml` declares `api-version: 1.13`, the lowest supported API, because a plugin
cannot declare a newer `api-version` than the server it runs on.

## Adapter selection

`META-INF/services/fr.xephi.authme.platform.PlatformAdapter` lists, in order:

1. `fr.xephi.authme.platform.Spigot121PlatformAdapter`
2. `fr.xephi.authme.platform.SpigotLegacyPlatformAdapter`

`AuthMe.loadPlatformAdapter()` walks those entries and returns the first compatible
adapter. On Java 21 the modern adapter loads first and is selected; on an older Java
version it fails to load (`UnsupportedClassVersionError`) and is skipped, so the legacy
adapter is chosen. Feature checks such as `DialogApiAvailability` keep dialog and
sign-open behavior behind capability detection.

## Still-separate modules

- `authme-bungee` and `authme-velocity` are proxy plugins and do not share the Bukkit
  platform layer. They remain standalone jars and are also packaged into the universal jar.
- `authme-api`, `authme-core` and `authme-tools` are not plugin deliverables;
  `authme-core` remains at Java 8 bytecode and is shared by every plugin jar.

## Constraints preserved

The consolidation kept the guardrails from the earlier plan: no behavior change and
no configuration key/default, message, permission, plugin id/name, main class or
package change; `authme-core` stays at Java 8 bytecode; Spigot 1.8 remains supported;
and Folia safety is preserved.
