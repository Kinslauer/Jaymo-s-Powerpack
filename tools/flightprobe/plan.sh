W=corridor1
T=3300 fly pre "pre,0,60000,0,0,1" 12 8 "-Dfp.commands=chunky world minecraft:overworld;chunky shape rectangle;chunky center 560 0;chunky radius 800 224;chunky pattern region;chunky quiet 30;chunky start"
crash; logs pre 30 60
du -sh world
rep "pre-pre-workers.txt" 1.5 flat 130; rep "pre-pre-server.txt" 2
