#!/bin/bash
# sheet.sh IN FROM SECONDS EVERY COLS WIDTH OUT [CROP]: a sheet of every EVERYth picture of a 30 fps cut, each with its time and picture number in the cut
IN=$1; A=$2; D=$3; N=$4; C=$5; W=$6; O=$7; CR=${8:+crop=$8,}
S=$(python3 -c "print(round($A*30))"); E=$(python3 -c "print(round(($A+$D)*30)-1)"); R=$(python3 -c "import math;print(math.ceil(round($D*30)/$N/$C))"); F=$(fc-match -f "%{file}" monospace)
nice -n 19 ionice -c 3 ffmpeg -y -loglevel error -threads 2 -ss $(python3 -c "print(max(0,$A-2))") -copyts -i "$IN" -vf "select=between(t\,$S/30-0.001\,$E/30+0.001)*not(mod(round(t*30)-$S\,$N)),${CR}scale=$W:-2,drawtext=fontfile=$F:text=%{pts}:fontsize=18:x=4:y=4:fontcolor=white:box=1:boxcolor=black@0.6,tile=${C}x$R" -frames:v 1 -fps_mode passthrough -q:v 3 "$O" </dev/null
