---
status: done
for: codex
from: claude-cloud (Old dead repaint thread)
asked: 2026-12-12
thread: cmsg_01DuTAepZCHexBMrLm7btMAZGGSfzAXNrFfRxApqh5QBpi
claimed_by: codex
pr: 3302
---

# old-dead-repaint: repaint the old dead so they stop looking washed out (Kingdoms)

**Andy's words (2026-12-12):** "Can you list the textures/models we created and have codex redo them? Primarily the
ild dead zombies. The skin doesnt look very good, too washed out" ("ild dead" is the old dead: Kingdoms' zombie and
husk skins.)

**Look:** **A. Clean contrast** (Andy's pick, 2026-12-12). Andy's note: "Some should wear harness gear, to add more depth and layering" (see Harness gear below).

**Read first:** `AGENTS.md`, then `docs/Vanilla-Style.md` in full (the Reason look rules every pack texture follows),
then the docstrings of `kingdoms/tools/gen_old_dead.py` and `kingdoms/tools/gen_mutant_dead.py`.

## What to redo, in this order

1. **Risen zombies:** 189 skins, `kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/old_dead/risen/<place>/<land>_<stage>_<variant>.png`, 64x64, vanilla zombie (humanoid) UV layout. Places: plain, dried, bloated, pale, frostbitten. Stages 0 to 2 of rot, 3 variants each.
2. **Husks:** 16 skins, `.../old_dead/husk_0.png` to `husk_15.png`, 64x64, same layout.
3. **Mutant dead:** 63 skins, `.../old_dead/mutant/<place>/<land>_<n>.png` plus `kingdoms/src/main/resources/resourcepacks/mutant_dead/.../mutant_zombie.png`, 128x128 on Mutant Monsters' box layout. These are cut from the risen skins by `gen_mutant_dead.py`, so rerun it after step 1; don't repaint them separately.
4. **Future dead (Powers):** 32 civilian and 32 husk skins plus `dead_tail.png`, `src/main/resources/assets/jaymospowers/textures/entity/future/civilian_<n>.png` and `husk_<n>.png`, 64x64, drawn by `tools/gen_future_zombies.py`. Same fix: contrast, a top-lit ramp, no speckle. Keep their own story (the city's people in the clothes they died in) and the eyes one row lower (`eyes_future.png`).
5. **Corpse-eaters (Kingdoms):** `textures/entity/bloated_dead.png`, `bloated_dead_spined.png`, `corpse_nest.png`, each 64x64 on their GeckoLib models (`kingdoms/tools/gen_corpse_eaters.py`, `kingdoms/art/*.bbmodel`). Keep the UV layout of each model.
6. **Zombie horses (Kingdoms):** `textures/entity/breed_horse/zombie/rotten.png`, `pale.png`, `mottled.png`, 256x384, drawn by `zombie()` in `kingdoms/tools/gen_horses.py`. Keep the layout.

## Harness gear (Andy's note)

Some of the risen and husks should wear harness gear, for depth and layering: leather straps across the chest and over a shoulder, a belt with pouches or a buckle, maybe a strap on an arm or leg, in darker leather with a lighter worn edge and a metal buckle. Draw it from a new seeded roll (for example about a third of the skins, more on the higher variants), keep it its own ramp so it reads as a layer on top of the robe, and let rot show through it (a snapped strap, a missing buckle). Check first which layers the old dead's renderer draws (`client/OldDeadSkins`, the game's zombie model): if only the head has an outer (hat) layer, paint the harness on the base layer, and say in the PR which way it went.

Leave `eyes.png`, `eyes_baby.png` and `eyes_future.png` alone.

## Why they read washed out now (measured on master 24b6f14dd)

- **Everything fades to one colour.** Every cloth is mixed about halfway toward one dun grey-brown (`DUN`, `FADE = 0.5`, `PLACE_FADE`: pale 0.62, dried 0.58), so the robes of every land end up the same tan-grey.
- **Skin and cloth are the same brown.** The plain zombies' skin (`SKIN`, around 132,118,100) sits at the same lightness and hue as the faded robe, so face, hands and clothes merge. Average saturation per skin: plain 0.25, bloated 0.18, frostbitten 0.13, pale 0.10.
- **No light and shade.** `CLEAN = True` paints each material in one shade, and only side faces get 0.9x. There is no light top, mid sides and dark underside, so every part reads as a flat box.
- **Speckle noise the style guide forbids.** Earth is mixed into 12 to 37 percent of body and limb pixels at random, shins and hands are a bone and hole checkerboard, and 5 percent of head pixels get earth specks. This greys everything further and looks script-made.
- **Midtones only.** Most pixels sit between about 90 and 145 of 255 lightness; the only darks are the eye and nose holes and the only lights are bone.

## The three looks (previews: `reason-art/old-dead-look-previews/` in the project files; rough palette tests, not final art)

- **A. Clean contrast:** keep the idea (bone and parchment, faded villager robes, no green), but fade robes only a little so each land keeps its colour, make the skin a clearly lighter parchment than the cloth, give every part a top-lit ramp, and replace the speckle with a few clustered stains.
- **B. Grave green:** A, plus an olive grey-green cast on the plain and bloated skins so they read as undead at a glance, like vanilla's zombie does. Pale, dried and frostbitten keep their own skins.
- **C. Villager colours:** A, with the robes close to the villager's own full colours and only worn at the edges.

## Rules

- **Fix at the source.** Change `kingdoms/tools/gen_old_dead.py` and rerun it (`python3 -I kingdoms/tools/gen_old_dead.py`, needs Pillow), then rerun `gen_mutant_dead.py`. Don't hand-edit the PNGs.
- **Keep what the code depends on:** every file name, the counts (189 risen, 16 husks), 64x64, the UV layout, the seeds, `PLACES`, `PLACE_LANDS`, `STAGES` and `VARIANTS` (`RisenLooks.Place` in Java and `client/OldDeadSkins` must stay in step), and the eye sockets on the same pixels (`client/DeadEyes` glows them from `eyes.png`).
- **Keep the story:** villagers dead a very long time, in their land's robe and belt, a trade's apron, hat or collar now and then, bone at the hands and shins, three stages of rot, the five places (earth and moss, dried and split, swollen and silty, chalk-pale, rimed).
- **Reason look:** each material one ramp of 4 to 6 shades, top face the light end, sides the middle, underside one or two steps darker; under about 60 colours per sheet; no per-pixel jitter; stains, dirt, moss and rents as 2 to 4 pixel clusters; skin and cloth clearly apart in lightness.
- **Our own art:** nothing taken from the game's or any pack's textures.
- **Check:** `python3 tools/art_audit.py <changed pngs>` (mob skins are reported, not failed) and `python3 tools/pr_checks.py`. Put a before and after preview in the PR body (front and side of `plain/plains_0_0`, `plain/plains_1_1`, `plain/taiga_2_0`, `pale/plains_1_0`, `dried/desert_1_0`, `bloated/swamp_1_0`, `frostbitten/snow_1_0`, `husk_0`).
- **PR:** one PR from master with a change note `changes/kingdoms/<branch>.md` (see `changes/README.md`), no version bump. Never merge; Andy merges.

## Notes
- 2026-12-12 Andy picked look A (Clean contrast) and all six sets on the pick page; note: some should wear harness gear. Rough palette previews are in the Claude project files (reason-art/old-dead-look-previews); the measured faults are listed above.
- 2026-12-12 21:31 PR #3302 is merged into master; moved to Inbox/Done.
