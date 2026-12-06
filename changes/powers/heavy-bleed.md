# Heavy bleeding and the windlass
- **Heavy bleed** (Andy: "a new injury called a heavy bleed modeled after tarkov"): a cut can bleed heavily. It takes
  2 to 4 dressings to stem, more the harder the blow (one more per 5 health it took), and drains 1.25 to 1.75 health
  every 4 s by the same count (a plain cut: 0.5). It clots by itself only as slowly as a stump crusts over (90 s), so
  left alone it can kill. Struck again, it gets one dressing worse.
- **Rare from ordinary weapons**: only a cut that took 6+ health from a part can be heavy, at 5% plus 4% a point past
  6 (most 30%). **Heavy, barbed and spiked weapons rend**: greatswords, polearms, war/battle/double axes,
  executioner's blades, barbed, serrated, jagged and spiked weapons, morning stars, harpoons, broadheads and
  swallowtail heads. From 3 health, at 25% plus 5% a point (most 60%). A spiked club or morning star opens cuts even
  though it's blunt. A datapack can add weapons to the item tag `jaymospowers:rending`.
- **Treating it**: a bandage, rag, clean rag, grass bandage or yarrow takes one layer off (the whole dressing goes into
  it, and it can go on over a dressing still healing); needle and thread takes two; the last layer stops it and dresses
  it as usual. A hot blade (cautery) closes it at once, as before. Villagers' tending, the fight-pit attendant and
  healing magic stop it outright.
- **Windlass** (new medicine item: a linen bandage and a stick, shapeless): a strip of linen twisted tight round an arm,
  leg, foot or wing. It stops that limb's bleeding at once, however heavy, a stump's too, and pinches for 1. Not the
  head or body. On yourself, use opens the body screen; on another, hold use as with any medicine.
- **Shown**: an overlay warning when it opens ("bleeding heavily! It'll take N dressings..."), a Heavy Bleeding effect
  icon beside Bleeding (its level the parts bleeding heavily), "Bleeding heavily (N more dressings)" on the body screen
  with a bigger, brighter mark, and the windlass in JEI's medicine pages.
- Classes: `Bleeding` (`HEAVY`, `rends`, `stem`, `pack`, `windlass`), `Treatment` (`Remedy.WINDLASS`), `MedicineItems`,
  `WoundSigns`, client `BodyScreen`, `MedicineJei`.
- Built (compileJava, compileClientJava); not played. The downed still bleed out on Downed's own clock, heavy or not.
