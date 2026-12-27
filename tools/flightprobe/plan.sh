R=corridor2
cp -r world /tmp/tpl
go() { rm -rf world; cp -r /tmp/tpl world; T=420 X="-Dfp.min=0 $5" fly $1 "$2" $3 $4 "-Dfp.settle=2400"; }
go still "a,0,2400,600,-160,0" 8 6 "-Dx=1"
go far "a,0,4000,600,-160,0" 8 6 "-Dfp.far=true"
crash
grep -a "far land\|FarLand" run-far.log | head -5
rep "still-a-server.txt" 1 sub onEndTick; rep "far-a-server.txt" 1 sub onEndTick
