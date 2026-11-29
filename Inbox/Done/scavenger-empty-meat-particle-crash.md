---
status: done
for: claude
claimed_by: 
from: andy
asked: 2026-11-28
suggested_owns:
  - kitchen/src/main/java/com/jaymoskitchen/corpse/Scavengers.java
  - changes/kitchen/scavenger-empty-meat-particle-crash.md
pr: 2393
---

# Scavenger empty meat particle crashes the server

The Deck server crashed while ticking a scavenger at 7:17 PM on 2026-11-28. Fix the empty-item particle path so finishing or interrupting a meal cannot crash the server.

## Evidence

Preserved on the PC in `.tmp/deck-crash-watch/2026-11-28_191727/`:

- `crash-2026-11-28_19.17.27-server.txt`
- `2026-11-28-4.log.gz` (the crashed run)
- `latest.log` (the restarted server)

Crash root, Kitchen 0.7.19 on Powers 0.28.64 / Kingdoms 0.14.32:

```text
Description: Ticking entity
java.lang.IllegalStateException: Item must be non-empty
    at net.minecraft.world.item.ItemStackTemplate.<init>(ItemStackTemplate.java:68)
    at net.minecraft.world.item.ItemStackTemplate.<init>(ItemStackTemplate.java:55)
    at net.minecraft.core.particles.ItemParticleOption.<init>(ItemParticleOption.java:22)
    at com.jaymoskitchen.corpse.Scavengers$EatMeatGoal.tick(Scavengers.java:937)
```

The server was restarted and is running again; this task is the code fix, not a deploy.

## What's wanted

- Inspect the whole eat/finish/cancel path, not only the reported line. Guard every particle construction that can receive the cleared or empty food stack.
- Keep eating and its normal particles working when food is present.
- Add the narrowest practical regression check for the empty/cleared-food case if this repo has a suitable test harness; otherwise say exactly what could not be tested.
- Build Kitchen and run the normal PR checks.
- Add a Kitchen change note. Do not change versions, MODLOGs or codemaps.
- Open a PR, set this task to `in-review`, and never merge or deploy it.

## Progress

- Claude handled the fix directly on `claude/scavenger-empty-meat-particle-crash`, commit `c36f4efaf0`, including the identical ground-food particle hazard in `EatGroundFoodGoal`.
- Deck builds passed: Kitchen in 34 seconds and the root project in 1 minute 41 seconds.
- Andy asked for a reusable crash-response skill and to stop the response for now. The Monitor, scheduled wake-up and still-running local PR-check process were stopped before the PR was opened. The branch and evidence remain preserved.

## Notes
- 2026-11-29 00:08 claude-pc's claim had no sign of work for 30 min: handed back as open.
- 2026-11-29 Done: PR #2393 (merged) fixes it (vault cleanup).
