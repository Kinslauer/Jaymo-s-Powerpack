---
type: handoff
topic: films
updated: 2026-12-31
---
**This vault note is the one to read and to update.** Paths are inside `C:/Users/toopo/farwatch-film/` unless they say otherwise.

# Farwatch v11: handoff

Written 30 Dec 2026 (UTC), for a Claude on Andy's Windows PC.

**Where it stands:** every picture piece is rendered (1280 x 720, 30 fps) and every scene's sound is made. The new score is written but has **never been run**. The film has **never been joined**. One leftover cyan sword blade has to go first (Known problems, 1).

**Shortest way to finish:** set up, fix the blade, re-render `caveb` only, run the join, then watch and listen to the whole film.

## 1. What Andy asked for

### v11, in Andy's words
- "Can you make a film in this style showcasing the ultimate abilities? Or show add ultimate abilities to the film especially during the final fight with serrat and the keeper", then "In the final fight". (Both reached me from the reason channel, relayed word for word.)
- "Add the ultimates first" (before The Retaking).
- On fights, said about the film before The Black Candle; I promised it for v11 too: "the previous film's fights were all shot from the side, like a side scrolling film, can we get different kinds of shots, maybe a view from behind a wall before a character is thrown through, or maybe a cut to a first person view within the fight? experiment with more variation"

### Notes on v10
I found no notes from Andy on v10 after it was sent. These are the notes that v10 was made to answer, and they still apply:
- "nO DIAMOND SWORDS, WE DONT HAVE THOSE ANYWHERE SO REMOVE IT FROM THE GATEKEEPER IN GAME AND OUT PLEASE."
- "When the gatekeeper's suit goes white so too should the tendrils, further resembling the quiet one from the long defense."
- Afterwards, about the pack: "remove all diamond swords everywhere", then "Remove those blades too".

### Earlier notes that still apply
- "all the pictured farwatchers should be in one place throughout the film"
- "they have no idle motion" (nobody freezes before a cut)
- "dont break 180 like it does, keep the framing consistent"; keep the rule of thirds in mind
- Nothing sticking out of the Gatekeeper's head
- Suit colours glow the way ki does; "right now the bright colors are too much"
- The ending: he kneels, is impaled by the Solmeri as an execution while the Portion leaves him, it hangs in midair over the Solmeri, then forms around Serrat, then the title
- 1080p only when Andy says so

## 2. Shot order

Total 282.05 s (4:42). v10 was 222.7 s. Times are seconds from the start of the film.

| Scene | Start | Length | Against v10 | Cuts inside it start at |
|---|---|---|---|---|
| rock | 0.00 | 11.90 | reused | not listed in code; see `rock.py` |
| fallen | 11.90 | 10.40 | reused | 11.90, 15.30, 17.90, 20.20 |
| uplift | 22.30 | 8.35 | reused | 22.30, 25.20, 27.20 |
| stand | 30.65 | 9.00 | reused | 30.65, 34.05, 36.25 |
| pull | 39.65 | 16.60 | reused | 39.65, 42.65, 44.45, 45.95; maybe more in `pull.py` |
| pov | 56.25 | 6.90 | reused | one shot |
| burst | 63.15 | 8.10 | reused | 63.15, 66.05, 67.85 |
| joined | 71.25 | 18.40 | reused | 71.25, 72.95, 75.95, 79.75, 83.75, 87.55 |
| lampsout | 89.65 | 9.40 | reused | 89.65, 92.95 |
| exposed | 99.05 | 10.70 | reused | 99.05, 102.05, 104.05, 107.25 |
| war | 109.75 | 82.15 | reused | table below |
| **cavea** | 191.90 | 12.00 | **changed**: v10's cave 0 to 12 s, with new angles, and he now leaves up the hole | 191.90, 195.40, 197.26*, 198.52, 199.60, 200.26*, 201.32, 202.02*, 202.66, 203.26* (* = new angle) |
| **ulta** | 203.90 | 28.10 | **new** | table below |
| **belowl** | 232.00 | 1.80 | **new**: Serrat and the ruler look up as the light changes | one shot |
| **ultb** | 233.80 | 27.50 | **new** | table below |
| **belowf** | 261.30 | 1.95 | **new**: Serrat's own eyes, fists charging, he falls back in (lands 1.42 s in) | one shot |
| **caveb** | 263.25 | 14.20 | v10's cave 12.0 to 26.2 s, redrawn with nothing changed | 263.25, 266.25, 268.65, 270.40, 272.70 |
| card3 | 277.45 | 4.60 | reused; redrawn after v10, a frame of each looks the same | one shot |

### ulta (new)
| Start | Length | Cut | What happens |
|---|---|---|---|
| 203.90 | 2.60 | rise | Straight down the hole as he climbs out |
| 206.50 | 3.40 | ring | Round behind the watchers who surround him |
| 209.90 | 2.60 | armoury | Pell: Heaven's Armoury |
| 212.50 | 2.30 | down_eyes | His eyes: Force Field takes the swords, goes red, breaks |
| 214.80 | 1.50 | gather | Skysunder gathers |
| 216.30 | 1.90 | sunder | Skysunder, wide |
| 218.20 | 3.00 | wave | Nerin: Deadwater's Long Wave; he splits it |
| 221.20 | 1.40 | harvest | Tobin: Red Harvest |
| 222.60 | 1.50 | swung | Camera rides with him as he's swung |
| 224.10 | 1.50 | through | From behind the wall he's thrown through |
| 225.60 | 2.00 | stop | Sissel: Stillwinter |
| 227.60 | 2.90 | among | Sissel walks through the hanging stones; Long Cut |
| 230.50 | 1.50 | shatter | He breaks loose |

### ultb (new)
| Start | Length | Cut | What happens |
|---|---|---|---|
| 233.80 | 1.80 | look_up | Halla: Whole Sky |
| 235.60 | 1.20 | breath | Near silence, close on him |
| 236.80 | 2.10 | bolt | It strikes |
| 238.90 | 2.40 | answer | His Eldritch Storm throws four watchers |
| 241.30 | 1.60 | drawn | Idris: Cinderwing, over the shoulder |
| 242.90 | 1.35 | ride | On the bird's back |
| 244.25 | 1.70 | lands | It hits him |
| 245.95 | 2.40 | gate8 | Lowen: Eightfold Gate |
| 248.35 | 1.40 | suns | Karrow: Twin Suns |
| 249.75 | 1.70 | held | Over his shoulder, holding them |
| 251.45 | 1.30 | tunnel | Straight down as he's driven back |
| 252.75 | 2.10 | star | Dunna: Dying Star |
| 254.85 | 2.00 | claw | His tendrils tear loose |
| 256.85 | 0.95 | point | It collapses; quiet |
| 257.80 | 2.00 | burst | It goes off |
| 259.80 | 1.50 | back_down | He falls back down the hole |

### war (reused), by its names in `war.py` PLAY
d1 109.75, 0 116.60, 1 118.00, A 119.40, k1 124.15, d2 131.05, 8 137.75, B 140.35, d3 142.80, n1 147.90, 10 153.95, 4 155.70, d4 157.90, w1 159.40, d4 161.60, k2 162.95, d4 167.55, 5 168.55, d4 170.65, 11 171.85, t1 173.95, t2 176.65, t3 178.55, t4 184.15, t5 185.15, v1 188.35, v2 190.10

## 3. Pieces: done and missing

**All 18 are done. None are missing.** The last render finished with exit code 0 and nothing is running.

- Each `film.mp4` is that scene's 4-second chunks joined by stream copy, so there's no quality loss (H.264, CRF 17).
- Frame counts: rock 357, fallen 312, uplift 250, stand 270, pull 498, pov 207, burst 243, joined 552, lampsout 282, exposed 321, war 2464, cavea 360, ulta 843, belowl 54, ultb 825, belowf 58, caveb 426, card3 138. Total 8,460.

## 4. The files

Unpack every zip into the same folder, `/root/video`. All but `b2` make the right layout by themselves.

| File | Holds |
|---|---|
| a-src.zip | `teaser/src`, everything. The ultimates are `ult.py`, `ulta.py`, `ultb.py`, `ultfx.py`, `below*.py`, `cavea.py`, `caveb.py` |
| a2-sound-stems.zip | Finished sound for all 18 scenes, so the join can run without making any sound |
| b-assets-and-tmp.zip | `assets/kit`, Fantasy Armor art, and the small files and scripts from `teaser/tmp` |
| b2-pack-files.zip | The exact pack files the scenes opened. A fallback if a checkout gives trouble |
| c-sounds.zip, sound-list.txt | Minecraft's own sounds (4,869 files) and their names |
| d1 to d4 | The pictures |

- There is no `teaser/tools` folder. The helper scripts are in `teaser/tmp` (in b).
- `teaser/assets` is a link to `../assets`. Make it yourself (below).
- **Never put the Fantasy Armor art, Minecraft's files, or any of these zips in the repo.** The armor is all rights reserved.

## 5. Setup

Use WSL2 with Ubuntu, not Windows Python: the renderer is a Linux library and `render.py` relies on `fork` to share the built world. **I haven't tested any of this on WSL.**

Versions used here: Ubuntu 24.04 packages, Python 3.13.18, g++ 13.3.0, ffmpeg 6.1.1. Python packages: numpy 2.5.5, scipy 1.18.1, pillow 13.0.0, soundfile 0.14.0, pyloudnorm 0.2.0, cffi 2.1.1. Stay on Python 3.13; 3.14 no longer uses `fork` by default.

Paths are hard-coded, so keep `/root/video` and `/home/user/jaymo-s-powerpack` exactly.

```
sudo -i
mkdir -p /root/video && cd /root/video        # unpack the zips here
ln -s ../assets teaser/assets
mkdir -p teaser/tmp/snd teaser/tmp/score teaser/out/cut
python3.13 -m venv v
v/bin/pip install numpy==2.5.5 scipy==1.18.1 pillow==13.0.0 soundfile==0.14.0 pyloudnorm==0.2.0 cffi==2.1.1
sh teaser/src/build.sh                        # rebuild the renderer; the one in the zip was built for this machine's processor
```

From the 26.3 client jar, unpack `assets/minecraft/textures`, `models` and `blockstates` into `/root/video/assets/jar/`, so you get `/root/video/assets/jar/assets/minecraft/textures/...`.

Two checkouts of `Kinslauer/jaymo-s-powerpack` are needed:

| Folder | Commit | Used for |
|---|---|---|
| `/root/video/master` (this is PACKROOT) | `42677ec1f7c01cdecb4d5cf6802626b2114e4b30` | Everything but the Gatekeeper |
| `/home/user/jaymo-s-powerpack` | `2f4d209eb36fee0d8b788b89f542df649f23ed76` (merged PR #4377) | The Gatekeeper's model, cloak and textures, and the sigil. `keeper.py` and `ringrock.py` ignore PACKROOT |

Here the second folder was on branch commit `117e29f2`. The seven files the scenes read from it are identical in `2f4d209`.

## 6. Commands

```
cd /root/video/teaser/src
export PACKROOT=/root/video/master/          # keep the last slash
export PYTHONPATH=.
```

**Check one frame larger** (scene:seconds, as many as you like):
```
/root/video/v/bin/python ../tmp/big.py /tmp/look.jpg caveb:1.5 ulta:16.3
```

**Render** ("scene seconds", in quotes). This deletes that scene's old mp4s first. It draws 1280 x 720, 30 fps, 2x supersampled, 4 workers:
```
bash /root/video/teaser/tmp/r6.sh "caveb 14.2"
```
The whole new part was: `"ulta 28.1" "ultb 27.5" "cavea 12" "belowl 1.8" "belowf 1.95" "caveb 14.2"`. On 4 cores that took 185, 141, 68, 31, 26 and 72 s.

**Sound**, only if you change a scene's sound or timing. The last line should say `missing []`:
```
/root/video/v/bin/python ../tmp/stem3.py ulta ultb
```

**Score, mix, loudness and join**, all in one. The score is `music()` in `film3.py`; there's no separate command. A dash instead of a filename does the sound only, into `teaser/tmp/film3.wav`. Do that first:
```
/root/video/v/bin/python ../tmp/assemble3.py -
/root/video/v/bin/python ../tmp/assemble3.py /root/video/farwatch-teaser-v11-720p.mp4
```
The final encode is inside it: each piece again with `-c:v libx264 -crf 16 -pix_fmt yuv420p`, joined by stream copy, with AAC sound at 256k and `+faststart`. Loudness target is -16 LUFS.

**1080p60**, only if Andy asks: render every scene with `SCENE=<name> /root/video/v/bin/python render.py ../out/hd/<name> 1920 1080 60 2 0 <seconds> 4`, then `assemble3.py out.mp4 hd 60`.

v10's own versions are `teaser/tmp/film3_v10.py` and `assemble3_v10.py`.

## 7. Sound and score

**Written and made:** sound for all 18 scenes. The new functions are at the end of `sounds.py`: `ulta`, `ultb`, `belowl`, `belowf`, `cavea`, `caveb`.

**Written, never run:** the new score in `film3.py` `music()`, from the comment "the nine of them, one after another" down to `card3`. Expect a possible typo or name error on first run. v10's cave cues were split between `cavea` and `caveb`.

**Left to do:**
1. Run the score and the mix, and fix whatever comes up.
2. Listen. Nobody has heard any of the new sound; the stems were only checked for making a file and for missing sounds.
3. Check the levels in `LEVEL`. The new ones (ulta -15.5, ultb -15, belowl -21, belowf -16.5) are guesses.

**The last two failures**, neither of them open:
1. Making stems stopped with `AttributeError: module 'ulta' has no attribute 'CAM'` (the same for `ultb`, `belowl` and `caveb`). Fixed in `score.py` `stem()`; all of them were then made.
2. A throwaway script for tiling preview pictures stopped with `FileNotFoundError: c007.jpg`. The one-second last chunk gave no preview picture. It had nothing to do with the film.

Also: the stem maker reported `item/firecharge/use` missing. I swapped it for `fire/ignite` and remade `ultb`; it then said `missing []`. After that, a tool call was cut off and the session stopped. The render itself didn't fail.

## 8. Known problems

**Fix before sending:**
1. **A cyan sword blade.** In `caveb` from about 1.45 to 2.4 s (film 264.70 to 265.65) a cyan blade spins away behind the Gatekeeper. It reads as a diamond sword, and it's **in v10 too**. It's `cave.py` line 257, colour `(.45, .9, .85)`. Make it steel, for example `(.62, .64, .68)`, and re-render `caveb`. `cavea` ends before it, so it doesn't need redrawing.

**Worth fixing:**
2. **He lands crouched, then he's standing.** `belowf` ends with him crouched after the fall; `caveb` opens with him on his feet, sword up, facing them. I had planned a landing crash of dust at the start of `caveb` and didn't add it.
3. **`wave`:** in a tiled preview, one frame about 1.9 s into the cut (near film 220.1) has a solid black slab over the left side. Probably a half of the split wave passing the lens. A frame at 220.2 was clean.
4. **`among`:** a dark block fills the left of the frame as the cut starts (film 227.6).
5. **`stop`:** he's small and half hidden behind hanging blocks.
6. **`shatter`:** he drifts toward the left edge at the end.

**Minor:** Karrow's first sun shows the hand through it, and the second is a large white disc. `gate8`'s signs are bright white and Lowen is tiny. The burst starts nearly all white. `caveb`'s cameras are still side-on, as in v10.

**Tell Andy about these choices:**
- Solmeri have no ultimate in the game, so the watchers bring them, not Serrat.
- Several ultimates need a certain blood, form or time of day in the game (Deadwater needs a Nightborn at night, for example). The film doesn't show that.
- The Gatekeeper's Absorber isn't in his Kingslayer stage, so it's not used. He uses Force Field and Eldritch Storm.

## 9. Before calling it done

1. Watch all of it at full speed. I only looked at stills of the new scenes, two a second, never at motion.
2. Listen to all of it, above all 191.9 to 277.
3. Check the joins: 191.9 (war to cave), 203.9, 232.0, 233.8, 261.3, 263.25.
4. Frame count is about 8,460; loudness is near -16 LUFS; the peak is below 0 dB. `assemble3.py` prints all three.
5. Look for cyan blades in every fight, not just `caveb`.
6. Go through Andy's words in section 1 line by line.
7. Each watcher uses one ultimate and stays in one place.

## 10. The Retaking

**Decided by Andy:**
- It's the next film: "Lets start with the candle then we will do the retaking." The Black Candle is done and sent. The ultimates were then put first.
- The note on varied fight shots in section 1. I promised it for this film too.

**Not decided:** length, cast, which milestones are shown, captions, music. No scene, script or shot list exists.

**From the game's code** (`Retaking.java`; read it before planning):
- It's the pack's one main story, for every player whatever their power, class or blood. Five acts: Hearth, Old Stones, Lights, Dark Below, Legend.
- Each act is closed by a boss: the Goblin King, an Ogre King, the Skeleton Lord, the Piglin King, the Wither.
- The journal lists goals and never says what they mean; that comes from people, books and films. See "Rules for writing against this" in `docs/vault/Live/Lore.md`. The film should respect that.
- Also useful: `Ford.java`, `SecondDefence.java`, `StoryTellers.java`, `RetakingScreen.java`, `lang/parts/retaking.json`.

The Black Candle's fight (`bk4.py`) is the best example of the varied angles, and is in a-src.zip.
