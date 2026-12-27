R=corridor2
cp -r world /tmp/tpl
go() { rm -rf world; cp -r /tmp/tpl world; T=700 X="-Dfp.min=0 -Dfp.fix=true -Dfp.post=true" fly $1 "$2" $3 $4 "-Dfp.settle=2400"; }
go s8 "s8f,2.4,550,-160,0,1;s8b,1.0,600,1100,0,-1" 12 8
crash
for l in s8-s8f s8-s8b; do rep "$l-server.txt" 1 waits; rep "$l-server.txt" 0.4 sub onEndTick; rep "$l-server.txt" 0.3 sub '$onEndLevelTick'; rep "$l-server.txt" 0.3 sub 'LeavesBlock.tick'; rep "$l-server.txt" 0.4 sub 'postProcessGeneration'; rep "$l-server.txt" 1.5; done
