# Pick how your nanite suit looks

- **Suit look.** The Nanites screen has a new section, and everyone sees what you pick:
  - Plates: Layered (the usual), Sleek, Heavy, Scales or Symbiote.
  - Chest light: core, ring, triangle, star, bar or none. Eyes: slits, big, band, angry or T-visor.
  - Pattern in your lights' color: circuits, stripes or chevrons.
  - Cape: short, long or split. It folds away while an elytra, a backpack, the back legs or an Octo Core needs your back.
  - Companion: an orb, a ring or a cube floating by your shoulder.
  - Glider wings: swept, bat, bird or jet. A new pick reshapes them in the air.
- **Any color.** 216 colors more for the plates and the lights, picked from a grid.
- **Forms made of the suit.** Change while suited up and the swarm, bridge, glider, boat and the rest are made of your suit's plates
  instead of your skin, with your suit's light running through the swarm and along the bridge.
- Your own lights are now called Amethyst on that screen, not "Nanite cyan".
- Wild nanites still dress their host themselves: only the cape, companion and wings are yours to pick then.
- Technical: new `Looks`, `LookPick`, `ColorPickerScreen`, `NaniteCape`, `NaniteCompanion`, `SuitFit` and `RigNanoSheets`. Ported from Nanotech
  Body (MIT), except for how the layered plates show the picks, which is ours. Three game tests cover the picks being kept and sent, and the
  repainted plates were checked as flat pictures. None of it was seen on a body in a game.
