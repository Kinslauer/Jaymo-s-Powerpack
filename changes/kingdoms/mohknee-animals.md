# Mohknee's animals: monkeys at the stall, cranes on a nest, boar in the paddy

- **Snow monkeys rob market stalls.** By day a hungry one within 14 blocks of a town's stall takes one piece of fruit, veg or bread out of its basket or barrel (or out of the town's stores, if the stall's own is empty), runs off with it in its hand and eats it out of the way. One villager who sees it shouts and gives chase.
  - Hit it, sprint at it, or let the villager catch it, and it drops what it took and keeps off the stalls for two minutes.
  - Feed one by hand and the whole troop leaves stalls and fields alone for a day.
- **Cranes nest.** After a pair's dance (spring only, where there are seasons) they build a nest on a paddy's bank and lay one or two eggs. They take turns on it, and it only comes on while one is there: about a day to hatch. Brown chicks follow their parents and are grown in two days.
  - Break a nest with eggs in it and the pair cry out, run, and don't build again for three days. Shears or silk touch take a nest up whole.
  - No nest within 8 blocks of another, and none where 8 cranes already live within 32 blocks.
- **Wild boar come out of the woods at night** to a blossom village's or town's fields within 48 blocks, root up four plants each, and go home. They stay away for two nights after.
  - A lamp by a field keeps them off (block light 10 or more). So does a fence.
  - Out at the fields they leave the villagers alone unless one hits them. They still charge a player who comes within 8 blocks.
  - By day the villagers plant again what was dug up. It is saved, so a field is set right however long after.
- Classes: `Paddies`, `StallRaids`, `CraneNest` (new), `SnowMonkey`, `Crane`, `WildBoar`, `HeapedNest` (now public), `CreatureRenderer` (snow monkeys show what they hold).
- Art: the nest and its eggs use Primal's nest and eagle egg models and textures, already in the pack. The chick's sheet is our crane's, recoloured.
- Cost: no new particles that last, and no block entities. A boar looks for a field every 10 seconds, at night only, and skips chunk sections with no crop in them. The replanting check runs once a second and does nothing when nothing is dug up. Not measured.
- Not tested: not seen in the game. Frame and tick cost weren't measured, and it wasn't tried in low-end mode or on the Deck.
