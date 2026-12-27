pg() { # name T E X
  printf "online-mode=false\nlevel-seed=4242\nview-distance=8\nsimulation-distance=5\nmax-tick-time=-1\nspawn-protection=0\nallow-flight=true\n$3\n" > server.properties
  rm -f mods/*[eE]asy[aA]uth*.jar
  timeout $2 java -Xms6G -Xmx6G -XX:+UseG1GC -Dfp.run=$1 "$4" "$5" "${6:--Dx=1}" -jar server.jar nogui > run-$1.log 2>&1 < /dev/null
  echo "##### $1 (exit $?)"; grep -a -v 'Start loading plugin' run-$1.log | grep -a -i "Paused Chunky\|carries on\|ahead\|Saved and unloaded\|Chunky\]\|#### \|OutOfMemory\|mixin.*fail\|start l\|settling" | cut -c1-190 | tail -${7:-60}; echo "--- file"; cat world/jaymoskingdoms-pregen.txt; ls -la world/dimensions/minecraft/overworld/region world/region 2>/dev/null | tail -40; ls config/chunky/tasks 2>/dev/null && cat config/chunky/tasks/*; }
rm -rf world config/chunky
pg nobody 780 "pause-when-empty-seconds=60" "-Dfp.min=0" "-Dfp.commands=chunky quiet 30" "-Dfp.legs=gen,0,40000,0,0,1"
pg stay 900 "" "-Dfp.settle=400" "-Dfp.legs=l,0,20000,9000,0,0"
pg again 240 "pause-when-empty-seconds=60" "-Dfp.min=0" "-Dfp.commands=chunky quiet 30" "-Dfp.legs=gen,0,40000,0,0,1"
crash
