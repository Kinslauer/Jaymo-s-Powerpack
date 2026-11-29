# Costume redo plan: every piece at uniform quality

Andy (2026-11-29), after the three uniforms and the Rig repaint (PR #2385, branch `ccr-c064377e-3a10eh`): "redo
everything in this manner". Scoped in that thread; another agent builds it. Build on top of #2385 (or after it merges).

## What "this manner" means (copy it from #2385)
The reference is `tools/gen_costume_uniforms.py` and what it writes (`client/costume/CostumeUniformMesh.java`, the
`*_primary|secondary|trim|fixed.png` sheets). Every piece gets the same treatment:
- **Its own layered cubes**: belts, pouches, cuffs, collars, plates, skirts and tails as separate boxes standing off
  the body, not paint on the skin boxes. Skirts that should swing are groups named `tail_front` / `tail_back` (Worn
  swings them from their rest angle). Box sizes are multiples of 0.5 px.
- **Twice the detail**: 128-unit UV space, 256 px sheets (2 texels per model pixel).
- **Four passes**: primary dye, secondary dye, trim colour (`design.trim()`), and an undyed `fixed` pass for leather,
  linen, mail, steel, brass and lenses. The generator writes only the passes a piece uses and emits the bit table.
- **Shading drawn on purpose, never random** (`docs/Vanilla-Style.md`): lit top row, shaded hem, folds, seams,
  stitching, bevels; one ramp per material; light from above.
- **Ideas only** from Powerborne (All Rights Reserved) and Assassin's Creed: no crests, insignia or house colours.
- Check each piece with `--preview` (draws it from the written sheets through the game's own face layout) before Java.

## Scope

### Cuts (24): each becomes its own mesh like the uniforms
Keep each one's idea (from `tools/gen_costume.py`'s docstrings). Add depth where it belongs:

| Cut | Keep | Add as cubes |
|---|---|---|
| bodysuit | clean suit, secondary gloves/boots/belt/side stripes | belt + buckle, flared glove cuffs, boot cuffs |
| armoured | secondary plates over a primary undersuit | chest plate, pauldrons (now pads), bracers, knee guards, greaves |
| robes | long robe, wide cuffs, sash, deep hem | bell sleeves, ankle-length skirt (tails + leg side panels), sash with hanging ends |
| coat | long coat over secondary shirt and trousers | lapels, collar stand, knee-length tails, cuffs, leather boots |
| ragged | torn sleeves and legs, holes, patches | hanging rag strips at the hems, rope belt, wrapped feet |
| webbed (web) | webbed suit, web gloves | wrist shooters (steel) |
| windswept (wind) | swept gusts, wrapped forearms, sash | wrap boxes on the forearms, long sash tails that swing |
| dense (gravity) | heavy plates, dark core ringed in primary | thick chest plate, big pauldrons, gauntlets, boots, a raised core with its ring |
| clockwork (chrono) | gear-toothed hems, clock face, back gear | dial box on the chest, thin gear disc on the back, brass fittings |
| bandolier (arsenal) | crossed bandoliers, pouches, belt, bracers, holster, boots | the bandoliers as box chains (like the old officer cross-belt), pouches, holster |
| resonant (resonance) | rings from the chest, waves round the limbs | chest emitter disc, arm bands, a raised collar |
| tidal (darktide) | waves, darker toward the feet | wave-hemmed tails, shoulder fins |
| ash_wraps (smoke) | strips wound with gaps, ragged ends | hanging strip ends |
| gi, wrap_gi, sleeveless_gi, weighted_gi (zfighter) | as now | sash knot and hanging ends, wristbands, weighted cuffs and chest straps (weighted) |
| battle_armour, padded_suit (zfighter) | as now (keep battle_armour generic, not a show's armour) | chest plate with core, pads, bracers, thigh guards, greaves; high collar, thick gloves and boots |
| carapace (xenoform) | segmented shell, ridges, spine | spine ridge boxes down the back, shoulder carapace |
| assassin | fitted robe, lapel, sash, bracers, mantle, tails | redo its existing extras at 2x; keep it distinct from the Order Robe |
| striped, harlequin, scaled (patterns) | as now | harlequin ruff collar; scaled shoulder plates |

Leave **thief** alone (eanncrod's CC BY 4.0 model and art).

### Head pieces (15): own meshes
half_mask, full_mask, hood, helmet (crest), goggles (raised lenses), web_mask, ash_veil, headband (knot and tails as
cubes), peaked_hood (brim and cowl), domino, masquerade, scarf (knot and tail), cowl, skull, visored. Leave
**thief_hood** alone.

### Capes (7): same geometry, new sheets
short 11, long 20, tattered 19, gale 22, tide 20, scalloped 20, trailing 26 (px). Keep `ClothCape.chain` and its 64x32
UV layout (one 10 x length x 1 box net at 0,0); paint 128x64 sheets. Keep the shaped hems (`SHAPED` in
`gen_costume.py`) and tattered holes, drawn as fixed shapes, not random. Outside on the north face, lining on the south.
Add trim and fixed passes (needs a `passes(Cape)` table and the cape draw in `CostumeClient` to loop passes).

### Suit editor kit (12 pieces) and plates
gloves (wraps, gloves, gauntlets), boots (wrapped, boots, greaves), belt (sash, belt, champion), helm (circlet,
battle_helm, visor), fins (small, swept, crest). Keep their boxes in `CostumeModels` and their 64x32 UV; paint at 2x;
add the fixed pass (`CostumeModels.channels` becomes generated, bit 8 = fixed, tint -1 in `kit`/`piece`/`renderHand`).
Plates: `plate/plate.png` repainted at 128x128 (still one greyscale sheet tinted per metal).

Out of scope: the emblem (player-drawn 16x16), the Costume Table block and the item icons (16px vanilla rules), the
Rig's Hail and Tinker suits (other artists' MIT armour; "Claude threads don't paint" there).

## Costumes tear, and break for good (Andy, 2026-11-29)
Andy: "in the same way armor gets dirty/rusts costumes being made primarily of fabric should rip with damage in
progressing stages, and they can break leaving nothing to repair, unlike armor. the dissappear on break does not cover
the rig."

What's there now (checked):
- **Armour** wears and breaks but stays on and is repaired at an anvil, never mid-fight (`core/ArmourWear` and its
  mixins). Dirt and rust show in stages painted into the texture (`core/wet/ArmourGrime`,
  `client/wet/ArmourGrimeTextures` with `rustStage`). Blows already sort into cut, thrust and blunt against padding,
  mail and plate (`Blows#meetArmour`).
- **A worn costume** has no durability. It's the `Costume.WORN` attachment (a `CostumeDesign`), not an item in an armour
  slot, and it also rides on the costume item, armour stands (`STAND`), corpses (`CORPSE_WORN`) and gifted villagers
  (`GiftedCostume`). Plates add armour points (`CostumePlates`, `CostumePlating`).
- **The Rig's** pieces are armour items with durability, repaired at an anvil with Rig Salvage (`rig/Rig`), so
  `ArmourWear` already covers them: they break, stay and get repaired. **Keep it that way: nothing below touches the
  Rig.**

To build:
1. **Wear on the costume.** An integrity value (1 to 0) kept with the worn costume and carried with it everywhere the
   design goes: taken off onto the item, hung on a stand, left on a corpse, worn by a gifted villager. A torn costume
   stays torn when it changes hands.
2. **What tears it.** Hits taken while wearing it, as armour wears: a cut tears most, a thrust less, a blunt blow
   least; fire and explosions tear it too. Plates take part of a blow on the slot they cover before the cloth does.
3. **Stages you can see.** Intact, then frayed (small rips at hems, elbows, knees, the shoulder seams), then torn (big
   rips, hanging flaps, skin showing through), then shredded. Drawn as fixed rip shapes, never random speckle
   (`docs/Vanilla-Style.md`). Suggested way: the generator writes one `<piece>_tears.png` per sheet, each texel holding
   the stage at which it rips (0 never). The client cuts each pass's texture to the worn stage and caches it, the way
   `ArmourGrimeTextures` paints grime in, and darkens a frayed rim round each hole. Skin shows through, so from the
   torn stage on `CostumeCover` stops hiding the skin under the parts that have holes.
4. **Breaking.** At 0 the cloth is gone: off the wearer and out of the world, nothing to repair. The same goes for a
   gifted villager's costume. **Its metal plates can drop** (Andy, 2026-11-29: "they can drop"): each fitted plate
   falls as its metal (the item `CostumePlates.Metal` was paid in), for the next costume.
5. **Mending before it breaks** (Andy, 2026-11-29: "either yourself at the table or at a tailor through talk"):
   - **At the Costume Table** yourself: a Mend action on the worn costume, costing string and wool by how torn it is.
   - **At a tailor, through talk**: ask a tailor villager to mend it for a fee, the way they already sew costumes and
     fit clothes (Kingdoms' `Tailors` for the fee and the ask, `TailorCostumes`; reached from Powers only through a
     compat class that checks Kingdoms is loaded).
   - Never mid-fight, the same rule as armour (`ArmourWear#refuseRepair`).
6. **A costume the symbiote takes becomes its suit** (Andy, 2026-11-29: "they can mend the suit, as it is now made of
   the organic material"; "it doesnt break, it becomes that user's suit when equipped on the wheel, their large suit
   should also adapt the colors"):
   - **Superseded (Andy, 2026-11-29, later):** not by the wheel. "It should adopt the style if you equip it after
     acquiring the symbiote, so the first encounter always involves it engulfing you, suit included. if you encounter it
     wearing a suit, it will first materialize as itself, then form bit by bit into your costume. commenting over time,
     the whole process taking about a minute." Built: a costume put on while bonded is taken at once
     (`Costume.adopt`); one worn when it bonds is taken over `Costume.ADOPT_TICKS` (`Costume.ADOPTING`, three lines on
     the way and one at the end), the costume forming over the goo body first, the head last (`CostumeClient.ADOPT`).
     Once taken it is the symbiote's own suit (`organic`): it **never breaks**, and its rips close while the suit is on.
   - **The big suit and tendrils** (Andy, later): "the suit and tendrils should take the secondary and trim colors,
     accenting an insignia in their color, but remaining mostly black or white respectively"; "the insignia should take
     whatever the player made for their costume and enlargen it across the chest, default web users or possessed mobs
     get nothing still". Andy picked the emblem mockup: **built** (`SymbioteEmblem`; the big body through
     `web_symbiote_hulk_chest.png`, tools/gen_symbiote_emblem_map.py). The big body's primary tint is gone.
   - **Only the black and white strains** (`WebSymbioteStrain.BLACK`, `WHITE`; Andy, 2026-11-29: "this is only for the
     white and black symbiotes, the red should no longer have a small suit, just utilizing tendrils, and the red body
     stays as is").
   - **The red strain changes too**: it no longer forms the small suit at all (not the plain suit, not a costume's
     shape), only its tendrils; a red host's costume stays cloth and tears and breaks like anyone's. **The red big body
     stays exactly as it is** (its own look, no costume colours). Find every place the small suit forms or is offered
     for a red host (the radial's suit toggle, `WebSuitGrowth`, `WebSymbioteLayer`, `WebSymbioteHand`, the suit-up
     poses, `WebSymbioteStrains.of(...) == RED` checks) and take the small suit out for red only.
   - Read `.claude/rules/symbiote.md` before touching `power/web` or `client/power/web`.

Lore: a `(new)` line in Lore.md's costume paragraphs for Andy to approve, for example "Cloth isn't mail: a costume
that has taken enough blows is rags, and rags are thrown away."

## Code that must change with it (found in #2385's thread)
1. **Generator**: split `tools/gen_costume_uniforms.py` into a package (core: shades, painters, `Cube`/`Group`,
   packing, painting, Java; then cuts, masks, capes, kit) driven by one script, run with `python3 -I` (insert the tools
   folder on `sys.path` yourself, as `gen_rig_frames.py` does). Rename the mesh class if it no longer holds only
   uniforms (and fix the references in `CostumeDesign`, `CostumeModels`, the change note).
2. **`gen_costume.py` must stop writing** suit, mask, cape and kit textures (same file names, it would overwrite the
   new sheets). It keeps the table, item, pattern and plate (or move the plate too). Its runs also rewrite
   `textures/item/costume.png`, which a later commit changed by hand: `git checkout` it after running.
3. **Delete `tools/costume_preview.py`** (it reads the old 64x64 assassin sheets); `--preview` replaces it.
4. **Bust over MCA bodies**: every generated cut needs a `bust` child on the body (6x3x3 at `BUST_X/Y/Z`, grow
   `SUIT_GROW`, `PartPose.ZERO`) painted from the torso's chest rows, so `Worn.bust` places it. The three uniforms in
   #2385 lack it too: add it there.
5. **Skin coverage** (`CostumeCover.coverage`): any sheet not 64 wide counts as covering every part. Ragged,
   ash_wraps, gi (bare hands), sleeveless_gi (bare arms) have openings: generate a per-cut coverage table (which base
   box is fully opaque) and have `CostumeCover.mark` / `markSkin` use it for generated cuts, or the openings show
   nothing.
6. **Gi wraps** (`KingdomsWraps`, `CostumeClient` line ~266): they draw Kingdoms' skin-layout texture over the gi's
   own model. Give the gi family a 64-UV skin-layout overlay model (the old `PlayerModel.createMesh` suit, grown past
   the new sleeves) in `CostumeModels.Set` for the wraps and their glow.
7. **Dead code to remove** once all cuts are generated: `CostumeModels.assassin()`, the armoured/dense/battle pads in
   `suit()`, the per-mask extras in `mask()` (helmet crest, peaked hood brim and cowl), and the constants only they use.
   Keep `thief()`.
8. **Never reorder** `Cut`, `Mask`, `Cape`: saved designs and the network use ordinals and names.
9. `CostumeModels.emblemLift` per cut, wherever a cut puts a plate or panel over the chest.

## Checks before the PR
- `bash gradlew build` (JDK 25; in a cloud session the Maven Central mirror in `~/.gradle/init.d`, per AI-HANDBOOK).
- `python3 tools/pr_checks.py` after committing.
- `--preview` sheet of every cut and mask, wide and slim, front, side and back; look at each.
- A change note `changes/powers/<branch>.md` (no version numbers). Not played: say so, and list what wasn't seen
  (MCA bodies, slim arms, first person, armour stands, corpses, gifted villagers).

## Suggested tracks (one commit each)
1. Generator package and framework (bust, coverage table, gi wraps overlay, cape and kit passes in Java), with the
   three uniforms moved over unchanged but for the bust.
2. The plain cuts: bodysuit, armoured, robes, coat, ragged, assassin, striped, harlequin, scaled.
3. The power cuts: webbed, windswept, dense, clockwork, bandolier, resonant, tidal, ash_wraps, carapace, the gi family,
   battle_armour, padded_suit.
4. The 15 head pieces.
5. Capes, kit and plates; remove the dead code and the old writers from `gen_costume.py`.
6. Tearing and breaking (the section above): wear, the tear masks in the generator, the client's staged textures,
   breaking, mending. Not the Rig.
