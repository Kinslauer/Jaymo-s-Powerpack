pre() { rm -rf world; T=${3:-420} X="$2" fly $1 "gen,0,3600,0,0,1" 8 5 "-Dfp.commands=chunky world minecraft:overworld;chunky shape square;chunky center 0 0;chunky radius 800;chunky quiet 15;chunky start"
grep -a -E "Preparing|Done \(|spawn|Task running" run-$1.log | cut -c1-200 | awk 'NR<14 || NR%3==0' | tail -22; grep -a -E "Task running" run-$1.log | tail -1; free -m | head -2; }
pre plain "" 600
curl -fsSL --retry 5 -o mods/dh.jar https://api.modrinth.com/maven/maven/modrinth/distanthorizons/TGgEbP9A/distanthorizons-TGgEbP9A.jar; ls -la mods/dh.jar
mkdir -p config; printf '[common.worldGenerator]\nenableDistantGeneration = false\n' > config/DistantHorizons.toml
pre dhsend "" 600
grep -a -i "distant\|horizons\|dh-" run-dhsend.log | cut -c1-220 | sort | uniq -c | sort -rn | head -40
grep -v '^\s*#' config/DistantHorizons.toml | grep -v '^\s*$' | cut -c1-160 | head -190
find world -iname "*distant*" -exec ls -la {} \;
rep "dhsend-gen-workers.txt" 1 flat 30; rep "dhsend-gen-server.txt" 2
crash
