T=500 X="-Dfp.min=0 -Dfp.fix=true -Dfp.marks=true" fly marks "m,1.0,60,3000,0,1" 6 5 "-Dfp.settle=300"
crash
for f in mods/*.jar; do unzip -p "$f" 'data/*/worldgen/*' 2>/dev/null | tr -d ' \n\t' | grep -oE '.{300}"(minecraft:)?disk".{500}' | sed "s|^|DISK $f |" | cut -c1-900; done | head -40
