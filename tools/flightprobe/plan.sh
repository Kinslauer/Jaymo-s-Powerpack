W=newland2
T=3000 fly new "new20,1.0,700,0,0,1;new48,2.4,400,700,0,1,go" 12 8 "-Dfp.settle=30000"
crash; logs new 20 90
du -sh world
for l in new20 new48; do rep "new-$l-server.txt" 1.5; rep "new-$l-server.txt" 1 flat 60; done
rep "new-new20-workers.txt" 2 flat 60
for k in 0 1 2; do rep "new-new20-tick$k-*" 5; rep "new-new48-tick$k-*" 5; done
