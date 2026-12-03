#!/bin/bash
# Keeps the Jaymo's Powers server on the Steam Deck running, with the PC off. Runs ON THE DECK, once a minute, from the
# systemd user timer jaymos-watchdog.timer. When the server's process is gone after a crash (or it was killed), it
# starts it again the way "Start Deck Server" does: ./start.sh in a Konsole window on the Deck's desktop, or in the
# background when there's no desktop. Every restart, and what killed the server, goes to ~/jaymos-server/watchdog.log.
#   bash ~/jaymos-server/watchdog.sh status    what it sees, and the end of watchdog.log
#   bash ~/jaymos-server/watchdog.sh off       stop watching (until "on"; survives a reboot)
#   bash ~/jaymos-server/watchdog.sh on        watch again
#   bash ~/jaymos-server/watchdog.sh reset     after it gave up on a crash loop: forget the restarts, try again
#   bash ~/jaymos-server/watchdog.sh hold      stand aside while you stop, swap mods or move the world by hand
#   bash ~/jaymos-server/watchdog.sh release   end the hold (it also ends by itself after 2 hours)
#   bash deck/watchdog.sh install              copy it into ~/jaymos-server and turn the timer on (run on the Deck)
#   bash ~/jaymos-server/watchdog.sh check     one look, starting the server if it died (what the timer runs)
# It leaves the server alone when it was stopped with "stop" (typed in its window, or over RCON as deploys do), while a
# deploy, pbdr or hold runs, after the Deck itself restarted, when the world has no level.dat, and once it has
# restarted it 3 times in 2 hours (a crash loop): then it waits until someone starts the server by hand. A server that
# ended any other way (a crash, killed, its window closed, its desktop session ended) it starts again. It never kills
# anything and never touches the world, mods or configs.
# Settings (WD_MAX, WD_WINDOW, WD_GRACE, WD_AFTER_REBOOT, WD_KONSOLE below) can go in ~/jaymos-server/watchdog.conf
# as NAME=value lines (whole numbers).
set -u
SRV="${WD_SRV:-$HOME/jaymos-server}"
[ -f "$SRV/watchdog.conf" ] && . "$SRV/watchdog.conf"
MAX="${WD_MAX:-3}"                     # restarts allowed in WINDOW seconds; one more crash and it gives up
WINDOW="${WD_WINDOW:-7200}"
GRACE="${WD_GRACE:-90}"                # seconds the process must be gone first: a dying server is still writing
AFTER_REBOOT="${WD_AFTER_REBOOT:-0}"   # 1: also start it when the Deck restarted under a running server
KONSOLE="${WD_KONSOLE:-1}"             # 0: always start it in the background, never in a window
HOLD_FOR=7200                          # a hold nobody released ends after this many seconds
# a setting that isn't a whole number (2h, a Windows line ending) would switch the restart cap off: use the default
num() { local v; v=$(printf '%s' "$1" | tr -d '\r '); case "$v" in ''|*[!0-9]*) echo "$2";; *) echo "$v";; esac; }
MAX=$(num "$MAX" 3); WINDOW=$(num "$WINDOW" 7200); GRACE=$(num "$GRACE" 90)
AFTER_REBOOT=$(num "$AFTER_REBOOT" 0); KONSOLE=$(num "$KONSOLE" 1)
UNIT=jaymos-watchdog
ST="$SRV/.watchdog"
LOG="$SRV/watchdog.log"

say() { echo "$(date '+%Y-%m-%d %H:%M:%S') $*" >> "$LOG"; echo "$*"; }
# a state worth one line in the log, not one a minute
once() {
	local k="$1"; shift
	[ "$(cat "$ST/noted" 2>/dev/null)" = "$k" ] && return 0
	echo "$k" > "$ST/noted"
	say "$*"
}

server_pid() {
	local p
	for p in $(pgrep -f "jdk/bin/java.*fabric-server-launch"); do
		[ "$(readlink "/proc/$p/cwd")" = "$HERE" ] || continue
		case "$(tr "\0" " " < "/proc/$p/cmdline")" in jdk/bin/java*) echo "$p"; return;; esac
	done
}
held() { [ -f "$ST/hold" ] && [ $(($(date +%s) - $(stat -c %Y "$ST/hold"))) -lt "$HOLD_FOR" ]; }
busy() { held || pgrep -f 'bash .*(deploy|new-world|pbdr-run)\.sh' > /dev/null; }
recent_restarts() { awk -v t=$(($(date +%s) - WINDOW)) '$1 > t' "$ST/restarts" 2>/dev/null | wc -l; }

# A crash report's gist: what it says, and the first frame of ours (else the first of some other mod).
report_gist() {
	local f="$1" desc ex frames frame
	desc=$(tr -d '\r' < "$f" | sed -n 's/^Description: //p' | head -1)
	ex=$(tr -d '\r' < "$f" | awk '/^Description:/{d=1; next} d && NF {print; exit}' | cut -c1-200)
	frames=$(tr -d '\r' < "$f" | awk '/^A detailed walkthrough/{exit} /^[[:space:]]+at /' \
		| sed -E 's#^[[:space:]]+at ((knot|app|[A-Za-z0-9._-]+@[^/ ]+)/+)?##')
	frame=$(printf '%s\n' "$frames" | grep -m1 '^com\.jaymos')
	[ -n "$frame" ] || frame=$(printf '%s\n' "$frames" \
		| grep -m1 -vE '^(java\.|jdk\.|sun\.|net\.minecraft\.|com\.mojang\.|net\.fabricmc\.|org\.spongepowered\.|com\.llamalad7\.|it\.unimi\.|com\.google\.|io\.netty\.)')
	echo "crash-reports/${f##*/}: ${desc:-?}: ${ex:-?}${frame:+, at $frame}"
}

# What ended the run whose log was born at $1.
cause() {
	local born="$1" r k
	r=$(find crash-reports . -maxdepth 1 -type f \( -name 'crash-*.txt' -o -name 'hs_err_pid*.log' \) -newermt "@$born" \
		-printf '%T@ %p\n' 2>/dev/null | sort -n | tail -1 | cut -d' ' -f2-)
	case "$r" in
		'') ;;
		*hs_err*)
			echo "the JVM itself crashed, ${r#./}: $(tr -d '\r' < "$r" | grep -m1 -E '^#[[:space:]]+(SIG|EXCEPTION_|Internal Error|Out of Memory|There is insufficient)' | sed -E 's/^#[[:space:]]+//' | cut -c1-160)"
			return;;
		*) report_gist "$r"; return;;
	esac
	# the server's own pid, written down while it ran: another java (a build, a game) may have been killed too
	local p
	p=$(cat "$ST/pid" 2>/dev/null)
	if [ -n "$p" ]; then
		k=$(journalctl -k --since "@$born" --no-pager 2>/dev/null | grep -E "(Killed process|pid=)$p[^0-9]" | tail -1 | cut -c1-200)
		if [ -n "$k" ]; then
			echo "killed by Linux for lack of memory: $k"
			return
		fi
	fi
	if grep -qE '\]: Stopping server' logs/latest.log 2>/dev/null; then
		echo "it shut down on a signal, with no crash report (its window closed, its desktop session ended, or it was killed)"
		return
	fi
	echo "no crash report (killed, or the JVM ended); the log's last line: $(grep -v '^[[:space:]]*$' logs/latest.log 2>/dev/null | tail -1 | cut -c1-200)"
}

# Starts it as Start Deck Server does, in its own systemd unit so it outlives this check. Prints where it went.
start_server() {
	local i
	if [ "$KONSOLE" = 1 ] && command -v konsole > /dev/null \
		&& systemctl --user show-environment 2>/dev/null | grep -qE '^(WAYLAND_DISPLAY|DISPLAY)=' \
		&& systemd-run --user --collect --quiet --working-directory="$SRV" bash -c 'exec konsole --workdir "$PWD" -e ./start.sh'; then
		# start.sh takes its lock as soon as it runs; no lock after 45 s means the window never opened
		for i in $(seq 1 45); do
			sleep 1
			if ! flock -n .start.lock true || [ -n "$(server_pid)" ]; then
				echo "in a Konsole window on the Deck"
				return 0
			fi
		done
	fi
	systemd-run --user --collect --quiet --working-directory="$SRV" bash -c './start.sh > server-console.log 2>&1 < /dev/null' \
		|| return 1
	echo "in the background (console in server-console.log)"
}

check() {
	mkdir -p "$ST"
	cd "$SRV" || { echo "No $SRV on this Deck."; exit 1; }
	HERE=$(pwd -P)
	local now pid born logmt boot since clean crashed recent why where
	now=$(date +%s)
	pid=$(server_pid)
	if [ -n "$pid" ]; then
		rm -f "$ST/down-since" "$ST/noted"
		echo "$pid" > "$ST/pid"
		# it starts nothing after giving up, so a server running now was started by hand: a fresh start for the cap too
		if [ -f "$ST/gave-up" ]; then
			rm -f "$ST/gave-up" "$ST/restarts"
			say "The server was started again by hand: watching for crashes again."
		fi
		return 0
	fi
	[ -f "$ST/down-since" ] || echo "$now" > "$ST/down-since"
	since=$(cat "$ST/down-since")

	born=$(stat -c %W logs/latest.log 2>/dev/null || echo 0)
	logmt=$(stat -c %Y logs/latest.log 2>/dev/null || echo 0)
	boot=$(awk '/^btime/{print $2}' /proc/stat)
	# a stop on purpose is the stop command's own line: "Stopping the server" (typed in its window) or
	# "[Rcon: Stopping the server]" (deploys). A crash or a signal (window closed, session ended) only logs
	# "Stopping server". A crash report from this run outweighs either.
	crashed=0
	[ "$born" -gt 0 ] && [ -n "$(find crash-reports . -maxdepth 1 -type f \( -name 'crash-*.txt' -o -name 'hs_err_pid*.log' \) -newermt "@$born" 2>/dev/null | head -1)" ] && crashed=1
	clean=0
	[ "$crashed" = 0 ] && grep -qE 'Stopping the server' logs/latest.log 2>/dev/null && clean=1

	if busy; then
		once "busy:$born" "The server is down while a deploy, pbdr or hold runs: leaving it to that."
		return 0
	fi
	if [ "$clean" = 1 ]; then
		once "clean:$born" "The server was stopped with stop: not starting it (Start Deck Server starts it)."
		return 0
	fi
	if [ ! -f logs/latest.log ]; then
		once "nolog" "The server has never run here: not starting it."
		return 0
	fi
	if [ "$boot" -gt "$logmt" ] && [ "$AFTER_REBOOT" != 1 ]; then
		once "boot:$boot" "The Deck restarted while the server ran: not starting it (Start Deck Server starts it; WD_AFTER_REBOOT=1 in watchdog.conf would)."
		return 0
	fi
	[ -f "$ST/gave-up" ] && return 0
	[ $((now - since)) -ge "$GRACE" ] || return 0

	local level port
	level=$(grep '^level-name=' server.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
	if [ ! -f "${level:-world}/level.dat" ]; then
		once "nolevel:$born" "REFUSED: ${level:-world}/level.dat is missing, and starting would make a new world. Not starting it."
		return 0
	fi
	if [ ! -d mods ]; then
		once "nomods:$born" "REFUSED: there is no mods folder. Not starting it."
		return 0
	fi
	if [ "$(df -Pk . | awk 'NR==2{print $4}')" -lt 2097152 ]; then
		once "disk:$born" "REFUSED: under 2 GB free on the Deck. Not starting it."
		return 0
	fi
	port=$(grep '^server-port=' server.properties 2>/dev/null | cut -d= -f2 | tr -d '\r')
	if ss -ltn | grep -q ":${port:-25565} "; then
		once "port:$born" "Something still has port ${port:-25565}: waiting for it to let go."
		return 0
	fi
	# a start.sh still closing (it waits a minute at "Press Enter"), or one starting
	flock -n .start.lock true || return 0
	[ -z "$(server_pid)" ] || return 0

	why=$(cause "$born")
	recent=$(recent_restarts)
	if [ "$recent" -ge "$MAX" ]; then
		touch "$ST/gave-up"
		say "GAVE UP: the server died again after $recent restarts in $((WINDOW / 60)) minutes, so it stays down until Andy looks (Start Deck Server, or watchdog.sh reset). Died: $why"
		return 0
	fi
	# a deploy may have begun while the cause was read
	busy && return 0
	echo "$now" >> "$ST/restarts"
	if where=$(start_server); then
		say "RESTARTED ($((recent + 1)) of $MAX in $((WINDOW / 60)) minutes; down $((now - since)) s), $where. Died: $why"
	else
		say "Couldn't start it (systemd-run failed); trying again next minute. Died: $why"
	fi
}

status() {
	cd "$SRV" || { echo "No $SRV on this Deck."; exit 1; }
	HERE=$(pwd -P)
	local pid
	pid=$(server_pid)
	local en
	en=$(systemctl --user is-enabled $UNIT.timer 2>/dev/null)
	echo "watchdog: ${en:-not installed}, $(systemctl --user is-active $UNIT.timer 2>/dev/null)"
	if [ -n "$pid" ]; then
		echo "server: running (pid $pid, up $(ps -o etime= -p "$pid" | tr -d ' '))$(grep -q 'Done (' logs/latest.log 2>/dev/null || echo ', still starting')"
	else
		echo "server: not running"
	fi
	[ -f "$ST/gave-up" ] && echo "GAVE UP after a crash loop: it won't start the server again until someone starts it by hand, or 'watchdog.sh reset'."
	held && echo "ON HOLD since $(date -d "@$(stat -c %Y "$ST/hold")" '+%H:%M') ('watchdog.sh release' ends it)."
	echo "restarts in the last $((WINDOW / 60)) minutes: $(recent_restarts) of $MAX"
	echo "--- the end of $LOG:"
	tail -n "${1:-10}" "$LOG" 2>/dev/null || echo "(nothing yet)"
}

install_it() {
	local me
	me=$(readlink -f "$0")
	[ -d "$SRV" ] || { echo "No $SRV on this Deck."; exit 1; }
	if [ "$me" != "$(readlink -f "$SRV/watchdog.sh")" ]; then
		cp "$me" "$SRV/watchdog.sh" || exit 1
	fi
	# a Windows checkout's line endings would stop it from running
	sed -i 's/\r$//' "$SRV/watchdog.sh"
	chmod +x "$SRV/watchdog.sh"
	mkdir -p "$HOME/.config/systemd/user" "$SRV/.watchdog"
	cat > "$HOME/.config/systemd/user/$UNIT.service" <<EOF
[Unit]
Description=Jaymo's Powers server watchdog: starts the server again after a crash

[Service]
Type=oneshot
ExecStart=/bin/bash $SRV/watchdog.sh check
TimeoutStartSec=3min
EOF
	cat > "$HOME/.config/systemd/user/$UNIT.timer" <<EOF
[Unit]
Description=Jaymo's Powers server watchdog, once a minute

[Timer]
OnActiveSec=1min
OnUnitInactiveSec=1min
AccuracySec=5s

[Install]
WantedBy=timers.target
EOF
	systemctl --user daemon-reload && systemctl --user enable --now "$UNIT.timer" || exit 1
	say "Watchdog installed and on."
}

case "${1:-}" in
	check) check;;
	status) status "${2:-10}";;
	off) systemctl --user disable --now "$UNIT.timer" && say "Watchdog turned off.";;
	on) systemctl --user enable --now "$UNIT.timer" && say "Watchdog turned on.";;
	reset) mkdir -p "$ST"; rm -f "$ST/gave-up" "$ST/restarts" "$ST/down-since" "$ST/noted"; say "Watchdog reset: past restarts forgotten.";;
	hold) mkdir -p "$ST"; touch "$ST/hold"; say "On hold: not starting the server until 'watchdog.sh release' (or 2 hours).";;
	release) rm -f "$ST/hold" "$ST/down-since"; say "Hold released: watching again.";;
	install) install_it;;
	*) sed -n '2,21s/^# \{0,1\}//p' "$0"; exit 2;;
esac
