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
T=2700 fly town "stand,0,90000,0,0,1" 12 8 "-Dfp.settle=9000 -Dfp.village=true -Dfp.sprint=true -Dfp.y=110"
grep -a -E "is kept|chunks found|past" run-town.log | cut -c1-400 | tail -60
du -sh world/jaymospowers/past world/region world/dimensions/minecraft/overworld/region 2>/dev/null; ls -la world/jaymospowers/past world/jaymospowers/past/land | head -40
rep "town-stand-server.txt" 1 flat 70 | grep -iE "past|frames|mod" | head
tail -5 run-town.log | cut -c1-300
echo "##### what went wrong"; grep -a -n -E "Caused by|Exception|/ERROR|/FATAL|Stopping|crash" run-town.log | cut -c1-300 | head -60
for f in crash-reports/*.txt; do [ -f "$f" ] && head -60 "$f" | cut -c1-240; done
