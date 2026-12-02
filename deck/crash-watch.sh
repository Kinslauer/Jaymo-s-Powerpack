#!/bin/bash
# The crash-watchdog skill's tool. Runs on the PC (Git Bash) and looks at the Deck's server over SSH.
#   crash-watch.sh watch          waits, prints what went wrong, and exits (so it wakes the agent once per problem)
#   crash-watch.sh status         one look, changes nothing
#   crash-watch.sh collect <name> copies a server:/client: report and its log here, prints the folder and signature
#   crash-watch.sh restart        starts a crashed server on the same world; refuses when that isn't safe
# Never kills a process, and never touches the world, mods or configs. What it has already reported is remembered in
# ~/.jaymos-crash-watch, so nothing is missed (or told twice) between watches.
set -u
STATE="${CW_STATE:-$HOME/.jaymos-crash-watch}"
DECK="${CW_DECK:-jaymos-deck}"
RSRV="${CW_SRV:-jaymos-server}"
CLIENT="${CW_CLIENT:-${APPDATA:-}/PrismLauncher/instances/Jaymos-Powers-Prism/.minecraft}"
INTERVAL="${CW_INTERVAL:-60}"
RESTART_GAP=7200
mkdir -p "$STATE" || exit 1
touch "$STATE/told"

# runs the script on stdin on the Deck; a hung connection can't hang the watch
remote() {
	timeout "${1:-45}" ssh -o BatchMode=yes -o ConnectTimeout=10 -o ServerAliveInterval=15 "$DECK" \
		"SRV='$RSRV' PROBE='${PROBE:-}' WINDOW='${CW_WINDOW:-1}' bash -s"
}

# the start of every remote script
common() {
	cat <<'REMOTE'
cd "$SRV" 2>/dev/null || { echo "No $SRV on this Deck."; exit 1; }
HERE=$(pwd -P)
server_pid() {
	for p in $(pgrep -f "jdk/bin/java.*fabric-server-launch"); do
		[ "$(readlink /proc/$p/cwd)" = "$HERE" ] || continue
		case "$(tr "\0" " " < /proc/$p/cmdline)" in jdk/bin/java*) echo "$p"; return;; esac
	done
}
PID=$(server_pid)
PORT=$(grep "^server-port=" server.properties | cut -d= -f2 | tr -d "\r"); PORT=${PORT:-25565}
BORN=$(stat -c %W logs/latest.log 2>/dev/null || echo 0)
LOGMT=$(stat -c %Y logs/latest.log 2>/dev/null || echo 0)
BOOT=$(awk '/^btime/{print $2}' /proc/stat)
# a report written during this log: a crash also logs "Stopping server", so that line alone isn't a clean stop
CRASHED=0
if [ "$BORN" -gt 0 ] && [ -n "$(find crash-reports . -maxdepth 1 \( -name 'crash-*.txt' -o -name 'hs_err_pid*.log' \) -newermt "@$BORN" 2>/dev/null | head -1)" ]; then CRASHED=1; fi
CLEAN=0
[ "$CRASHED" = 0 ] && grep -qE '\]: Stopping (the )?server' logs/latest.log 2>/dev/null && CLEAN=1
BUSY=0
pgrep -f 'bash .*(deploy|new-world|pbdr-run)\.sh' > /dev/null && BUSY=1
# the Deck's own watchdog (deck/watchdog.sh, a systemd timer there) restarts a crashed server by itself
WD=$(systemctl --user is-active jaymos-watchdog.timer 2>/dev/null); WD=${WD:-off}
[ "$WD" = active ] && [ -f .watchdog/gave-up ] && WD=gave-up
REMOTE
}

probe() {
	{
		common
		cat <<'REMOTE'
RCON=skip
NOW=$(date +%s)
if [ -n "$PID" ] && grep -q 'Done (' logs/latest.log 2>/dev/null; then
	# asking over RCON writes to the log, so only when the log has gone quiet (or the last ask failed)
	if [ "$PROBE" = 1 ] || [ $((NOW - LOGMT)) -ge 180 ]; then
		if timeout 25 python3 ./rcon.py list > /dev/null 2>&1; then RCON=ok; else RCON=fail; fi
	fi
fi
ls crash-reports 2>/dev/null | grep '^crash-.*\.txt$' | sed 's/^/report=server:/'
ls 2>/dev/null | grep '^hs_err_pid.*\.log$' | sed 's/^/report=server:/'
echo "pid=$PID"
echo "clean=$CLEAN"
echo "crashed=$CRASHED"
echo "busy=$BUSY"
echo "rcon=$RCON"
echo "log=$BORN"
echo "rebooted=$([ "$BOOT" -gt "$LOGMT" ] && echo 1 || echo 0)"
echo "watchdog=$WD"
echo "end=1"
REMOTE
	} | remote
}

field() { printf '%s\n' "$OUT" | sed -n "s/^$1=//p" | head -1; }
told() { grep -qxF -- "$1" "$STATE/told"; }
tell() {
	told "$1" && return 0
	echo "$1" >> "$STATE/told"
	echo "EVENT $2"
	HIT=1
}
client_reports() {
	ls "$CLIENT/crash-reports" 2>/dev/null | grep '^crash-.*\.txt$' | sed 's/^/client:/'
	ls "$CLIENT" 2>/dev/null | grep '^hs_err_pid.*\.log$' | sed 's/^/client:/'
}
look() { OUT=$(probe 2>/dev/null | tr -d '\r'); [ "$(field end)" = 1 ]; }

watch() {
	# one watch at a time; a watch that was killed leaves its pid, which is taken over
	if [ -f "$STATE/watch.pid" ] && kill -0 "$(cat "$STATE/watch.pid")" 2>/dev/null; then
		echo "Another watch is already running (pid $(cat "$STATE/watch.pid"))."
		return 3
	fi
	echo $$ > "$STATE/watch.pid"
	trap 'rm -f "$STATE/watch.pid"' EXIT
	trap 'exit 130' INT TERM
	local lost=0 down=0 fails=0 pid r
	HIT=0
	PROBE=0
	while :; do
		date +%s > "$STATE/last-look"
		# what is already there the first time is history
		if [ ! -f "$STATE/client-base" ]; then
			client_reports >> "$STATE/told"
			touch "$STATE/client-base"
		fi
		for r in $(client_reports); do tell "$r" "CRASH $r"; done
		if look; then
			if [ -f "$STATE/unreachable" ]; then
				rm -f "$STATE/unreachable"
				echo "EVENT BACK the Deck can be reached again"
				HIT=1
			fi
			lost=0
			if [ ! -f "$STATE/server-base" ]; then
				printf '%s\n' "$OUT" | sed -n 's/^report=//p' >> "$STATE/told"
				touch "$STATE/server-base"
			fi
			for r in $(printf '%s\n' "$OUT" | sed -n 's/^report=//p'); do tell "$r" "CRASH $r"; done
			pid=$(field pid)
			if [ -z "$pid" ] && [ "$(field clean)$(field crashed)$(field busy)" = 000 ]; then
				# twice in a row, so a restart in between isn't taken for a death
				down=$((down + 1))
				[ $down -ge 2 ] && tell "down:$(field log)" "DOWN the server is gone with no clean stop and no crash report (rebooted=$(field rebooted))"
			else
				down=0
			fi
			if [ "$(field rcon)" = fail ]; then
				fails=$((fails + 1))
				PROBE=1
				[ $fails -ge 3 ] && tell "frozen:$(field log):$pid" "FROZEN the server runs (pid $pid) but doesn't answer"
			else
				fails=0
				PROBE=0
			fi
		else
			lost=$((lost + 1))
			down=0
			fails=0
			if [ $lost -ge 5 ] && [ ! -f "$STATE/unreachable" ]; then
				touch "$STATE/unreachable"
				echo "EVENT UNREACHABLE the Deck hasn't answered over SSH for $lost looks"
				HIT=1
			fi
		fi
		[ $HIT = 1 ] && return 0
		if [ -n "${CW_LOOKS:-}" ]; then
			CW_LOOKS=$((CW_LOOKS - 1))
			[ "$CW_LOOKS" -le 0 ] && { echo "quiet"; return 0; }
		fi
		sleep "$INTERVAL"
	done
}

# same bug, same signature: the exceptions and our first frame, or (no frame of ours) the top frames, without the
# numbers, lambda addresses and mixin names that change from run to run
signature() {
	local s
	s=$(tr -d '\r' < "$1" | awk '/^Description:/{on=1} /^A detailed walkthrough/{exit} on' \
		| sed -E -e 's/0x[0-9a-f]+//g' -e 's/\([^)]*\)$//' -e 's/\.m[0-9a-z]+\$/.m$/' -e 's/\$[a-z]{3}[0-9]{3}\$/$/g' -e 's/[0-9]+//g')
	{
		printf '%s\n' "$s" | grep -E '^(Description|[A-Za-z][A-Za-z.]*(Error|Exception)|Caused by)'
		printf '%s\n' "$s" | grep -m1 -E '^[[:space:]]*at .*com\.jaymos' \
			|| printf '%s\n' "$s" | grep -E '^[[:space:]]*at ' | head -40
	} | sha1sum | cut -c1-10
}

collect() {
	local where name d sub s
	case "$1" in server:*|client:*) ;; *) echo "usage: collect server:<file> or client:<file>"; return 2;; esac
	where=${1%%:*}
	name=${1#*:}
	case "$name" in *[!A-Za-z0-9._-]*|'') echo "Bad report name."; return 2;; esac
	d="$STATE/reports/$where-$name"
	mkdir -p "$d"
	sub=crash-reports
	case "$name" in hs_err*) sub=.;; esac
	if [ "$where" = client ]; then
		cp "$CLIENT/$sub/$name" "$d/report.txt" || return 1
		cp "$CLIENT/logs/latest.log" "$d/latest.log" 2>/dev/null
		ls "$CLIENT/mods" > "$d/mods.txt" 2>/dev/null
	else
		echo "cat '$RSRV/$sub/$name'" | remote > "$d/report.txt"
		[ -s "$d/report.txt" ] || { echo "Couldn't copy $name."; return 1; }
		# the log being written when the report was: latest.log, or the one rotated away since
		{
			echo "NAME='$sub/$name'"
			cat <<'REMOTE'
cd "$SRV" || exit 1
T=$(stat -c %Y "$NAME")
BEST=
for l in $(ls -tr logs/latest.log logs/20*.log.gz); do
	if [ "$(stat -c %Y "$l")" -ge "$T" ]; then BEST=$l; break; fi
done
# logs get cleared: a log that starts after the report is a later run's
S=$(zcat -f "$BEST" 2>/dev/null | head -1 | grep -oE '^[[0-9:]{8}' | tr -d '[')
if [ -n "$S" ]; then
	E=$(stat -c %Y "$BEST")
	B=$(date -d "$(date -d "@$T" +%F) $S" +%s)
	[ "$(date -d "@$T" +%F)" = "$(date -d "@$E" +%F)" ] && [ "$B" -gt $((T + 5)) ] && BEST=
fi
case "$BEST" in
	*.gz) zcat "$BEST";;
	"") echo "(the log of this run is gone)";;
	*) cat "$BEST";;
esac | tail -n 4000
REMOTE
		} | remote 90 > "$d/latest.log"
		echo "ls '$RSRV/mods'" | remote > "$d/mods.txt"
	fi
	s=$(signature "$d/report.txt")
	echo "folder=$d"
	echo "signature=$s"
	grep -F "$s" "$STATE/ledger.tsv" 2>/dev/null | sed 's/^/known=/'
	echo "jars now: $(grep -i '^jaymo' "$d/mods.txt" | tr -d '\r' | tr '\n' ' ')"
}

restart() {
	local now last rc
	now=$(date +%s)
	last=$(cat "$STATE/last-restart" 2>/dev/null || echo 0)
	if [ $((now - last)) -lt $RESTART_GAP ]; then
		echo "REFUSED: the watchdog already restarted it $(((now - last) / 60)) minutes ago. Crashing again needs Andy."
		return 4
	fi
	echo "$now" > "$STATE/last-restart"
	{
		common
		cat <<'REMOTE'
refuse() { echo "REFUSED: $*"; exit 4; }
[ "$WD" = active ] && refuse "the Deck's own watchdog restarts it within 2 minutes; its notes are in ~/jaymos-server/watchdog.log."
[ "$BUSY" = 0 ] || refuse "a deploy is running."
[ -z "$PID" ] || refuse "the server's process is still there (pid $PID)."
ss -ltn | grep -q ":$PORT " && refuse "something still has port $PORT."
[ "$CLEAN" = 0 ] || refuse "it was stopped on purpose, it didn't crash."
[ "$BOOT" -le "$LOGMT" ] || refuse "the Deck was restarted since; Andy decides."
[ -d mods ] || refuse "there is no mods folder."
LEVEL=$(grep '^level-name=' server.properties | cut -d= -f2 | tr -d '\r')
[ -f "${LEVEL:-world}/level.dat" ] || refuse "the world has no level.dat; starting would make a new world."
[ "$(df -Pk . | awk 'NR==2{print $4}')" -gt 2097152 ] || refuse "under 2 GB free on the Deck."
for i in $(seq 1 20); do flock -n .start.lock true && break; sleep 5; done
flock -n .start.lock true || refuse "start.sh is still holding its lock."
[ -z "$(server_pid)" ] || refuse "it was started meanwhile."
START=$(date +%s)
if [ "$WINDOW" = 1 ] && systemctl --user show-environment | grep -qE '^(WAYLAND_DISPLAY|DISPLAY)='; then
	systemd-run --user --collect --quiet bash -c 'cd ~/jaymos-server && exec konsole --workdir ~/jaymos-server -e ./start.sh'
	echo "Starting in a Konsole window on the Deck..."
else
	# a plain background process would be killed when this SSH connection closes (KillUserProcesses on the Deck)
	systemd-run --user --collect --quiet --working-directory="$HERE" bash -c './start.sh > server-console.log 2>&1 < /dev/null' || { echo "Couldn't start it."; exit 5; }
	echo "No desktop session: starting in the background..."
fi
for i in $(seq 1 180); do
	sleep 5
	if [ "$(stat -c %W logs/latest.log 2>/dev/null || echo 0)" -ge "$START" ] && grep -q 'Done (' logs/latest.log; then
		echo "UP"
		exit 0
	fi
	[ -n "$(find crash-reports -newermt "@$START" -type f | head -1)" ] && { echo "CRASHED again while starting."; exit 5; }
	[ "$i" -gt 12 ] && [ -z "$(server_pid)" ] && { echo "The process ended while starting; see logs/latest.log."; exit 5; }
done
echo "Not up after 15 minutes."
exit 5
REMOTE
	} | remote 1200
	rc=$?
	# a refusal started nothing, so it doesn't use up the one restart
	[ $rc = 4 ] && echo "$last" > "$STATE/last-restart"
	return $rc
}

case "${1:-}" in
	watch) watch;;
	status)
		if look; then
			printf '%s\n' "$OUT" | grep -v '^report='
			echo "reports=$(printf '%s\n' "$OUT" | grep -c '^report=')"
		else
			echo "The Deck can't be reached."
		fi
		[ -f "$STATE/last-look" ] && echo "last look by a watch: $(date -d "@$(cat "$STATE/last-look")")"
		[ -f "$STATE/watch.pid" ] && kill -0 "$(cat "$STATE/watch.pid")" 2>/dev/null && echo "a watch is running"
		true;;
	collect) collect "${2:-}";;
	restart) restart;;
	*) sed -n '2,8s/^# //p' "$0"; exit 2;;
esac
