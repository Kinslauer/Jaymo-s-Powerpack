# Box Crossbow (Tinkers)

A new Tinkers ranged tool built at the Tool Station: the box crossbow. It looks like the Tinkers crossbow but carries
a box magazine of 5 bolts. Right-clicking an empty crossbow loads the box from the pack (the first bolt into the
string, the rest into the box); each shot then feeds the next bolt from the box, so the string never goes slack until
the box is empty. It takes the same parts as the Tinkers crossbow (bow limb, bow grip, bowstring) and its materials
set its draw speed, velocity and accuracy the same way.

Hold-to-steady for muskets and arquebuses, and the armour-sundering heavy ball, are follow-up tasks (p2b, p2c).

Main classes: `BoxCrossbowItem`, `BoxCrossbow` (in `com.jaymospowers.tinkering.ranged`); new `ToolType.BOX_CROSSBOW`.

Not tested in game: the box-feeding behaviour, the Tinkers bench build, and how it looks in hand and in the inventory.
