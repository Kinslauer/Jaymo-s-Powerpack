R=corridor2
[ -d world/dimensions ] || [ -d world/region ] || { echo "no saved world"; ls world; exit 1; }
du -sh world; cp -r world /tmp/tpl
go() { rm -rf world; cp -r /tmp/tpl world; T=700 X="-Dfp.min=0 -Dfp.fix=true" fly $1 "$2" $3 $4 "-Dfp.settle=2400"; }
go s8 "s8f,2.4,550,-160,0,1;s8b,1.0,600,1100,0,-1" 12 8
go s4 "s4f,2.4,550,-160,0,1" 12 4
crash
for l in s8-s8f s8-s8b s4-s4f; do rep "$l-server.txt" 1 waits; rep "$l-server.txt" 1.2; rep "$l-server.txt" 1 flat 45; done
rep "s8-s8f-workers.txt" 1 flat 45
