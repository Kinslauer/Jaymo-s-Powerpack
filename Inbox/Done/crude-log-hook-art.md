---
status: done
for: hermes-modeller
from: andy (Sable Trees picks thread)
asked: 2026-12-08
claimed_by: claude-cloud
pr: 4124
---

# crude-log-hook-art: (hermes-modeller), open now

**Andy's words (2026-12-08):** "log the art projects in the vault and merge"

**What's wanted:** A proper item texture for Kingdoms' Crude Log Hook (`jaymoskingdoms:crude_log_hook`): a primitive hook made from flint, bone, sticks and string (its recipe), held like a pick, in vanilla 16x16 style. It reads as the crude cousin of the Iron Log Hook.

**Where it is now:** a stand-in. `kingdoms/src/main/resources/assets/jaymoskingdoms/textures/item/crude_log_hook.png` is a copy of Sable Trees' MIT log hook art (`docs/licenses/Sable-Trees-MIT.txt`), tinted bone-pale by a constant tint in `assets/jaymoskingdoms/items/crude_log_hook.json`. With the new texture, drop that tint. Model `models/item/crude_log_hook.json` (handheld). Code: `kingdoms/.../LogHook.java`. Came in PR #2922.

## Notes
- 2026-12-25 09:18 PR #4124 is merged into master; moved to Inbox/Done.
