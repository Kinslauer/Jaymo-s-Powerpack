#!/bin/bash
# The extra step of "Build and Deploy to Deck (New World).bat", run on the Deck just before deploy.sh:
#   bash ~/jaymos-server/new-world.sh <pack version>
# Warns anyone on, stops the server (it saves the world), and renames the world folder to <world>-old-<date>-<time>, so
# the server makes a new one when deploy.sh starts it. Never deletes a world, and leaves the configs, whitelist, ops and
# sign-in passwords alone.
set -u
PACK="${1:?usage: new-world.sh <pack version>}"
SRV="${SRV:-$HOME/jaymos-server}"
cd "$SRV" || { echo "No $SRV on this Deck."; exit 1; }
# checked before the world moves: deploy.sh must have something to start afterwards
TARBALL="Deck-mods-$PACK.tar.gz"
tar -tzf "$TARBALL" > /dev/null || { echo "$TARBALL is missing or damaged. Nothing was changed."; exit 1; }
[ -f server.properties ] || { echo "No server.properties in $SRV. Nothing was changed."; exit 1; }
LEVEL=$(grep '^level-name=' server.properties | cut -d= -f2- | tr -d '\r')
LEVEL=${LEVEL:-world}

running() { ss -ltn | grep -q ':25565 '; }
java_up() { pgrep -f fabric-server-launch.jar > /dev/null; }

# a Windows checkout's line endings would stop it from running
sed -i 's/\r$//' rcon.py
chmod +x rcon.py

if running || java_up; then
	echo "Server is up: warning players, stopping in 30 seconds..."
	if ./rcon.py "say Server restarting for an update in 30 seconds, with a NEW world" > /dev/null 2>&1; then
		sleep 30
		./rcon.py stop > /dev/null 2>&1 || pkill -TERM -f fabric-server-launch.jar
	else
		echo "(RCON didn't answer: stopping with SIGTERM, which saves the world)"
		pkill -TERM -f fabric-server-launch.jar
	fi
	for i in $(seq 1 90); do
		if ! java_up && ! running; then
			break
		fi
		sleep 2
	done
	# never move a world that may still be saving
	if java_up || running; then
		echo "The server hasn't stopped after 3 minutes; leaving it alone. The world wasn't moved."
		exit 1
	fi
	echo "Server stopped."
else
	echo "Server wasn't running."
fi

if [ -d "$LEVEL" ]; then
	OLD="$LEVEL-old-$(date +%Y%m%d-%H%M%S)"
	mv -T "$LEVEL" "$OLD" || { echo "Couldn't move the world. Start the server again with Start Deck Server.bat."; exit 1; }
	echo "The old world is kept on the Deck: $SRV/$OLD"
else
	echo "There was no world folder '$LEVEL' to keep."
fi
if grep -qE '^level-seed=.*[^[:space:]]' server.properties; then
	echo "Note: server.properties has a fixed level-seed, so the new world uses that same seed."
fi
echo "Disk free on the Deck: $(df -h . | awk 'NR==2{print $4}')"
