D=c2me.base.config.override.vanillaWorldGenOptimizations.useDensityFunctionCompiler
gen() { rm -rf world config/chunky; cp -r /tmp/tpl world; T=330 X="$2" fly $1 "gen,0,40000,0,0,1" 8 5 "-Dfp.commands=chunky world minecraft:overworld;chunky shape square;chunky center 4000 0;chunky radius 800;chunky quiet 15;chunky start"
grep -a -E "Task running" run-$1.log | cut -c1-170 | awk 'NR%3==0' | tail -8; }
T=600 fly tpl "gen,0,200,0,0,1" 8 5 "-Dfp.commands=time query gametime"
mv world /tmp/tpl
gen off1 "-D$D=false"; gen on1 "-D$D=true"; gen off2 "-D$D=false"; gen on2 "-D$D=true"
crash; grep -a -i "density\|dfc" run-on1.log | cut -c1-200 | head
mkdir -p /tmp/disk; for f in mods/*.jar; do for d in $(unzip -Z1 "$f" 'data/*/worldgen/*' 2>/dev/null | grep json); do unzip -p "$f" "$d" 2>/dev/null | tr -d '\n' | grep -q '"minecraft:disk"' && echo "$f $d $(unzip -p "$f" "$d" | tr -d ' \n\t' | cut -c1-420)"; done; done | sort | head -80
