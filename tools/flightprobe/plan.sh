D=c2me.base.config.override.vanillaWorldGenOptimizations.useDensityFunctionCompiler
gen() { rm -rf world; cp -r /tmp/tpl world; T=700 X="$2" fly $1 "gen,0,4000,0,0,1" 8 5 "-Dfp.commands=chunky world minecraft:overworld;chunky shape square;chunky center 4000 0;chunky radius 800;chunky quiet 15;chunky start"
grep -a -E "Task running|Density|dfc|DFC|OpenCL|Parallelism" run-$1.log | cut -c1-260 | awk 'NR<14 || NR%3==0' | tail -24; grep -a -E "Task running" run-$1.log | tail -1 | cut -c1-260; }
T=600 fly tpl "gen,0,200,0,0,1" 8 5 "-Dfp.commands=time query gametime"
tail -3 run-tpl.log | cut -c1-200; mv world /tmp/tpl; du -sh /tmp/tpl
gen off1 "-D$D=false"; gen on1 "-D$D=true"; gen off2 "-D$D=false"; gen on2 "-D$D=true"
crash; grep -a -i -E "ERROR|exception" run-on1.log | sort | uniq -c | sort -rn | head -12 | cut -c1-200
rep "on1-gen-workers.txt" 1 flat 45; rep "off1-gen-workers.txt" 1 flat 45
ls fp | head -40
