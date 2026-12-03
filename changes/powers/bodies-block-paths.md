# carried bodies drip, and heaps of bodies are vaulted
- **Carried bodies drip** (Andy: "the blood smear would be far less trackable if they are held rather than dragged"): a bleeding body carried in someone's arms, downed or dead (a carcass with blood left in it), lets a faint drop fall every 3 blocks instead of a streak. A hound or a hunter smells a faint drop only from 4 blocks or nearer, so it can follow the drops only once it's close to them. A drop that falls into a pool already there is that pool, as easy to smell as before.
- **Vaulting bodies**: the parkour vault now sees a heap of dead bodies or a big one (Jaymo's Kitchen's bodies now block the way) as something to vault, like a fence. A lone body lying flat is stepped over instead.
- **Scene knock-out**: `Mortality.sceneOut` puts a player out cold for a set time with a line on the black and no mashing, for Jaymo's Kingdoms' captors slapping an unruly captive senseless.
- Needs the Kitchen and Kingdoms from this same change for the vault and the slap.
- Classes: `core/blood/BloodSmears` (drips), `core/blood/BloodTrail` (`drip`, `scented`), `core/blood/BloodTracking`, `freerun/Freerun` (`vaultHeight`), `power/web/KitchenCompat` (`vaultableBody`, `carriedCorpse` public), `core/wounds/Mortality` (`sceneOut`).
- Built; not played.
