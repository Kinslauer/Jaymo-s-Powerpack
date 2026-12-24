# the Aether Dragon - a feathered sky dragon over the Aether
- **The Aether Dragon** (`AetherDragon`, `jaymoskingdoms:aether_dragon`): a white-plumed dragon with blue-feathered wings,
  a gold crest and whiskers, drawn with the Aether Dragon mod's own model, skin and animations (hp12138, its CurseForge
  listing dedicated to the public domain; credits in `kingdoms/art/aether_dragon-CREDITS.md`). Everything it does is ours.
- It turns up flying over the Aether like Aetherion (Andy: "it should fly around the Aether"): each player there is weighed
  about once an hour for a dragon, now shared Aetherion 4, the Aether Dragon 4, Notus 2, Boreas 2, Zephyrus 2. It leaves
  players be until one hurts it; it can be tamed (golden apples are its favourite, the Divine-born bond twice as fast),
  saddled and ridden like the other dragons.
- Its fight, besides the swoop, hover and tail sweep every dragon has: a **gale breath** (20 blocks of wind that hurts a
  little and hurls back whatever it catches; R when ridden), a **feather volley** (blade-feathers at up to five foes in
  sight, 8 each), and below 60% health **thunder marks** (rings on the ground under its foes, then a bolt on each a moment
  later, 13 and a throw; no real lightning, nothing burns). On the ground its bite is a claw swipe. No block is touched.
- Animations used: idle, walk, fly (beat follows its wingbeat, slowed for a glide), hover, landing, claw left and right,
  feathers, thunder, tail spin. The renderer adds head look, climb pitch, the breath jaw, the saddle when saddled and the
  boarding pose (`AetherDragonRenderer`).
- `kingdoms/tools/gen_aether_dragon.py` turns the mod's GeckoLib files into `kingdoms/art/aether_dragon.bbmodel` (all 26
  animations kept for later moves) and writes the spawn egg; `tools/bbmodel_geckolib.py` writes the game's files.
- `/kingdom dragon aether [tame]` (operators). Loot: leather, bone, feathers, amethyst, gold, diamonds. Added to the
  bosses, saddle and Horseman tags.
- Cost: 145 cubes and 103 bones a dragon, about Aetherion's; at most one wild dragon near a player. Its moves' effects
  are a few typed Fx calls every few ticks while they play.
- Built by CI only (no local build here); not played. Its seat, mouth and hitbox are set from the model's numbers and
  haven't been seen in game.
