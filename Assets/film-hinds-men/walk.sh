#!/bin/bash
# walk.sh NAME BAITZ CAMZ STARTZ [SPEED] [DY] : films one walking test, then says who came up, who passed the lens, on which side and when
cd /home/deck/farwatch-film/rig/hind; F=/home/deck/farwatch-film/game/film; N=$1; CZ=$3
[ -e $F/$N.mp4 ] && { echo "$N is there already"; exit 1; }
L=$(wc -l < $F/out.log); { python3 mkwalk.py "$@"; echo; echo "echo end-$N"; } > $F/in/60-$N.tmp; mv $F/in/60-$N.tmp $F/in/60-$N.txt
for i in $(seq 1 200); do tail -n +$((L+1)) $F/out.log | grep -q "end-$N" && break; sleep .5; done; sleep .7
tail -n +$((L+1)) $F/out.log | grep -vE "rate to|Set the time|Teleported" | cut -c1-200 | head -${LINES_MAX:-22}
python3 - $F/$N-walk.csv $CZ <<'P'
import csv,sys
R=list(csv.DictReader(open(sys.argv[1]))); cz=-2231.5+float(sys.argv[2]); M={}
for r in R: M.setdefault(r['tag'],[]).append(r)
for t,q in sorted(M.items()):
    if t=='bait': print('bait hp',q[0]['hp'],'->',q[-1]['hp'],'z%.1f'%(float(q[0]['z'])+2231.5)); continue
    f=lambda r:(float(r['x'])+1531.5,float(r['y'])-72,float(r['z'])+2231.5)
    dry=next((int(r['t'])/20 for r in q if r['water']=='false'),None); gate=next((r for r in q if float(r['z'])>=-2231.5-12),None); by=next((r for r in q if float(r['z'])>=cz),None)
    hunt=next((int(r['t'])/20 for r in q if r['target']=='bait'),None); a,b=f(q[0]),f(q[-1])
    pace=''
    if by: 
        d=[r for r in q if r['water']=='false' and int(r['t'])<=int(by['t'])]
        if len(d)>2: pace='%.2f b/s ashore'%((f(d[-1])[2]-f(d[0])[2])/((int(d[-1]['t'])-int(d[0]['t']))/20 or 1))
    print(t,'start x%.1f y%.1f z%.1f'%a,'| hunts at',hunt,'| out of water at',dry,'| gate at',gate and int(gate['t'])/20,gate and 'x%.1f'%f(gate)[0],'| lens at',by and int(by['t'])/20,by and 'x%.1f'%f(by)[0],pace,'| end x%.1f y%.1f z%.1f'%b,q[-1]['target'])
P
[ -s $F/$N.mp4 ] || { echo "NO PICTURE"; exit 1; }
D=$(ffprobe -v error -show_entries format=duration -of csv=p=0 $F/$N.mp4); ffmpeg -y -loglevel error -i $F/$N.mp4 -vf "fps=$(python3 -c "print(16/$D)"),scale=480:-1,tile=4x4" -frames:v 1 -q:v 3 $F/$N.jpg </dev/null; echo "$N $D s raw"
