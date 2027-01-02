# A scratch no longer fells someone at full health, and nobody is left unable to die or heal

A test player woke from a death with golden hearts that were no number at all. Nothing showed it, but from then on every blow, however small, took him from full health to dead on his feet ("left at no health without dying" in the log), and it was saved with him. Three villagers in the same test world had been saved with health that was no number: they could neither die of a blow nor be healed.

The likeliest way in is a last blow (giving up, an execution, `/kill`): it's as large as a number can be, and made any larger on its way it turns golden hearts into no number. Whoever then gets up again keeps them that way.

- Health and golden hearts are always a number now (`NumberedHealthMixin`, `NumberedHealthPlayerMixin`).
- Anyone already saved like that is mended as they load: no golden hearts, and full health if the health itself was lost.

Tests: `NumberedHealthTests`. In play: the same broken player, loaded into this build, took a small blow as a small blow. What first broke those four wasn't caught in the act.
