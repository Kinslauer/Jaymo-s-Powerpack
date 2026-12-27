for f in mods/*.jar; do for d in $(unzip -Z1 "$f" 'data/*/worldgen/*' 2>/dev/null | grep json); do unzip -p "$f" "$d" 2>/dev/null | tr -d '\n' | grep -q '"minecraft:disk"' && echo "DISK $f $d $(unzip -p "$f" "$d" | tr -d ' \n\t' | cut -c1-420)"; done; done > /tmp/disks & 
wait; sort /tmp/disks | head -90
