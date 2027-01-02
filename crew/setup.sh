#!/usr/bin/env bash
# Gets everything the crew needs into one folder (CREW_HOME, outside the repo): Java 25, Minecraft, the whole pack as friends
# install it, a server and the driver mod. Safe to run again: it only fetches what is missing or changed.
#   bash crew/setup.sh                 the newest pack (branch tester-pack-next)
#   PACK_BRANCH=tester-pack bash ...   the pack friends have now
#   OUR_JARS="a.jar b.jar" bash ...    swaps in jars built from a branch, to play a change before it merges
set -euo pipefail
REPO="$(cd "$(dirname "$0")/.." && pwd)"; HOME_DIR="${CREW_HOME:-$HOME/night}"; PACK_BRANCH="${PACK_BRANCH:-tester-pack-next}"
mkdir -p "$HOME_DIR"; cd "$HOME_DIR"
java25() { [ -n "${JAVA25:-}" ] && { echo "$JAVA25"; return; }; for j in "$HOME_DIR"/jdk/*/bin/java /root/jdk/*/bin/java "${JAVA_HOME:-/x}/bin/java" "$(command -v java || true)"; do [ -x "$j" ] && "$j" -version 2>&1 | grep -q 'version "25' && { echo "$j"; return; }; done; }
JAVA="$(java25)"
if [ -z "$JAVA" ]; then
	mkdir -p jdk; curl -fsSL "https://api.adoptium.net/v3/binary/latest/25/ga/linux/x64/jdk/hotspot/normal/eclipse" | tar xz -C jdk; JAVA="$(java25)"
fi
echo "$JAVA" > java-path; JBIN="$(dirname "$JAVA")"

git -C "$REPO" fetch -q --depth 1 origin "$PACK_BRANCH"
rm -rf pack; mkdir pack; git -C "$REPO" archive FETCH_HEAD | tar x -C pack
MC="$(sed -n 's/^minecraft = "\(.*\)"/\1/p' pack/pack.toml)"; LOADER="$(sed -n 's/^fabric = "\(.*\)"/\1/p' pack/pack.toml)"
echo "$MC $LOADER" > versions; sed -n 's/^version = "\(.*\)"/\1/p' pack/pack.toml > pack-version
[ -x v/bin/python ] || python3 -m venv v
v/bin/python -c 'import minecraft_launcher_lib' 2>/dev/null || v/bin/pip -q install minecraft-launcher-lib

pack() {
	mkdir -p game; cd game
	[ -f boot.jar ] || curl -fsSLo boot.jar https://github.com/packwiz/packwiz-installer-bootstrap/releases/download/v0.0.3/packwiz-installer-bootstrap.jar
	[ -f packwiz-installer.jar ] || curl -fsSLo packwiz-installer.jar "$(grep -oE 'https://github.com/packwiz/packwiz-installer/releases/[^"]+' "$REPO/tools/packwiz_pack.py" | head -1)"
	python3 -m http.server 8731 --bind 127.0.0.1 -d ../pack >/dev/null 2>&1 & local web=$!
	sleep 1; local ok=1
	for try in 1 2 3; do "$JAVA" -jar boot.jar -g --bootstrap-no-update --bootstrap-main-jar packwiz-installer.jar -s both http://127.0.0.1:8731/pack.toml && { ok=0; break; }; sleep 20; done
	kill $web; return $ok
}
(pack) > pack.log 2>&1 & P=$!
[ -d "mc/versions/fabric-loader-$LOADER-$MC" ] || v/bin/python -c "import minecraft_launcher_lib as m; m.fabric.install_fabric('$MC','$HOME_DIR/mc','$LOADER',java='$JAVA')"
wait $P || { tail -20 pack.log; exit 1; }

# the driver: plain javac is enough, Minecraft $MC isn't obfuscated
rm -rf driver-out driver-lib; mkdir driver-out driver-lib; unzip -qjo game/mods/fabric-api-*.jar 'META-INF/jars/*.jar' -d driver-lib
"$JBIN/javac" -proc:none -nowarn -d driver-out -cp "$(find mc/libraries driver-lib "mc/versions/$MC" -name '*.jar' | tr '\n' ':')" $(find "$REPO/crew/driver/src" -name '*.java')
cp "$REPO"/crew/driver/src/*.json driver-out/; "$JBIN/jar" cf nightcrew.jar -C driver-out .

for j in ${OUR_JARS:-}; do base="$(basename "$j")"; rm -f game/mods/"${base%%-[0-9]*}"-[0-9]*.jar; cp "$j" game/mods/; echo "playing with $base"; done
mkdir -p srv shots films; rm -rf srv/mods; mkdir srv/mods; rm -f game/mods/nightcrew.jar; cp nightcrew.jar game/mods/; cp -l game/mods/*.jar srv/mods/
[ -f srv/fabric-server-launch.jar ] || curl -fsSLo srv/fabric-server-launch.jar "https://meta.fabricmc.net/v2/versions/loader/$MC/$LOADER/1.1.0/server/jar"
echo eula=true > srv/eula.txt
[ -f srv/server.properties ] || cat > srv/server.properties <<P
online-mode=false
enable-rcon=true
rcon.password=crew
rcon.port=25575
server-port=25565
server-ip=127.0.0.1
view-distance=8
simulation-distance=6
white-list=false
enforce-secure-profile=false
spawn-protection=0
level-seed=${CREW_SEED:-20270101}
pause-when-empty-seconds=-1
max-tick-time=-1
P
[ -f game/options.txt ] || printf '%s\n' renderDistance:5 simulationDistance:5 guiScale:2 maxFps:60 pauseOnLostFocus:false skipMultiplayerWarning:true joinedFirstServer:true tutorialStep:none onboardAccessibility:false narrator:0 enableVsync:false fullscreen:false > game/options.txt
# a first launch turns low-end mode on, and that leaves out part of what the films are for (rank crests, a body's weight, half
# of most bursts): off, with the shaders off all the same and the plain textures every new player starts with
mkdir -p game/config; [ -f game/config/jaymospowers-low-end.properties ] || {
	printf '%s\n' on=false "checked-v2=fine" leaves-v1=true > game/config/jaymospowers-low-end.properties
	[ -f game/config/iris.properties ] || echo enableShaders=false > game/config/iris.properties
	touch game/config/jaymospowers-vanilla-look
}
# the idle camera flies off after half a minute without a key, in the middle of a film
mkdir -p game/config; python3 - game/config/ji-afk-cinematic.json <<'PY'
import json, os, sys
f = sys.argv[1]; now = json.load(open(f)) if os.path.exists(f) else {"configVersion": 14}
json.dump({**now, "modEnabled": False}, open(f, "w"), indent=2)
PY
echo "Ready: pack $(cat pack-version) in $HOME_DIR"
