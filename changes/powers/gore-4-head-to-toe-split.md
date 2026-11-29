# Gore 4: a body split head to toe
- **Split down the middle**: a hard overhead chop from an axe or a greatsword (16 damage or more, the same weapons and
  force as cutting someone in half at the waist) can now cleave a body from the crown down, at a low chance (1 in 20,
  1 in 8 on zombies; Grim Hand, Rubber-folk and small bodies raise it, a helmet lowers it). A player's chop has to land
  on the head, or on someone lying down; a mob's can land anywhere. A strong power cut can do it too (12 damage or
  more): the Darktide katana's Crescent slash and the symbiote's Scythe and Axe blows. The Frost Beam never cuts.
- **What you see**: one half, its arm, its leg and half the head and trunk, topples away, and the body keeps the other
  half. Both are cut clean down the middle, the skin cut with them, and show the meat and organs of the cut face
  (Gore 2's cross-section, at every blood setting but Off). The body falls where it stood, as a corpse with Jaymo's
  Kitchen. With Streamer safe on, bodies are drawn whole as before.
- **The rules**: it's a gib, so the body is dead and never downed. Players are split only once they're down. A player
  split in two comes back with only the limbs they'd lost before it. Stoneborn are never split. Bosses are spared (they
  take the damage only) unless `gore_bosses=true` is set in `config/jaymospowers-server.properties` (off by default).
  Rubber-folk go down instead and mend with a swallow, as from a halving: the half comes back with its arm or its leg.
  Held items in the lost hand and all worn armour fall.
- GeckoLib mobs (a Kingdoms Imp) can't be cut down the middle: their half is drawn as just its arm and leg, and the
  body keeps its whole head and trunk.
- Classes: `Dismember` (`splitHeadToToe`, `RIGHT_SIDE`/`LEFT_SIDE`), `Downed`, `Wounds`, `SeveredPart`,
  `ZFighterRealism` (`gore_bosses`), new client `Halves`, `Dismembered` (cut faces down the trunk and head).
- Built; not played.
