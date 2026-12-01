---
status: done
for: claude
from: andy
asked: 2026-11-30
claimed_by: claude-thread
pr: 2523
---

# Evenfall 2: the drift (slow fall in the sky)

**Andy's words (2026-11-30):** "i like the cloud layer and slow falling." Answer: "drift no potion".

**What's wanted:** docs/Evenfall-Picks-Plan.md, "Patch 2: The drift (Powers)". Falling with open air below in the Aether and Cloud Sea bands (and the Aether as its own dimension) eases to a slow drift, with no effect or icon and no fall damage. Add wind and a gentle sway in `CloudSeaWind`, no FOV change. In an unstacked Aether, a fall under the islands puts you back on your last safe ground. Patch 4 (Halcyon) relies on this.

Suggested owns: new `src/main/java/com/jaymospowers/aether/cloudsea/SkyDrift.java`, `src/client/java/com/jaymospowers/client/aether/CloudSeaWind.java`.

## Notes
- 2026-12-01 15:49 PR #2523 is merged into master; moved to Inbox/Done.
