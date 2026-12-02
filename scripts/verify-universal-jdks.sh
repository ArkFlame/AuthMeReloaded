#!/usr/bin/env bash
# Cross-JDK isolation probe for the AuthMe universal jar.
#
# Usage: scripts/verify-universal-jdks.sh [path/to/AuthMeRemastered-<ver>-universal.jar]
#
# Matrix (each row SKIPs with a reason when its API jar or JDK is missing):
#   spigot  JDK 8   spigot-api 1.8.8 (legacy base set must load, newer classes must be gated)
#   spigot  JDK 21  paper-api latest 1.21.x (base + modern Spigot classes must load)
#   spigot  JDK 25  paper-api latest 1.21.x (same, on the newest runtime)
#   bungee  JDK 21  bungeecord-api (fr.xephi.authme.bungee must load)
#   velocity JDK 25 velocity-api 4.x (fr.xephi.authme.velocity must load)
# Exit 0 when every run is PASS or SKIP, 1 when any run FAILs, 2 on setup error.
set -u

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
M2_REPO="${M2_REPO:-$HOME/.m2/repository}"
JDK8="${JDK8:-/usr/lib/jvm/zulu8-ca-amd64}"
JDK21="${JDK21:-/usr/lib/jvm/zulu21}"
JDK25="${JDK25:-/usr/lib/jvm/zulu25-ca-amd64}"
PROBE_SRC="$REPO_ROOT/scripts/universal-probe/CrossJdkProbe.java"
WORK="${VERIFY_UNIVERSAL_WORK:-${TMPDIR:-/tmp}/authme-universal-probe.$$}"

die() { echo "ERROR $*" >&2; exit 2; }

UNIVERSAL_JAR="${1:-}"
if [ -z "$UNIVERSAL_JAR" ]; then
    UNIVERSAL_JAR="$(ls -t "$REPO_ROOT"/authme-universal/target/*-universal.jar 2>/dev/null | head -1)"
fi
[ -n "$UNIVERSAL_JAR" ] && [ -f "$UNIVERSAL_JAR" ] || die "universal jar not found; pass its path as the first argument"
UNIVERSAL_JAR="$(cd "$(dirname "$UNIVERSAL_JAR")" && pwd)/$(basename "$UNIVERSAL_JAR")"
[ -f "$PROBE_SRC" ] || die "probe source missing: $PROBE_SRC"
[ -x "$JDK25/bin/javac" ] || die "JDK 25 javac required to compile the probe: $JDK25"

# Newest jar in a directory tree matching a name pattern (version-sorted, sources/javadoc excluded).
newest_jar() {
    local root="$1" pattern="$2"
    [ -d "$root" ] || return 0
    find "$root" -type f -name "$pattern" ! -name '*sources*' ! -name '*javadoc*' ! -name '*shaded*' 2>/dev/null \
        | sort -V | tail -1
}

SPIGOT8_API="$(newest_jar "$M2_REPO/org/spigotmc/spigot-api" 'spigot-api-1.8.8*.jar')"
PAPER_API="$(newest_jar "$M2_REPO/io/papermc/paper/paper-api" 'paper-api-1.21.*.jar')"
BUNGEE_API="$(newest_jar "$M2_REPO/net/md-5/bungeecord-api" 'bungeecord-api-1.2[01]*.jar')"
VELOCITY_API="$(newest_jar "$M2_REPO/com/velocitypowered/velocity-api" 'velocity-api-4.*.jar')"
# Adventure is a transitive dependency of the Paper and Spigot-side code, not part of either API jar.
ADVENTURE_KEY="$(newest_jar "$M2_REPO/net/kyori/adventure-key" 'adventure-key-4.*.jar')"
ADVENTURE_API="$(newest_jar "$M2_REPO/net/kyori/adventure-api" 'adventure-api-4.*.jar')"
ADVENTURE_EXTRA="${ADVENTURE_KEY}:${ADVENTURE_API}"

mkdir -p "$WORK/probe" || die "cannot create $WORK"
trap 'rm -rf "$WORK"' EXIT

# Probe is compiled with --release 8 so the same class file runs on every JDK in the matrix.
if ! "$JDK25/bin/javac" --release 8 -Xlint:-options -d "$WORK/probe" "$PROBE_SRC"; then
    die "probe compile failed"
fi

overall=0
run_case() {
    # run_case <platform> <jdk-home> <api-jar-or-empty> <api-label> [extra-classpath]
    local platform="$1" jdk="$2" api="$3" label="$4" extras="${5:-}"
    local tag="$platform/$(basename "$jdk")"
    if [ ! -x "$jdk/bin/java" ]; then
        echo "SKIP platform=$platform jdk=$(basename "$jdk") reason=JDK-not-installed"
        return
    fi
    if [ -z "$api" ]; then
        echo "SKIP platform=$platform jdk=$(basename "$jdk") reason=$label-not-found-in-$M2_REPO"
        return
    fi
    local out status
    out="$("$jdk/bin/java" -cp "$WORK/probe" CrossJdkProbe "$platform" "$UNIVERSAL_JAR" "$api" "$extras" 2>&1)"
    status=$?
    printf '%s\n' "$out"
    if [ "$status" -ne 0 ]; then
        echo "  -> $tag exit=$status"
        overall=1
    fi
}

echo "universal=$UNIVERSAL_JAR"
run_case spigot "$JDK8" "$SPIGOT8_API" spigot-api-1.8.8 "$ADVENTURE_EXTRA"
run_case spigot "$JDK21" "$PAPER_API" paper-api-1.21 "$ADVENTURE_EXTRA"
run_case spigot "$JDK25" "$PAPER_API" paper-api-1.21 "$ADVENTURE_EXTRA"
run_case bungee "$JDK21" "$BUNGEE_API" bungeecord-api-1.21
run_case velocity "$JDK25" "$VELOCITY_API" velocity-api-4.x

if [ "$overall" -eq 0 ]; then
    echo "OVERALL PASS"
else
    echo "OVERALL FAIL"
fi
exit "$overall"
