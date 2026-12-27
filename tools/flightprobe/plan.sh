pg() { rm -rf world; E="$2" T=460 fly $1 "gen,0,20000,0,0,1" 8 5 "-Dfp.commands=chunky world minecraft:overworld;chunky shape square;chunky center 0 0;chunky radius 800;chunky quiet 15;chunky start" & P=$!
for i in $(seq 1 23); do sleep 20; echo "$1 $((i*20)) s: $(du -sm world 2>/dev/null | cut -f1) MB on disk, server $(ps -C java -o rss= | awk '{s+=$1} END{print int(s/1024)}') MB"; done > size-$1.txt; wait $P; cat size-$1.txt
grep -a -i "Task running\|paus" run-$1.log | cut -c1-200 | tail -30; }
pg paused "pause-when-empty-seconds=60"
pg awake "pause-when-empty-seconds=-1"
crash
