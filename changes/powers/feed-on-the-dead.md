# drink from a corpse's wounds, and eat a severed limb
- Andy, 2026-12-27: "i need to have the ability to drink from corpses, as their wounds will bleed, or they can cut a limb off and eat that".
- **Drinking**: sneak and hold the interact key (X) on a dead body with an open wound. A gulp a second, kneeling, a man's body about six
  gulps. It comes out of the blood that body still holds and then the pool beside it, the same blood a vampire laps and a blood sorcerer
  draws, so a body drunk dry has none left for them. It goes pale as it empties, and its stumps spurt the weaker. X without sneaking
  still searches the body.
- **Wounds**: a body that died without one bleeds once it's cut with a blade, claw or point, or has a part cut off it. It bleeds once:
  not again after it's empty, nor if it was bled on a hook, burned, or has rotted.
- **Eating**: sneak and press the interact key on a severed head or limb, lying there or in your hand. Three bites a limb, four a head. X
  without sneaking still picks it up. Limbs are cut off as before (search the body, pick the limb, hold right-click with a blade or axe).
- **Who it's good for**: the Wroth-born and vampires are fed and watered by it with no harm. Anyone else gets less food from it, and nausea and
  hunger, less each time, sharing the count the Wroth's cisterns already kept (a dozen mouthfuls and they're used to it).
- A player's body can be drunk from too. Nothing on it is touched, and limbs still can't be cut off it.
- Code: `core/FeedOnDead`, its hooks in `InteractShare`, `BleedOut`, `CorpseArteries`, `WoundMarks`, `SeveredPart#flesh` and
  `WrothBlood#offTheDead`. Kingdoms adds its vampires (`OWN`) and hears of each mouthful (`SEEN`).
- Game tests: `FeedOnDeadTests`. Not played: the prompts, the pose and how it feels to hold the key weren't seen.
