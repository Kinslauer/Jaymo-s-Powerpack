#!/bin/bash
# The Deck's half of "Build and Deploy to Deck.bat" (the pbdr skill's steps 3 to 5, run from the PC over SSH):
#   bash ~/jaymos-server/deploy.sh <pack version>
# The PC has already copied Deck-mods-<pack>.tar.gz, rcon.py and whitelist.py into ~/jaymos-server. This warns anyone on,
# stops the server (it saves the world), swaps the mods folder whole for the tarball's (so jars that left the pack leave
# the server too, and the mods that break a dedicated server stay out), and starts it again on the same world, in a
# Konsole window on the Deck's desktop (in the background, with no window, if the Deck is in Game Mode). Never touches
# the world or the configs.
set -u
PACK="${1:?usage: deploy.sh <pack version>}"
SRV=~/jaymos-server
cd "$SRV" || { echo "No $SRV on this Deck."; exit 1; }
TARBALL="Deck-mods-$PACK.tar.gz"
[ -f "$TARBALL" ] || { echo "No $TARBALL in $SRV: the upload didn't arrive."; exit 1; }

running() { ss -ltn | grep -q ':25565 '; }
java_up() { pgrep -f fabric-server-launch.jar > /dev/null; }

# a Windows checkout's line endings would stop these from running
sed -i 's/\r$//' rcon.py whitelist.py

# ---- stop ----
if running; then
	echo "Server is up: warning players, stopping in 30 seconds..."
	if ./rcon.py "say Server restarting for an update in 30 seconds" > /dev/null 2>&1; then
		sleep 30
		./rcon.py stop > /dev/null 2>&1 || pkill -TERM -f fabric-server-launch.jar
	else
		echo "(RCON didn't answer: stopping with SIGTERM, which saves the world)"
		pkill -TERM -f fabric-server-launch.jar
	fi
	for i in $(seq 1 30); do
		if ! java_up && ! running; then
			break
		fi
		sleep 2
	done
	if java_up || running; then
		# never kill -9 a server that may still be saving
		echo "The server hasn't stopped after a minute; leaving it alone. Nothing was changed."
		exit 1
	fi
	echo "Server stopped."
else
	echo "Server wasn't running."
fi

# ---- deploy ----
rm -rf mods && tar -xzf "$TARBALL" && rm -f "$TARBALL" || { echo "Couldn't unpack $TARBALL."; exit 1; }
chmod +x rcon.py whitelist.py 2>/dev/null
echo "Mods replaced ($(ls mods | wc -l) jars)."

# ---- start ----
# the last start.sh keeps its lock for up to a minute after the server stops
for i in $(seq 1 20); do
	flock -n .start.lock true && break
	sleep 5
done
START=$(date +%s)
if systemctl --user show-environment | grep -qE '^(WAYLAND_DISPLAY|DISPLAY)='; then
	systemd-run --user --collect --quiet bash -c 'cd ~/jaymos-server && exec konsole --workdir ~/jaymos-server -e ./start.sh'
	echo "Starting in a Konsole window on the Deck..."
else
	# logind kills everything left in this SSH session when it closes, setsid and nohup or not, so the user's service
	# manager runs it (exec: systemd-run fails if start.sh can't be run or the log can't be opened)
	if ! systemd-run --user --collect --quiet --service-type=exec --working-directory="$SRV" \
		-p StandardOutput="truncate:$SRV/server-console.log" -p StandardError=inherit "$SRV/start.sh"; then
		echo "Couldn't start the server in the background (systemd-run failed). The mods are in place, but it isn't running."
		exit 1
	fi
	echo "The Deck is in Game Mode: starting in the background (no window; output in server-console.log)..."
fi

# ---- wait for it ----
for i in $(seq 1 120); do
	sleep 5
	if [ -f logs/latest.log ] && [ "$(stat -c %Y logs/latest.log)" -ge "$START" ] && grep -q 'Done (' logs/latest.log; then
		echo "Server is up: $(grep -m1 'Done (' logs/latest.log | sed 's/.*Done (/Done (/')"
		exit 0
	fi
	if [ -n "$(find crash-reports -newermt "@$START" -type f 2>/dev/null | head -1)" ]; then
		echo "The server crashed on start. Newest crash report:"
		ls -t crash-reports | head -1
		exit 1
	fi
done
echo "No 'Done' in the log after 10 minutes. Look at the window on the Deck, or logs/latest.log."
exit 1
