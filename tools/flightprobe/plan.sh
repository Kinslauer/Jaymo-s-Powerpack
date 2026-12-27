gen() { rm -rf world config/chunky; cp -r /tmp/tpl world; T=$3 X="$2" fly $1 "gen,0,40000,0,0,1" 8 5 "-Dfp.commands=chunky world minecraft:overworld;chunky shape square;chunky center 4000 0;chunky radius 800;chunky quiet 15;chunky start"
grep -a -E "Task running" run-$1.log | cut -c1-170 | awk 'NR%3==0' | tail -8; }
T=600 fly tpl "gen,0,200,0,0,1" 8 5 "-Dfp.commands=time query gametime"
mv world /tmp/tpl
gen off3 "-Dfp.sheet=false" 330; du -sm world | tail -1; gen sheet1 "-Dfp.sheet=true" 330; du -sm world | tail -1
grep -a -i "order cycle\|fpsheet\|Exception" run-sheet1.log | head
crash
rm -rf world; cp -r /tmp/tpl world; T=500 X="-Dfp.min=0 -Dfp.fix=true -Dfp.marks=true -Dfp.sheet=true" fly marks "m,1.0,60,3000,0,1" 6 5 "-Dfp.settle=300" | tail -60
