# Hosting the server on the Steam Deck

Everything runs from one folder in Desktop Mode; nothing is installed system-wide.

1. **Unpack.** The chat only takes files up to 30 MB, so the download comes in 14 parts
   (`Jaymos-Server-Deck.tar.gz.part00` to `part13`). Put them all in your home folder, then right-click there →
   Open Terminal Here and run:
   `cat Jaymos-Server-Deck.tar.gz.part* | tar -xz && rm Jaymos-Server-Deck.tar.gz.part*`
   You get `~/jaymos-server`.
2. **Copy `playit-secret.txt`** from `Desktop\Serverfiles` on the PC into `~/jaymos-server`. It isn't in the
   download so the key never passes through the chat. Without it the server still runs, but only on your home network.
3. **Set up** (once): in `~/jaymos-server`, right-click → Open Terminal Here, then run `./setup.sh`. It downloads
   Java 25 and the Linux playit tunnel (about 200 MB) and adds a "Jaymo's Powers Server" launcher to the desktop
   and the app menu.
4. **Start** with the launcher or `./start.sh`. Type `stop` in that window to shut it down. Friends join at
   `pgsql-jvc.tun.ply.gg`, as before.

Keep the Deck plugged in (and on Ethernet through a dock if you can). `start.sh` keeps it from sleeping while the
server runs. The server may use up to 6 GB of the Deck's 16 GB.

**Voice chat (pack 0.17.157+):** Simple Voice Chat's server listens on **UDP port 24454**, which the playit tunnel
for the game (TCP) doesn't carry. Once: on playit.gg add a second tunnel, type **UDP**, local port **24454**. Then, with
the server stopped, open `~/jaymos-server/config/voicechat/voicechat-server.properties` (made on the first start with
the mod) and set `voice_host=` to that tunnel's address with its port (for example `voice_host=something.ply.gg:12345`).
Start the server again. Without this, everyone still plays, but voice says it can't connect.

**Offline (non-premium) accounts:** the server runs EasyAuth, so friends without a bought Minecraft account can join
from any launcher. Keep `online-mode=true` in `server.properties`. Premium players join exactly as before, with their
own skins, UUIDs and inventories. An offline player picks a password for their name the first time they join (a
sign-in screen asks for it), and gives it again after a day away or from a new address. Nobody can join under a premium
player's name, and nobody but its owner under an offline one.
The whitelist keeps strangers out. Once, with the server running, in `~/jaymos-server`: `./whitelist.py on` (it adds
everyone who has played here before, then switches it on). To let a friend in: `./whitelist.py add TheirName`, typed
exactly as their launcher spells it (an offline name's UUID depends on its capitals). If an offline friend's name also
belongs to a premium account, use `./whitelist.py add TheirName --offline`. `./whitelist.py list` shows who's on it and
`./whitelist.py remove TheirName` takes someone off. A friend who forgot their password: `./rcon.py auth remove TheirName`,
then they choose a new one on their next join.

**Watchdog (restarts it after a crash):** `watchdog.sh` checks the server once a minute from a systemd timer on the
Deck, and when it crashed, was killed or its window was closed, it starts it again with `start.sh` (in a Konsole window
in Desktop Mode). To shut the server down for good, type `stop` in its window (or `bash watchdog.sh off`). It stands
aside during a deploy or pbdr, doesn't start it after the Deck itself restarted or without the world's `level.dat`, and
gives up after 3 restarts in 2 hours (until someone starts it by hand).
Each restart and what crashed it is in `~/jaymos-server/watchdog.log`. Once, in `~/jaymos-server`:
`bash watchdog.sh install`. Then `bash watchdog.sh status` shows what it sees, `off` and `on` stop and start it,
`hold` and `release` keep it away while you work on the server by hand, and `reset` lets it try again after it gave up.

**Only run one copy of the world.** Don't start the PC's server again: its world is now older than the Deck's.

**Updates:** on each release, Claude sends `Deck-mods-<version>.tar.gz` in parts (`.part00`, `.part01`, ...).
Stop the server, put the parts in `~/jaymos-server`, open a terminal there and run:
`rm -rf mods && cat Deck-mods-*.part* | tar -xz && rm Deck-mods-*.part*`
then start it again.

**Pre-generating the world (once, makes fast flight smooth):** with the server running, type in its window
`chunky radius 2500` then `chunky start`. It generates every chunk within 2500 blocks of spawn in the background;
players can stay on, and it pauses when the server stops and carries on with `chunky continue`. `chunky progress`
shows how far along it is. While someone is waiting on new land, Kingdoms pauses it and lets it carry on a few seconds
after (the console says so), and it saves with a flush every 2 minutes while it runs to keep memory down. It takes a few hours on the Deck and the world folder grows by about a GB, so start it before
bed. In `server.properties`, `view-distance=12` and `simulation-distance=8` are a good balance on the Deck: more chunks
are sent ahead of flyers, fewer are ticked.

**Claude Code on the Deck:** start Claude Code inside the repository's checkout on the Deck (the folder with
`CLAUDE.md`, not `~/jaymos-server`) and it knows "pbdr" / "pbdr new world" from `.claude/skills/pbdr/SKILL.md`: it
pulls master, builds with the server's own JDK, swaps the mods folder, restarts and sets the voice chat host.
