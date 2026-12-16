# Severed heads go into your pack as head items
- A sneak + quick tap of right-click on a severed head lying on the ground tucks it into your pack. Sneak + hold still lifts it with the bar, and a plain right-click still grabs it by the hair.
- A player's head becomes their own player head. A zombie's, skeleton's, wither skeleton's, creeper's, piglin's or dragon's becomes the game's own skull. A person's head (a villager, MCA's villagers, an illager, a witch, Kingdoms' folk) becomes a head drawn the way they looked, in the hand, on a shelf or frame, set down as a block, or worn. Each is named for whose it was.
- The item remembers whose head it is (`head_of`, and the profile's id), so it proves a death to anyone who asked for one. A keepsake can be lied with, but a head can't be faked.
- Beasts' heads and limbs stay things on the ground to carry, and a head nailed to a wall stays up.
- Classes: `SeveredPart.asItem`, `Carry.stow` (a tap in `Carry.lifts`), and `McaPlayerHeads` (the look rides in the head's profile, under the property `jaymospowers_look`).
- Built; not played.
