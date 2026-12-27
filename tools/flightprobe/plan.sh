rm -rf world config/chunky
T=1100 X="-Dfp.min=0 -Dfp.post=true" fly fin "n48,2.4,900,3000,0,1;n20,1.0,600,3000,1500,1" 12 8 "-Dfp.settle=1500"
crash
for l in fin-n48 fin-n20; do rep "$l-server.txt" 1 waits; rep "$l-server.txt" 2.5; done
