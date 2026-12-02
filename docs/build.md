# Building and Development Commands

This page documents the main build, test, and tooling commands used in this repository. For
background on the module layout and the single-jar remaster direction, see
[ARCHITECTURE.md](ARCHITECTURE.md) and [MODULES.md](MODULES.md).

The reactor comprises the default modules (`authme-api`, `authme-core`, `authme-tools`,
`authme-spigot`) and the `java21-modules` profile (`authme-bungee`, `authme-universal`,
`authme-velocity`), plus the root aggregator. They produce the **universal jar** (the default
download: Spigot, Bungee and Velocity in one file), the standalone **Spigot**, **Bungee** and
**Velocity** jars, and the API jar. Paper and Folia ship inside the `Spigot` jar. There is no
separate Spigot 1.8 jar: `authme-spigot` is one jar for Spigot 1.8.8 and newer, and its two-pass
compile is covered below.

## Requirements

- JDK 17+ for the default reactor modules: `authme-api`, `authme-core`, `authme-tools` and
  `authme-spigot` (Java 8 base bytecode, shaded libraries)
- JDK 21+ for the `java21-modules` profile, which adds `authme-bungee`, `authme-universal`
  and `authme-velocity`. `authme-spigot` compiles its Java 21 adapter classes only when JDK 21 is
  available; on a Java 17 server that adapter is skipped at runtime and the legacy adapter is used.
- `authme-universal` packages the three platform jars and runs `UniversalJarIT` in `verify`.
- JDK 25+ to compile `authme-velocity` (Java 25 bytecode), so the full reactor requires JDK 25+
- Maven 3.8.8+

## The merged Spigot jar

`authme-spigot` produces a single artifact, `AuthMeRemastered-<version>-Spigot.jar`, that supports
Spigot 1.16 through 1.21.x. It is compiled in two passes into the same jar:

1. Java 17 bytecode for `SpigotLegacyPlatformAdapter`, the baseline loadable on older servers.
2. Java 21 bytecode for `Spigot121PlatformAdapter`, `SpigotDialogHelper`, `DialogApiAvailability`
   and `PlayerSignOpenListener`, which provide dialog and sign support.

`AuthMe.loadPlatformAdapter()` selects the first compatible service entry, so one jar covers the
whole supported range; see [MODULES.md](MODULES.md) for the service order and the `api-version: 1.16`
detail (a plugin cannot declare a newer `api-version` than the server).

## Build commands

From the repository root:

```bash
# Build everything available for the current JDK
mvn clean package

# Build without tests
mvn clean package -DskipTests

# Build while skipping long hash tests (-P and -D activate the same profile)
mvn clean package -P skipLongHashTests
mvn clean package -DskipLongHashTests

# Build one deliverable with its dependencies
mvn clean package -pl authme-bungee -am
mvn clean package -pl authme-velocity -am
mvn clean package -pl authme-spigot -am
```

With `-P release`, the full reactor also generates aggregated API docs for all built modules under
`target/site/apidocs` at the repository root. Javadoc is skipped by default; the `release`
profile enables it. The aggregate step uses the same JDK that launches Maven, so it stays aligned
with the active Java 21+ module set.

## Test commands

```bash
# Run tests in authme-core
mvn test -pl authme-core

# Run tests in authme-bungee
mvn test -pl authme-bungee -am

# Run tests in authme-velocity
mvn test -pl authme-velocity -am

# Run tests in the merged Spigot/Paper/Folia module
mvn test -am -pl authme-spigot

# Run the full test suite
mvn test -P skipLongHashTests

# Run one authme-core test class or method
mvn test -Dtest=ClassName -pl authme-core
mvn test -Dtest=ClassName#methodName -pl authme-core

# Generate coverage for authme-core
mvn clean verify -pl authme-core -am
```

## Worker and CI verification

Worker runs use the offline (`-o`) command table in [AGENTS.md](../AGENTS.md) and
[REMASTER.md](REMASTER.md), with `JAVA_HOME=/usr/lib/jvm/zulu25-ca-amd64` for the full reactor.
No live server tests, no network calls and no long hash benchmarks; only a green `mvn -o test`
reactor counts as PASS after merge.

## Running development tools

The tooling lives in `authme-tools`, but you can run it directly from the repository root through the Maven reactor.

```bash
# Show the interactive task runner
mvn -q -pl authme-tools -am -P run-tools process-test-classes

# Regenerate repository docs
mvn -q -pl authme-tools -am -P run-tools process-test-classes "-Dexec.args=updateDocs"

# Regenerate generated command/plugin manifests
mvn -q -pl authme-tools -am -P run-tools process-test-classes "-Dexec.args=generateCommandsYml generatePluginYml"
```

## Generated files

- `docs/commands.md`
- `docs/config.md`
- `docs/hash_algorithms.md`
- `docs/permission_nodes.md`
- `docs/translations.md`
- `docs/proxies/bungee/config.yml`
- `docs/proxies/velocity/config.yml`
- `authme-core/src/main/resources/commands.yml`
- `authme-core/src/main/resources/plugin.yml`
- `authme-core/src/test/resources/plugin.yml`
- module `plugin.yml` files

If you change a generator or template, commit both the source change and the regenerated output.
