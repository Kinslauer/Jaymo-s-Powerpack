#!/usr/bin/env bash
# Times old against new on this one machine, in turn and back again, so a machine that slows down as it goes is no one's loss.
# Usage: time_runs.sh <rounds> ; the two versions' mods are in versions/old and versions/new.
set -eo pipefail
mkdir -p out
export FLESH_TIME=1
for side in old new; do
  rm -rf "play/$side"; mkdir -p "play/$side"
  cp versions/$side/*.jar "play/$side/"
  # (it calls OpenGL itself, which ends the game under the software Vulkan here)
  rm -f "play/$side"/tacz-*.jar
done
n=10
for ((round = 0; round < $1; round++)); do
  if ((round % 2)); then order="new old"; else order="old new"; fi
  for side in $order; do
    to="$PWD/out/$n.$side"; mkdir -p "$to"
    rm -rf tools/flesh/rig/run
    if ! FLESH_MODS="$PWD/play/$side" FLESH_OUT="$to" xvfb-run -a -s "-screen 0 1280x1024x24" sh ./gradlew -p tools/flesh/rig runFilm --no-daemon --stacktrace > "$to/log.txt" 2>&1; then
      tail -n 150 "$to/log.txt"; exit 1
    fi
    echo "$n.$side"; grep "flesh-time\]" "$to/log.txt"
    test -s "$to/time.tsv"
    n=$((n + 1))
  done
done
# Once more each with the JVM's own recorder on, for where the time goes; these don't count for the times.
for side in old new; do
  rm -rf tools/flesh/rig/run; mkdir -p "out/where/$side"
  FLESH_JFR="$PWD/out/where/$side.jfr" FLESH_MODS="$PWD/play/$side" FLESH_OUT="$PWD/out/where/$side" xvfb-run -a -s "-screen 0 1280x1024x24" sh ./gradlew -p tools/flesh/rig runFilm --no-daemon --stacktrace > "out/where/$side/log.txt" 2>&1 || { tail -n 80 "out/where/$side/log.txt"; exit 1; }
  ls -la "out/where/$side.jfr"
  jfr print --stack-depth 96 --events jdk.ExecutionSample,jdk.ObjectAllocationSample "out/where/$side.jfr" | gzip > "out/where/$side.txt.gz"; rm "out/where/$side.jfr"
done
