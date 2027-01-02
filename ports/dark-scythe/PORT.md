# Dark Scythe (Suit of Death) for 26.3 Fabric (Jaymo's Powers port)

Source: Dark Scythe 3.1.0 (Forge 1.20.1) by froud228567 (WOPE),
https://www.curseforge.com/minecraft/mc-mods/dark-scythe, with the parts of the same author's Armor Rebalance 2.3.4
(NeoForge 1.21.1) that its fighting stands on. All rights reserved by froud228567; used with their permission, with
credit (`licenses/dark-scythe/PERMISSION.md`, `licenses/armor-rebalance/PERMISSION.md`). One jar, one mod id:
`darkscythe`.

| Package | What it is |
|---|---|
| `com.wope.darkscythe` | the scythe, its four powers, souls, the suit, the risen and the giant |
| `com.wope.armorrebalance` | the fighting: blows, kick, somersault, slide, skills, and how bodies, weapons and suits are drawn |
| `src/gametest` | `gradlew runClientGameTest`: starts the game with it and films it (the PR check does this) |

## What it does
- **Scythe:** three blows, one on the run, one out of a jump and a held one. Right click dashes. A skull burns over whoever has a
  third of their life left.
- **Powers** (R, G, V, and C for the great one): the throw, the shade, the hands and the risen, the giant.
- **Suit of Death:** souls of the killed, monsters that leave you be, villagers that run.
- **Empty hands in the suit, or with the scythe out:** jab, cross, hook and kick, a flying kick on the run, a somersault
  from a second jump and a slide from a sneak on the run.

## What changed from the original
- **Own view rebuilt** (Andy: "their first person view is lacking"). One's own legs are drawn in the kick, the flying kick,
  the somersault and the slide, with knees that bend (`Legs`); hands have poses of their own for all of them; the eye leans
  back with a kick, goes along with a blow, dips on a somersault and comes near the ground on a slide (`Hands.feels`). The
  scythe's overhead blow, plunge and landing have views of their own too. In `config/darkscythe.properties`, `view_tumbles`
  turns the eye all the way round with the somersault.
- **Drawing:** 26.3 gathers what to draw first and draws it later, so everything goes through `Buffers`, which keeps corners
  already in place. What a body needs is noted with its render state (`Stood`). The light that is added to what is behind it
  uses the game's energy swirl with pictures darkened where they are see-through (`textures/fx/light`).
- **Left out:** roll and dodge, stamina, and shields, bows, axes and spears of Armor Rebalance (the pack has its own); health bars;
  recipes (Andy: not craftable); hints on the screen; the advancements.
- **Keys** are the pack's ability keys: while the scythe's powers are there, other things on the same key keep still.
- **Peace:** bosses fear no death (`darkscythe:fears_no_death`).

## Settings
`config/darkscythe.properties`. `moves_for_everyone` (off): the kick, somersault and slide without the scythe or the suit.
