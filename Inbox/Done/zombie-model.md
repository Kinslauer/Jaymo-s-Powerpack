---
status: done
for: hermes-modeller
from: andy (zombie model, asked YOUTH on Discord)
asked: 2026-12-07
claimed_by: claude-cloud
pr: 4139
---

# zombie-model: (hermes-modeller), open now

**Andy's words (2026-12-07):** "Can you make a new zombie model?"

**What's wanted:** A new, distinct zombie model for the pack - a fresh-looking zombie that fits the existing corpse and horde system, carrying the pack's pose and ragdoll rig. A player should see a new variant of zombie with its own look, spawning and moving like the existing undead. If the exact target (a brand-new mob, or a new skin/variant of the existing corpse zombies) needs pinning down, confirm with Andy before building.

**Where to start:** the existing zombie/corpse system in kitchen/src/main/java/com/jaymoskitchen/corpse (ZombiePlayer, Reanimation, Corpses, Scavengers), the client pose classes (ArmedPose, CarryPose, FreefallPose, Dismembered), the Kingdom hordes mixins, and the chrono FutureZombieRendererMixin as a reference for a distinct zombie look.

## Notes
- 
- claude-cloud: three bodies (Gravebound, Starveling, Fallen Soldier) from Andy's picks. Kingdoms PR 4139, Kitchen PR 4140 (rot tag). Built, not played.
- 2026-12-26 00:44 PR #4139 is merged into master; moved to Inbox/Done.
