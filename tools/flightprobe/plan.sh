pg() { # name T E X
  printf "online-mode=false\nlevel-seed=4242\nview-distance=5\nsimulation-distance=4\nmax-tick-time=-1\nspawn-protection=0\nallow-flight=true\n$3\n" > server.properties
  rm -f mods/*[eE]asy[aA]uth*.jar
  timeout $2 java -Xms6G -Xmx6G -XX:+UseG1GC -Dfp.run=$1 "$4" "$5" "${6:--Dx=1}" -jar server.jar nogui > run-$1.log 2>&1 < /dev/null
  echo "##### $1 (exit $?)"; grep -a -v 'Start loading plugin\|Task running' run-$1.log | grep -a -i "Paused Chunky\|carries on\|ahead\|Saved and unloaded\|Chunky\]\|\[fp\]\|OutOfMemory" | cut -c1-230 | head -${7:-90}; echo "--- file"; cat world/jaymoskingdoms-pregen.txt; ls -la world/dimensions/minecraft/overworld/region | awk '$5>5000000'; }
rm -rf world config/chunky
pg stay 780 "" "-Dfp.settle=400" "-Dfp.legs=l,0,20000,9000,0,0"
crash
