---
type: handoff
topic: films
updated: 2027-01-01
---
# The Hind's Men: the real shoot, for the session on the Steam Deck

A Darktide cutscene. The drawn version is finished and Andy has it ("Looks great thanks", 2027-01-01). This is the same scene, ready to film in the real game.

**Andy's ask (2027-01-01, 7:31 AM):** "put the rest on the vault so the session that can see the deck can grab it".

**Never run.** No order, camera or key press here has been near the game. `place.py` and `take-hind.sh` were only tried against a stand-in folder.

**Go-ahead:** Andy said yes to filming on the Deck on 2027-01-01, 7:40 AM, and has the server off for it. Read `LESSONS.md` and [[Film handoff]] first: they win wherever this note differs.

## What's here

Everything is in `Assets/film-hinds-men/`. All of it was written or drawn for this scene: nothing from the film folder, no Fantasy Armor art, none of Minecraft's own files.

| File | What it is |
|---|---|
| [[Hinds Men shot list]] | the 14 shots, what each needs, and what was left out and why |
| `drawn-frames.jpg` | one drawn frame for each shot, to match |
| `shots/` | the rig orders, one file a shot, plus `00-build-yard.txt` and `01-get-ready.txt` |
| `place.py` | turns the shot files into orders for the spot you pick |
| `take-hind.sh` | films one shot and makes its log and contact sheet |
| `FightHind.java.txt` | a small driver for L04 only, never compiled. It's a `.txt` so it can't break `cls.sh` |
| `hinds-men-sound.m4a` | the drawn film's whole sound mix, 2:21.8 |
| [[Hinds Men real and film-only]] | which moments are the game's and which are only the film's |

## Get it onto the Deck

From any checkout of the repo on the Deck, after a fetch:

```bash
git fetch origin vault-live
mkdir -p /home/deck/farwatch-film/rig/hind
git archive origin/vault-live Assets/film-hinds-men | tar -x --strip-components=2 -C /home/deck/farwatch-film/rig/hind
```

Or copy the folder from the vault by hand.

## Run it

1. Save a copy of the film character's file. L03 empties the pack and L08 turns the keeper into a shade.
2. Take the turn and start the game:
   ```bash
   cd /home/deck/farwatch-film/rig
   bash turn.sh take hind
   bash go.sh                # in the background, about 4 minutes
   bash join.sh open
   ```
3. Find a flat shore in `film1` with the sea to the north and nothing anyone wants to keep: the yard overwrites 19 by 24 blocks. Put its middle, at foot height, in place of `OX OY OZ`:
   ```bash
   cd hind && python3 place.py OX OY OZ placed
   ```
4. Build the yard, then get the player ready. Read `out.log` after each: every command must have been accepted.
   ```bash
   F=../../game/film
   cp placed/00-build-yard.txt $F/in/50-yard.tmp && mv $F/in/50-yard.tmp $F/in/50-yard.txt
   cp placed/01-get-ready.txt $F/in/51-ready.tmp && mv $F/in/51-ready.tmp $F/in/51-ready.txt
   ```
   The second one lists the key names. Check that `web_symbiote`, `ability_1` to `ability_3`, `ultimate` and `guard` are all there.
5. Film one shot and look at it before the next. It films at half speed and leaves `hind-L01-t1.mp4`, a log and a contact sheet in `game/film/`.
   ```bash
   bash take-hind.sh L01 1
   ```
6. Order: L01 to L07, restart the game, then L08, L09, L10a, L10b, L10c, L11, L12, L13 in one sitting, because the shade and the nine shadows carry over. L14 last.
7. Cut at double speed with `rig/join8.sh`. The sound fits the drawn film's lengths, so cut to those or lay it again.
8. Give the turn back: `bash turn.sh give hind`.

## Changed on 2027-01-01, before any filming

Worked out from the code and the numbers, not seen in the game yet:
- **Shot 10 is now three takes.** The Maelstrom stands 200 ticks; the old single take would have lost it after the third stroke.
- **He aims at the side of the bell** (L10, L14). The old aim passed under it, and a bell hit from below doesn't ring.
- **`place.py` moves everything but blocks by half a block**, because the drawn yard's blocks are centred on whole numbers and the game's aren't. Run it again if you placed the shots before this.

## Check these first, because I couldn't

- Whether `path` holds up the orders after it. If it does, the key presses come too late: send the keys from a second file.
- Whether a shade can ring the bell with a right click (L10), and whether the bell is within reach.
- Whether the men fall where they can be seen, and how long their bodies stay.
- L04 needs the driver, or somebody pressing F by hand as the captain swings: the guard only parries in its first 8 ticks. The other 13 shots don't need it.
- Brightness: the drawn film is lit more warmly than the game at night, so look at a still of L02 before filming the rest.

If a take shows a bug in the game, tell Andy. Don't hide it. Write what you find in this note.
