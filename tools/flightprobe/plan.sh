T=1500 X="-Dfp.min=0 -Dfp.fix=true" fly v5 "v5a,2.4,600,3000,0,1;v5b,1.0,600,3000,3000,1" 5 5 "-Dfp.settle=3000"
T=1500 X="-Dfp.min=0 -Dfp.fix=true" fly v12 "v12a,2.4,600,3000,6000,1;v12b,1.0,600,3000,9000,1" 12 8 "-Dfp.settle=6000"
crash; du -sh world
for l in v5-v5a v5-v5b v12-v12a v12-v12b; do rep "$l-server.txt" 1 waits; done
rep "v12-v12a-server.txt" 1.5; rep "v5-v5a-server.txt" 1.5
