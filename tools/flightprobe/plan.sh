W=fix1
T=1700 X="-Dfp.min=0.45 -Dfp.fix=true" fly fixed "fix48,2.4,600,0,0,1;fix20,1.0,500,500,0,1,go" 12 8 "-Dfp.settle=20000"
crash; logs fixed 12 0; du -sh world .cache
for l in fix48 fix20; do rep "fixed-$l-server.txt" 1.5; rep "fixed-$l-server.txt" 1 waits; rep "fixed-$l-server.txt" 1 flat 40; done
