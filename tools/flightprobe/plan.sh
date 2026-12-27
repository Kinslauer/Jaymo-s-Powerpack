rm -rf world config/chunky
T=600 X="-Dfp.min=0" fly tpl "t,0,4000,0,0,1" 8 6 "-Dfp.settle=300" | tail -8
mv world /tmp/tpl
go() { rm -rf world; cp -r /tmp/tpl world; T=500 X="-Dfp.min=0 -Dfp.ahead=$2" fly $1 "$1,2.4,1200,4000,0,1" 12 8 "-Dfp.settle=3600"; }
go off 0; go on8 8; go off2 0; go on8b 8; go on12 12
crash
rep "off-off-server.txt" 1 waits;  rep "on8-on8-server.txt" 1 waits; rep "on8-on8-server.txt" 2.5
