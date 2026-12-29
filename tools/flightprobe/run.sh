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
T=700 fly look "" 8 8 "-Dfp.times=tink"
T=1200 fly long "" 8 8 "-Dfp.times=long"
grep -a -iE "error|exception" run-look.log run-long.log | grep -aiE "jaymo|past|long|tinker" | cut -c1-300 | sort | uniq -c | sort -rn | head -20
tail -5 run-look.log | cut -c1-300
for f in crash-reports/*.txt; do [ -f "$f" ] && head -40 "$f" | cut -c1-240; done
