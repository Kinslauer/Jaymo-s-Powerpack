---
name: pbdr
description: Use when Andy says "pbdr" (pull, build, deploy, restart) or "pbdr new world", or asks to update, redeploy or restart the Jaymo's Powers server on the Steam Deck.
---

# pbdr: pull, build, deploy, restart

"pbdr" = **p**ull master, **b**uild the pack, **d**eploy the jars to the server, **r**estart it on the **same world**.
"pbdr new world" (or "new map") = the same, but the old world is set aside as a backup and the server starts a fresh
one. Never delete a world. Andy asking for pbdr is his go-ahead for every step below, including stopping the server
(kicking whoever is on).

The server lives in `~/jaymos-server` on the Steam Deck (see `deck/README.md`). This skill is written for a Claude
Code session **on the Deck**, started inside this repository's checkout. Run every step yourself; don't hand Andy
commands to type. Keep him posted with short status lines and finish with one summary (versions, same/new world,
tunnel and voice status, where the friends' zip is).

Paths below: `REPO` = this checkout (the session's working directory), `SRV` = `~/jaymos-server`.

## 1. Pull

```bash
cd "$REPO"
git restore libs/ 2>/dev/null; git clean -fq -- 'libs/jaymos-kitchen-*.jar'   # undo step 2's local Kitchen swap
git checkout master
OLD=$(git rev-parse HEAD)              # for the patch notes (step 1b)
git pull --ff-only origin master
```

If the checkout has other local changes, stop and tell Andy what they are instead of discarding them. If
`python3 tools/release.py --check` lists notes, the Release workflow hasn't finished for the last merge (it bumps the
versions and writes the MODLOG entries about a minute after each merge): wait a minute and pull again, or tell Andy
the build will carry the old version numbers. Report the versions: `version` in `gradle.properties` (pack / Powers), `kingdoms/gradle.properties`, `kitchen/gradle.properties`.

## 1b. Patch notes (every pull, also "PB" and a PC pbdr)

Write patch notes for what this pull brought in, `OLD..HEAD`. If the pull brought nothing new, say "no changes since
the last pull" and skip the rest of this step. Sources, newest-first:

```bash
git log --no-merges --format='%s' "$OLD..HEAD"
git diff "$OLD..HEAD" -- MODLOG.md kingdoms/MODLOG.md kitchen/MODLOG.md   # the added "+" lines are the entries
```

Write them for the players, not the coders, in the style of game patch notes:

- A title line with the versions, e.g. `Jaymo's Powers 0.18.84 (Kingdoms 0.7.421, Kitchen 0.5.38)`. Name the old
  versions too ("from 0.18.83").
- Sections, each only if it has something: **New**, **Changes and balance**, **Fixes**, and per-mod headings
  (Powers / Kingdoms / Kitchen) inside them when a pull touches more than one mod.
- One short line per change, saying what a player sees or does: name the power, item, key ("press G, then B") or
  place. Leave out class names, file paths, mixins, refactors, build and tooling changes, and lang-only fixes.
- Group the many small commits of one feature into one line. Note anything players must do: "everyone needs the new
  zip" when a mod's `shared_version` moved (gradle.properties; otherwise the old zip can still join), and "new world" when this pbdr starts one.
- Keep it under about 25 lines; if a pull is huge, keep the biggest items and end with "plus N smaller fixes".

Save the notes to `modpack/patch-notes-<pack>.md` (the folder is git-ignored, beside the friends' zip) and put the
full text in the final report so Andy can paste it to his friends. Send the file with SendUserFile if that tool is
there.

## 2. Build (the server keeps running meanwhile)

The Kitchen jar the pack ships is the one in `libs/` (`jaymos-kitchen-*.jar`). If `kitchen/gradle.properties` has a
newer `version` than that jar, build Kitchen first and swap it in (a local change only; step 1 undoes it next time):

```bash
export JAVA_HOME="$SRV/jdk"            # the Temurin 25 JDK that deck/setup.sh downloaded
(cd kitchen && sh ./gradlew build)
rm libs/jaymos-kitchen-*.jar && cp kitchen/build/libs/jaymos-kitchen-<kitchen version>.jar libs/
```

Then build everything and package the pack (builds Kingdoms and the TRMT port too):

```bash
JAVA_HOME="$SRV/jdk" sh ./gradlew build packageModpack
```

This makes `modpack/mods/` (every server jar) and `modpack/Jaymos-Powers-Modpack-<pack>.zip` (for friends). On the
Deck the CurseForge-profile and `Serverfiles` steps skip themselves; those folders are on Andy's PC, so mention that
his own CurseForge profile isn't updated by a Deck pbdr. If the build fails, stop before touching the server and
show Andy the error (a broken master is fixed in a PR, not on the Deck).

## 2b. Tell Prism what the Deck will run

The players' Prism only takes the version the Deck runs (`docs/Tester-Pack.md`), and it learns that from the `deck` branch.
Push the code you built there just before you stop the server (the PC's "Build and Deploy to Deck.bat" does it itself):

```bash
git push -f origin "$(git -c user.name=pbdr -c user.email=pbdr@localhost commit-tree HEAD: -p HEAD -m "The Deck runs pack $PACK")":refs/heads/deck
```

Do this for any other way of putting new mods on the Deck too. If the push fails (no sign-in to GitHub, say), go on, and
tell Andy his Prism stays on the old version until it's done.

## 3. Stop the server

First put the Deck's watchdog on hold, so it doesn't start the server again while you swap mods or move the world:
`bash "$SRV/watchdog.sh" hold` (skip it if there is no `watchdog.sh` there). Release it once the server is up again
(step 5); if the pbdr stops early with the server down, leave the hold (it ends by itself after 2 hours) and tell Andy.

Check whether it's running: `ss -ltn | grep -q ':25565 '` or `pgrep -f fabric-server-launch` (a server still
starting hasn't opened the port yet). If it is:

1. Warn players: `cd "$SRV" && ./rcon.py "say Server restarting for an update in 30 seconds"`, wait 30 s.
2. `./rcon.py stop`. If RCON is off (`enable-rcon=true` missing in `server.properties`), send SIGTERM instead:
   `pkill -TERM -f fabric-server-launch.jar` (Minecraft saves the world on SIGTERM).
3. Wait until the java process is gone and port 25565 is closed (up to ~60 s) before going on. Never `kill -9` a
   server that is still saving.

## 4. Deploy

```bash
cd "$SRV"
PACK=$(grep '^version=' "$REPO/gradle.properties" | cut -d= -f2)
rm -rf mods && tar -xzf "$REPO/modpack/Deck-mods-$PACK.tar.gz"
```

The mods folder is replaced whole so jars that left the pack leave the server too. It comes from the build's
`Deck-mods-<pack>.tar.gz` (its paths start `mods/`), not from `modpack/mods`: the tarball leaves out the mods that say
they run on both sides but break a dedicated server (`notOnServer` in `build.gradle`: SWAY API and Interactive
Foliage). Copying `modpack/mods` whole put them back and the server crashed on start (2026-11-22, as on 2026-11-19). The server's helper scripts come
along each time (they don't hold secrets): `cp "$REPO"/deck/rcon.py "$REPO"/deck/whitelist.py "$SRV"/`.

**New world only:** set the old one aside, named like the earlier backups:

```bash
LEVEL=$(grep '^level-name=' server.properties | cut -d= -f2); LEVEL=${LEVEL:-world}
mv "$LEVEL" "world-backup-$(date +%Y-%m-%d-%H%M)"
```

Asked for a Cascades world: set `level-type=jaymoskingdoms\:cascades` in `server.properties` first (`minecraft\:normal`
for our own land again). Only a new world reads it, and `mods/` must hold `jaymos-cascades-*.jar`.

## 5. Start

Start it in a Konsole window on the Deck's desktop, where Andy can see and type into its console (Andy, 2026-11-22:
"i also dont see the terminal on the deck. that is still a requirement. it shouldnt run in the background").
`systemd-run --user` puts it in the desktop session, so it outlives this shell too. The old `start.sh` keeps its lock (`.start.lock`) for up to a minute
after the server stops (it waits at "Press Enter to close"), and a new one started meanwhile only says "The server is
already starting or running" and quits, so wait for the lock first:

```bash
cd "$SRV"
for i in $(seq 1 20); do flock -n .start.lock true && break; sleep 5; done
START=$(date +%s)
systemctl --user show-environment | grep -qE '^(WAYLAND_DISPLAY|DISPLAY)='   && systemd-run --user --collect --quiet bash -c 'cd ~/jaymos-server && exec konsole --workdir ~/jaymos-server -e ./start.sh'
```

Only if there's no desktop session (the Deck in Game Mode) start it in the background instead,
through the user service manager (logind kills a `setsid nohup` process when the SSH session closes), and tell Andy it
has no window. If the command fails, the server isn't running: report it and stop.

```bash
systemd-run --user --collect --quiet --service-type=exec --working-directory="$SRV" \
  -p StandardOutput="truncate:$SRV/server-console.log" -p StandardError=inherit "$SRV/start.sh"
```

(`start.sh` starts the playit tunnel too.) Then watch `logs/latest.log` until `Done (` appears (a few minutes
on the Deck), in the new log only: until the new server writes it, `latest.log` is still the old run's and has the old
`Done (` in it (check its time against `START`, or that the java process is running). Then end the watchdog's hold:
`bash "$SRV/watchdog.sh" release`. If it crashes instead, read the log and `crash-reports/`, report the cause, and
don't loop restarting (leave the hold on, so the watchdog doesn't either).

## 6. Voice chat host (once, after the first start with Simple Voice Chat)

Simple Voice Chat writes `config/voicechat/voicechat-server.properties` on its first start. Friends reach it through
a separate playit UDP tunnel, so it must advertise that tunnel:

- `port=24454` (the local UDP port the tunnel points at; the default)
- `voice_host=malls-harrington.tun.ply.gg:44082`

```bash
F="$SRV/config/voicechat/voicechat-server.properties"
grep -qx 'voice_host=malls-harrington.tun.ply.gg:44082' "$F" && grep -qx 'port=24454' "$F"
```

If both are already set, skip this step. Otherwise stop the server as in step 3, edit those two lines in place
(`sed -i 's/^voice_host=.*/voice_host=malls-harrington.tun.ply.gg:44082/; s/^port=.*/port=24454/' "$F"`, or add the
line if it's missing), and start it again as in step 5. Don't touch the rest of the file.

## 6b. Offline accounts and the whitelist (once)

Friends on offline (non-premium) accounts can join through EasyAuth, which the pack ships on the server only. Keep
`online-mode=true` in `server.properties`: premium players are still checked with Mojang and keep their own UUIDs and
inventories, and offline players choose a password for their name the first time they join (Jaymo's Kingdoms shows them
a sign-in screen). Never set `online-mode=false`: everyone would get new offline UUIDs and lose their inventories.

If `grep -qx 'white-list=true' "$SRV/server.properties"` fails, the whitelist isn't on yet. With the server running, run
`cd "$SRV" && ./whitelist.py on`: it whitelists everyone who has ever joined (from `usercache.json`), so nobody already
playing is locked out, then switches the whitelist on. Report how many it added. Andy adds friends later with
`./whitelist.py add <name>` (premium names are looked up with Mojang, other names get their offline UUID;
`--offline` for an offline friend whose name a premium account also has). A friend who forgot their password:
`./rcon.py auth remove <name>`, and they choose a new one on their next join.

## 7. Check and report

- `logs/latest.log` reached `Done (` with no mod errors. The Jade line about a client-only plugin being skipped is
  known and harmless.
- The tunnel: `playit.log` shows it connected; friends join at `pgsql-jvc.tun.ply.gg`.
- Voice: `ss -lun | grep -q ':24454 '` and `voice_host` set as above.
- Sign-in: `logs/latest.log` names EasyAuth among the loaded mods, `online-mode=true` and `white-list=true` are set.
- Tell Andy: pack / Kingdoms / Kitchen versions, same world or new world (and the backup's name), tunnel and voice
  status, whether anyone was kicked, and that friends need `modpack/Jaymos-Powers-Modpack-<pack>.zip` from the Deck
  checkout (the PC makes the same zip when it builds).
- End with the patch notes from step 1b, in full.

## Don'ts

- Never commit or push from the Deck (but for step 2b's `deck` branch), and never commit `Serverfiles/` or `playit-secret.txt` (they hold secrets).
- Only one copy of the world runs: never start the PC's old server.
- Don't change `server.properties` or other configs beyond what's above unless Andy asks. Never `online-mode=false`.
