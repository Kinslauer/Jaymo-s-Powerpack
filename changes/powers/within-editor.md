# the Within: weapon rack and string editor
- **Strings are set only in the Within** (Andy's picks): the character menu's Strings and Styles tab now only shows each string; the server refuses a string pick outside the realm (`combat.StringPicks`).
- **Weapon rack** (`core.within.WithinRack`, block `within_rack`): a dark oak rack stands in each realm, with every weapon kind you've held this life and your bare-handed strings hung on its pegs. Use a weapon on it to open the editor for that kind.
- **String editor** (`client.combat.WithinEditorScreen`, server `core.within.WithinEditor`), four pages:
  - **String**: the four blows laid out like a compass round your own figure, which acts out the blow picked or the move under the mouse. A moves list of only the moves you've learnt; click a blow, then a move. Each blow has a right or left version (the clip mirrored). Between blows a mark says whether the link is clean (the foot a blow ends on is the one the next starts from) or a reset. Shadowbox plays the string in the realm, swings at nothing.
  - **Footings**: the Footings stance's four footings, each with its own moves and where each leaves you, a step to a footing without a blow, and a shadowbox of the path. Works through `core.within.FootingsLink`; until the Footings engine connects, the page says it isn't in yet.
  - **Stance**: pick your one stance ability (`combat.StanceAbility`).
  - **Executions**: for the weapon's kind, the finisher when a guard breaks (or at random) and the Killing Cleave's kill, where there's a choice (`core.finisher.ExecutionPicks`; `Finishers.standingPool`/`cleaveKind` split out for it).
- `compat.BetterCombatClash.shadow`/`move`, `client.compat.BetterCombatClashClient.preview`: a swing played at nothing, a move's data by attack, the editor's figure preview.
- Built by the PR checks; not played.
