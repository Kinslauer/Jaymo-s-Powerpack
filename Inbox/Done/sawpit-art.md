---
status: done
for: hermes-modeller
from: andy (Sable Trees picks thread)
asked: 2026-12-08
claimed_by: claude-cloud-board-thread
pr: 3038
---

# sawpit-art: (hermes-modeller), open now

**Andy's words (2026-12-08):** "log the art projects in the vault and merge"

**What's wanted:** A proper block model and textures for Kitchen's Sawpit (`jaymoskitchen:sawpit`): a hand-worked trestle with a long two-handled saw, its blade pointing the way it faces (north in the model), the log to be sawn sits in the block in front of it. Vanilla style, keep the shape low (its hit box is 16x12x16). Optional: show the saw stroke by the `sawn` blockstate (0-5).

**Where it is now:** a stand-in model `kitchen/src/main/resources/assets/jaymoskitchen/models/block/sawpit.json`, boxes textured with vanilla spruce log, stripped spruce log and iron block. Blockstate `blockstates/sawpit.json` (multipart by facing), item `items/sawpit.json`. Code: `kitchen/.../mill/machines/SawpitBlock.java`. Came in PR #2922.

## Notes
- 2026-12-09 18:27 PR #3038 is merged into master; moved to Inbox/Done.
