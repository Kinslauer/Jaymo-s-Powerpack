# Spears held long and couched again, with KSPACK on
- **Held spear model** (`client/mixin/SpearHeldModelMixin`, `assets/jaymospowers/items/held/<x>_spear.json`): Andy's
  clips (2026-12-07) showed the spear "still broken" in first person: short, and couched point-backwards. KSPACK (on
  for Tiered Shields' textures) replaces the item definitions of all seven of the game's spears, and an untrimmed spear
  falls back to its flat inventory icon in every view, so the long in-hand model was never drawn and the first-person
  couch, worked out for that model, laid the icon the wrong way round. In hand, on the body and anywhere else but the
  inventory, the ground, a frame or a shelf, a spear now reads our own definition, which draws the game's long in-hand
  model; the inventory keeps KSPACK's trims. The hand-swap dip reads it too, so it keeps the long spear's scale.
- Spear part of draft PR #2890, moved onto master on its own. Built; not played.
