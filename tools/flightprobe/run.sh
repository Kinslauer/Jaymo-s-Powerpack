#!/bin/bash
P=$PWD/tools/flightprobe; cd /tmp/server
fly() { # name legs view sim extra
  printf "online-mode=false\nlevel-seed=4242\nview-distance=$3\nsimulation-distance=$4\nmax-tick-time=-1\nspawn-protection=0\nallow-flight=true\n" > server.properties
  mkdir -p world && echo off > world/jaymoskingdoms-pregen.txt
  timeout ${T:-900} java -Xms6G -Xmx6G -XX:+UseG1GC -XX:MaxGCPauseMillis=130 -XX:+ParallelRefProcEnabled -XX:+DisableExplicitGC -XX:+UnlockExperimentalVMOptions -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 -XX:SurvivorRatio=32 -XX:MaxTenuringThreshold=1 -XX:+PerfDisableSharedMem -XX:+UnlockDiagnosticVMOptions -XX:+DebugNonSafepoints -Dfp.run=$1 "-Dfp.legs=$2" $5 -jar server.jar nogui > run-$1.log 2>&1 < /dev/null
  echo "##### $1 (exit $?) view $3 sim $4"; grep -a "\[fp\]" run-$1.log
}
rep() { for f in fp/$1; do [ -f "$f" ] || continue; echo "----- $f"; python3 -I $P/report.py $f ${2:-1.5} ${3:-tree} $4; done; }
nproc; free -g | head -2
logs() { grep -a -E "Can't keep up|\[functions\]|Executor Parallelism|Paused Chunky|Country ?Roads" run-$1.log | cut -c1-400 | head -${2:-25}; grep -a -A40 "\[stall\]" run-$1.log | cut -c1-200 | head -${3:-90}; }
crash() { ls crash-reports 2>/dev/null; for f in crash-reports/*.txt; do [ -f "$f" ] && head -60 "$f" | cut -c1-220; done; rm -rf crash-reports; }
T=2100 fly new "new20,1.0,1200,0,0,1" 12 8 "-Dfp.settle=14000"
crash; logs new
fly saved "saved48,2.4,440,0,0,1" 12 8
crash; logs saved
du -sh world
ls config | head -400 | tr '\n' ' '; echo; echo "== c2me"; cat config/c2me.toml | grep -v "^\s*#" | grep -v "^$" | head -200
rep "new-new20-server.txt" 1.5; rep "new-new20-server.txt" 1 flat 60
rep "saved-saved48-server.txt" 1.5; rep "saved-saved48-server.txt" 1 flat 60
rep "new-new20-workers.txt" 2 flat 60; rep "saved-saved48-workers.txt" 2 flat 40
rep "saved-*tick0*" 5; rep "saved-*tick1*" 5; rep "new-*tick0*" 5; rep "new-*tick1*" 5; rep "new-*tick2*" 5
[ -d fp ] || tail -80 run-new.log
