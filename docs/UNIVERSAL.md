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

## Cross-JDK verification

`scripts/verify-universal-jdks.sh [universal.jar]` runs `scripts/universal-probe/CrossJdkProbe.java` on the real
installed JDKs (`/usr/lib/jvm/zulu8-ca-amd64`, `zulu21`, `zulu25-ca-amd64`; override with `JDK8`, `JDK21`, `JDK25`).
The probe is compiled with `javac --release 8`, so one class file runs on every JDK. API jars are discovered under
`~/.m2/repository` (override with `M2_REPO`); a missing JDK or API jar prints `SKIP` with the reason.

Matrix and what each run asserts:

| Run | JDK | API jar (offline, `~/.m2`) | Asserts |
|-----|-----|----------------------------|---------|
| spigot | 8 | spigot-api 1.8.8 | every `fr.xephi.authme` class (non-Bungee, non-Velocity) with class major 52 loads with `Class.forName(init=false)`; classes compiled for newer majors are rejected with `UnsupportedClassVersionError` (counted as gated) |
| spigot | 21, 25 | paper-api 1.21.x | same loading rules, and every class with major at or below the runtime loads |
| bungee | 21 | bungeecord-api 1.21 | `fr.xephi.authme.bungee` classes load, `AuthMeBungeePlugin` is reached |
| velocity | 25 | velocity-api 4.x | `fr.xephi.authme.velocity` classes load, `AuthMeVelocityPlugin` is reached |

Each run uses an isolated `URLClassLoader` whose parent is the platform loader. It holds only the universal jar, the
one platform API jar, and (Spigot runs only) the Adventure 4.x `adventure-key` and `adventure-api` jars. The probe
FAILs when:

- any class whose major is at or below the runtime throws `UnsupportedClassVersionError` or any other error except
  `NoClassDefFoundError`;
- a class above the runtime major loads (the version gate is missing);
- the entrypoint or no class at all loads;
- the platform API class is not visible, the other platform's API is visible, or the probe's own classes leak in.

Exit 0 means all runs PASS or SKIP. Exit 1 means at least one run FAILed. Exit 2 means a setup error (missing universal
jar, missing javac on JDK 25). A negative check was run: the Bungee probe on JDK 8 FAILs with `gatedNewerClasses=24`
and `loaded=0`, so a broken matrix cannot pass silently.

What is covered:

- The class file version gate per JDK: Java 8 base classes load on JDK 8, modern Spigot classes are gated on JDK 8, and
  Bungee and Velocity classes load on their required runtimes.
- Classloader isolation of each platform API and of the probe classpath.
- Loadability of every class that the JVM parses at `Class.forName` time (class file parsing, version check, and
  superclass resolution against the supplied API jars).

What is not covered:

- No server is started, no plugin is enabled, and no `onEnable` or event code runs. This is loading, not behavior.
- `NoClassDefFoundError` for optional third-party libraries (netty, packetevents, log4j, prometheus, codahale, and
  Adventure beyond key/api) is reported as `versionAcceptedDepMissing` and does not fail. The JVM accepts the class
  file version before it resolves supertypes, so the version is verified; the missing library is not. Those libraries
  are not on the probe classpath.
- The Spigot JDK 8 run uses spigot-api 1.8.8 without Paper's adventure stack, so `AuthMe` itself reports a missing
  `net/kyori/adventure` dependency on that run only if the Adventure jars are absent; this script adds them.
- Versions are whatever is installed in `~/.m2`. The paper-api is the newest 1.21.x, the Bungee API is 1.21, and the
  Velocity API is 4.x. Other API versions are not tested.
- The script checks the jar path it is given and does not rebuild it. Run `mvn -o -pl authme-universal -am package`
  first so the jar matches the source tree.
- Velocity is not run on JDK 21 or Bungee on JDK 25; the descriptor-required runtimes are the only ones probed.
- `UniversalJarIT` remains the Maven gate. This script is a manual, offline, cross-JDK complement, not a CI step.
