#!/usr/bin/env bash
# One shot of The Hind's Men.   bash take-hind.sh SHOT TAKE      e.g.  bash take-hind.sh L05 1
# NEVER RUN IN THE GAME. Checked only against a stand-in folder.
# Copy this file, place.py and shots/ into  farwatch-film/rig/hind/  first. It doesn't touch anybody else's files.
set -eu
SHOT=${1:?which shot, e.g. L05}; TAKE=${2:?take number}
HERE=$(cd "$(dirname "$0")" && pwd)
FILM=${FILM:-$HERE/../../game/film}            # the rig's own folder
PLACED=${PLACED:-$HERE/placed}                 # made by place.py
SRC=$PLACED/$SHOT.txt; NAME=hind-$SHOT-t$TAKE
[ -f "$SRC" ] || { echo "no $SRC: run place.py first"; exit 1; }
[ -d "$FILM/in" ] || { echo "no $FILM/in: is the film game up?"; exit 1; }
[ -e "$FILM/$NAME.mp4" ] && { echo "$NAME.mp4 is there already: pick another take number"; exit 1; }
# the driver is optional; leave its line out when it isn't compiled
ORD=$HERE/../orders/FightHind.java
if [ -f "$ORD" ]; then DROP='^$'; else DROP='^java FightHind'; fi
MARK=$(wc -l < "$FILM/out.log" 2>/dev/null || echo 0)
sed "s/@TAKE@/$NAME/" "$SRC" | grep -v "$DROP" > "$FILM/in/60-$NAME.tmp"
mv "$FILM/in/60-$NAME.tmp" "$FILM/in/60-$NAME.txt"     # the rig reads half-written files, so move it in whole
# how long the orders take: prep at 20 ticks a second, filming at 10
SECS=$(awk '/^rec /{r=1} /^stop/{r=0} /^wait /{s+=$2/(r?10:20)} END{print int(s)+12}' "$SRC")
echo "$NAME: about $SECS seconds"; sleep "${WAIT:-$SECS}"
tail -n +"$((MARK+1))" "$FILM/out.log" > "$FILM/$NAME.log" 2>/dev/null || true
if [ -s "$FILM/$NAME.mp4" ]; then
  ffmpeg -y -loglevel error -i "$FILM/$NAME.mp4" -vf "setpts=PTS/2,fps=6,scale=320:-1,tile=6x8" -frames:v 1 "$FILM/$NAME.jpg" </dev/null
  echo "look at $NAME.jpg and $NAME.log before the next take"
else echo "no picture came: read $NAME.log"; exit 1; fi
