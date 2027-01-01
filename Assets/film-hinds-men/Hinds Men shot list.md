# The Hind's Men: shot list for the real game

**Never run.** Nothing here has been tried in Minecraft. The cameras are copied from the drawn film, so a take should frame the way the drawing does; expect to nudge them.

Every position is measured from one spot you pick: the middle of the yard at foot height, sea to the north. The exact numbers for each camera are in `shots/`, one file a shot.

| Shot | What it shows | Drawn shot it copies | Length | Watch for |
|---|---|---|---|---|
| L01 | The bell at night, the keeper alone | s01 | 6 s | Nobody else in the yard. |
| L02 | Nine at the gate | s04 | 6 s | They walk in by themselves. Stop the take before the first one reaches the keeper. |
| L03 | He draws the blade of dark water | s03b | 4 s | X with empty hands. cmd clear empties his hands: use the film character, never your own. |
| L04 | The captain is parried | s05 | 5 s | Needs the driver: the guard only parries in its first 8 ticks. Without it, take the FightHind line out and press F by hand as he swings. |
| L05 | Crescent | s06 | 4 s | G. |
| L06 | Undertow, seen from above | s07a | 3 s | R. He goes under in front of the harpooner and comes up past them. |
| L07 | Black Tide, at the lens | s08 | 5 s | V. |
| L08 | His shadow stands up | s11 | 7 s | The game has no body lying there: the shadow rises from the living player. Start the cut on the burst of ink. |
| L09 | Maelstrom closes over the yard | s13 | 7 s | C held half a second with Flourish near full. Still a shade from L08: film straight after it. |
| L10 | Nine strokes | s15 | 16 s | Each stroke is a real ring of the bell. The blow that lays a man down is a command in the keeper's name, so he really gains that man's shadow. Film it again from the cameras in the shot list for the cutaways. |
| L11 | The water falls | s16 | 4 s | Holding C again ends the Maelstrom early. |
| L12 | First light | s17 | 7 s | The dead will not lie in rows by themselves. Film right after L10 if their bodies are still there, or leave them out. |
| L13 | Nine shadows taken in | s19 | 6 s | Shift+C as a shade with at least 3 shadows held. Needs the shadows from L10, so film it in the same sitting. |
| L14 | Morning, one more stroke | s21 | 9 s | Same camera path as L01, run backwards. |

## Extra cameras for the nine strokes

L10 is filmed in one go, then again from these, so the cuts land on the strokes. Replace its `cam` line, and take out its `path` line.

| Camera | Eye, then what it looks at | Lens |
|---|---|---|
| The ringer, low | `{1.35,1.35,-1.1} {2.95,2.45,3.0}` | `fov 44` |
| Straight down through the water | `{1.16,10.53,-2.2} {0.9,1.0,-2.35}` | `fov 48` |
| Over his shoulder, for the captain | `{4.05,2.4,4.75} {2.6,1.75,1.3}` | `fov 42` |

## Left out of the real shoot, and why

- **Nine rising from a glowing sea**: drowned can't be told to walk up out of the water on cue. Film the gate (L02) instead.
- **The harpoon through the keeper, the fall, the hat rolling**: no such moment in the game.
- **The dead turning to look at the shade**: they only ever look at whoever they're hunting.
- **The sun burning the shade**: real, but it takes 10 seconds of sun before it starts and the shade can really die of it. Film it last, if at all.
- **The hat picked up**: no such animation.

## Helps that are film-only

The blow that lays each man down is a command given in the keeper's name; Flourish and waits are topped up; the men in L06, L09 and L10 are held still; the keeper can't go hungry or thirsty; storms and stray mobs are off.
