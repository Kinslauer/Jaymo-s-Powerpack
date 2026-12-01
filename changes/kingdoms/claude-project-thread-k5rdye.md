# Saint's own art for Stegonaut, Atroxiia, Varasuchus and Ignivorus
- Leon Saint gave Andy permission to use Saint's Dragons' art with credit. Stegonaut, Atroxiia, Varasuchus and Ignivorus
  now wear Saint's own models, textures and animations (copied unchanged into `geckolib/*/entity/saints/` and
  `textures/entity/saints/` by `kingdoms/tools/import_saints_art.py`), in place of our stand-in models (removed) and,
  for Ignivorus, the Kintsugi wyvern.
- One renderer for all four (`SaintsDragonRenderer`, species in `SaintsArt`): Saint's model at our body's width
  (Stegonaut 1.0, Atroxiia 0.94, Varasuchus 0.89, Ignivorus 0.55), hides picked by its look from Saint's male, female
  and rare skins (void-kissed Varasuchus, crimson Ignivorus), Saint's glowing sheets over them in the dark, Saint's
  saddle sheet once saddled (Stegonaut, Atroxiia). The neck and head still turn where it looks, the jaw opens as it
  breathes and the neck lowers for a climbing rider. No sideways flip at death: Saint's death animation plays instead.
- Animations (`StegonautAnimations`, `AtroxiiaAnimations`, `VarasuchusAnimations`, new `IgnivorusAnimations`): Saint's
  walk, run, swim, sit (settling down first), stunned, hurt and die, idles opened by Saint's grumbles, taunts and sniffs,
  Varasuchus's upright stance as Saint's second stance, Ignivorus's flap kept in step with its wingbeat, glide, hover
  and landing. Every move plays Saint's matching move, sped up or slowed (0.75x to 2.5x) to last as long as our move
  does (`WindDragon.actionTicks`). Ignivorus is now a GeckoLib entity.
- Riders' seats and the mouth (breath, bite) moved to where Saint's models have them; Ignivorus's riders sit on its
  shoulders (Saint's seat on its head swings too far between flap and hover).
- Credits: `textures/entity/saints/CREDITS.txt`, `licenses/saints-dragons-MIT.txt`, `fabric.mod.json` contributors,
  and a pack page line in `docs/PackPage-Credits.md`. No Saint's Dragons sounds or unTied Games effects are used.
- Built (compileClientJava). Not played: moves mapped by name and by which bones each animation moves, not watched;
  seats worked out from Saint's passenger bone, not sat in. Hatchlings still use the adult model scaled down.
