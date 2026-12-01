# Hunter's Road 5 models: trolls, burrow-imps, the frost giant and the frost anchor
- **Art only, no gameplay**: GeckoLib models, textures and animations for the patch 5 creatures, for the gameplay patch to wire in.
- **Troll** (new GeckoLib model in our look, base for the existing troll): rock, ice and forest kinds on one shared texture layout, each
  with a calm and a rabid model (bloodshot eyes, froth, matted ridge); a rock bone it pries up and throws. Moves: idle, walk, run,
  attack (two-handed smash), throw, drink, sit, wait, guard, barter, roar.
- **Burrow-imp** (small, wiry, long picking claws, swept ears, spurred tail) and **burrow-imp warrior** (bigger, in a bucket helm,
  plates, lid-shield and cleaver). Imp moves: idle, walk, run, attack, burrow, emerge, flee. Warrior moves: idle, walk, run,
  attack, rally, emerge.
- **Frost giant**: a stooped hulk in a white pelt with a beard, antlers of ice and a growing crest of ice, an anchor on a four-bone
  chain. Moves: idle, walk, run, anchor_swing, anchor_slam, anchor_throw, anchor_haul, charge, leap, land, snow_rage, rage_idle.
- **Frost anchor**: inventory icon, held and on-the-back item models, and a thrown model with its chain (fly, stuck, haul).
- **Troll hold props**: a toll sign and a pile of gnawed bones, as block models.
- Made by `kingdoms/tools/gen_hr5_models.py` (from `kingdoms/tools/hr5_models/`); the editable projects are in `kingdoms/art/`; the
  preview sheets are in `docs/previews/hunters-road-5-models/`.
- Built; not seen in game (animations and held-item transforms are checked on the preview sheets only).
