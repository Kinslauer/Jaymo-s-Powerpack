# Spears held long and couched again, with KSPACK on
- **Held spear model** (`client/mixin/SpearHeldModelMixin`, `assets/jaymospowers/items/held/<x>_spear.json`): Andy's
  clips (2026-12-07) showed the spear "still broken" in first person: short, and couched point-backwards. KSPACK (on
  for Tiered Shields' textures) replaces the item definitions of all seven of the game's spears, and an untrimmed spear
  falls back to its flat inventory icon in every view, so the long in-hand model was never drawn and the first-person
  couch, worked out for that model, laid the icon the wrong way round. In hand, on the body and anywhere else but the
  inventory, the ground, a frame or a shelf, a spear now reads our own definition, which draws the game's long in-hand
  model; the inventory keeps KSPACK's trims. The hand-swap dip reads it too, so it keeps the long spear's scale.
- Spear part built; not played.
- **Foes stuck waiting their turn** (`combat/Crowds`): a foe waiting its turn round a player carries a tag that is saved
  with it, but the list of who is waiting lives only while it stays loaded. One that was waiting when its chunk unloaded
  or the server stopped came back still tagged with nothing to clear it: it never struck again, and an MCA villager's
  whole brain stayed paused (Kingdoms' turns). Any mob loaded in now has the tag cleared unless it is really waiting.
  Found while looking into Andy's clips of folk who wouldn't attack (2026-12-07); not proven to be what he hit (none of
  the Deck's saved mobs carried the tag afterwards). Built; not played.
