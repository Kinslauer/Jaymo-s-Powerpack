# Mohknee shields and riveted hide (otherworld-1: mk-shields, mk-hide)
- **Red iron shield** (`MohkneeGear`, Andy's pick 2026-12-05): a wooden shield with a red iron rim. A vanilla shield's
  block and raise delay, 400 durability (vanilla 336), mended with a red iron or plain iron ingot
  (`red_iron_materials`). Crafted from 5 planks, 1 leather and 1 red iron ingot (shield shape, ingot at the bottom).
  Mohknee camp raiders carry one in 3 (instead of the plain shield they may already have, worn by up to half its
  durability), the chief always. Drawn by `RedIronShieldRenderer`, the shield's own model in a red-streaked texture
  (no banner or trim on it).
- **Riveted hide** (`MohkneeGear`): cap, coat, leggings and boots in hide with red iron rivets, between leather and
  chain: defence 1/4/3/1 (leather 1/3/2/1, chain 2/5/4/1), durability multiplier 10 (leather 5, chain 15),
  enchantability 13. Each is 3 to 7 leather and 1 red iron ingot; mended with leather or a red iron ingot
  (`riveted_hide_repairs`). A second layer of marks is dyeable: ochre when undyed, and on a Mohknee raider the colour of
  its tribe's banner. A player can dye their own like leather. Mohknee barbarians now wear the coat and leggings
  (and the cap one in 3) in place of the plain leather jerkin and leggings; the chief keeps his furs and red iron plate.
  The barbarian camp disguise (`Barbarians.inCampDress`) accepts the hide pieces as it does leather.
- Art from `tools/gen_red_ironstone.py` (vanilla's shield and leather art, the streak and rivets; rerun with a 26.3
  jar). The pillager band's jerkin is still plain leather.
- Built; not booted or played. Not checked in game: how the shield, hide and marks look worn by a raider and in hand,
  the shield's raise and block on a Mohknee raider, the dyeing of the hide at a crafting grid, the creative tab order.
