#!/usr/bin/env bash
# One game with one version's mods: play.sh <set: powers, kitchen or client> <old, base or new> <where to write> <proof or proofClient>.
# The jars are in all/now-<version>, FLESH_JOB says what the game does.
set -eo pipefail
set="$1" side="$2" out="$3" run="$4"
mods="$PWD/all/now-$side" play="$PWD/play/$set-$side"
rm -rf "$play"; mkdir -p "$play" "$out"
if [ "$set" = kitchen ]; then
  cp "$mods"/{jaymos-kitchen,balm,cooking-for-blockheads,geckolib,player-animation-library}-*.jar "$play/"
else
  cp "$mods"/*.jar "$play/"
  # (TaCZ calls OpenGL itself, which ends the game under the software Vulkan here; nobody in the fight has a gun)
  if [ "$set" = client ]; then rm -f "$play"/tacz-*.jar; fi
fi
rm -rf tools/flesh/perf/rig/run tools/flesh/perf/rig/run-client
export FLESH_MODS="$play" FLESH_ALL="$mods" FLESH_OUT="$out"
start=(sh ./gradlew -p tools/flesh/perf/rig "run${run^}" --no-daemon --stacktrace)
if [ "$run" = proofClient ]; then start=(xvfb-run -a -s "-screen 0 1280x1024x24" "${start[@]}"); fi
began=$SECONDS
if ! "${start[@]}" > "$out/log.txt" 2>&1; then tail -n 150 "$out/log.txt"; exit 1; fi
grep "flesh-perf\]" "$out/log.txt" || true
echo "$set $side took $((SECONDS - began)) s"
