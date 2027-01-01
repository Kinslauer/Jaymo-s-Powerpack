#!/usr/bin/env bash
# Starts or stops the crew's own server and game window:  bash crew/play.sh start | stop
# On a machine with a screen and a graphics card (the Deck, a PC) the real ones are used; elsewhere a pretend screen and
# software drawing, which shows what things look like but not how smoothly they run.
set -uo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"; H="${CREW_HOME:-$HOME/night}"; cd "$H"; unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
JAVA="$(cat java-path)"; read -r MC LOADER < versions; PORT="${CREW_PORT:-8791}"; NAME="${CREW_NAME:-Crew1}"
stop() {
	for f in game.pid srv.pid; do [ -f $f ] && kill "$(cat $f)" 2>/dev/null; done
	# (the server saves the world first, and a busy one gets to that late: a copy taken before it's done is a broken world)
	if [ -f srv.pid ]; then
		for _ in $(seq 600); do kill -0 "$(cat srv.pid)" 2>/dev/null || break; sleep 1; done
		if kill -0 "$(cat srv.pid)" 2>/dev/null; then echo "The server is still saving after ten minutes."; rm -f game.pid; return 1; fi
	fi
	rm -f game.pid srv.pid
}
case "${1:-start}" in
stop) stop ;;
start)
	if (exec 3<>/dev/tcp/127.0.0.1/25565) 2>/dev/null; then echo "Something already runs on port 25565 (the live server?). Not starting."; exit 1; fi
	# the live server's own memory and flags (deck/start.sh), so what is slow here is the pack and not a starved server
	FLAGS="$(sed -n 's/^\$INHIBIT jdk\/bin\/java \(.*\) -jar .*/\1/p' "$HERE/../deck/start.sh" | sed 's/-Xms6G/-Xms2G/')"
	(cd srv; exec setsid "$JAVA" $FLAGS ${SERVER_MB:+-Xmx${SERVER_MB}M} -Djaymoskingdoms.devCommands=true -jar fabric-server-launch.jar nogui > console.log 2>&1 < /dev/null) & echo $! > srv.pid
	if [ -z "${DISPLAY:-}" ]; then
		export DISPLAY=:91 SDL_VIDEO_FORCE_EGL=1 LIBGL_ALWAYS_SOFTWARE=1
		pgrep -f 'Xvfb :91 ' >/dev/null || (setsid Xvfb :91 -screen 0 1280x720x24 >/dev/null 2>&1 &)
		export XDG_RUNTIME_DIR="$H/xdg"; mkdir -p "$XDG_RUNTIME_DIR"; chmod 700 "$XDG_RUNTIME_DIR"
	fi
	export MESA_SHADER_CACHE_DIR="$H/shaders" ALSOFT_DRIVERS="${ALSOFT_DRIVERS:-null}"
	(exec setsid v/bin/python "$HERE/launch.py" "$H" "$NAME" "$PORT" "$JAVA" "fabric-loader-$LOADER-$MC" "${GAME_MB:-3500}" > game/console.log 2>&1 < /dev/null) & echo $! > game.pid
	echo "started" ;;
esac
