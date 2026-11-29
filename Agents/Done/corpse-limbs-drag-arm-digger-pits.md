---
status: done
task: Andy's clip 2026-11-23 9:53 AM (sheep limbs float, no drag arm, diggers take bodies)
branch: corpse-poses-pause-fresh-animations
with: Claude (side session of the project thread)
pr: 2370
mods: kitchen, kingdoms
versions: 
started: 2026-11-23
owns:
  - kitchen/src/main/java/**/corpse client poses (CorpseRenderer, DragPose, CarryPose, ragdoll/*)
  - kingdoms Digger AI
---
# Corpse limbs, drag arm, diggers take bodies

**Task:** Andy's clip: a carried/dragged dead sheep's legs float apart from its body; there's still no arm visibly
holding the dragged body; diggers should drag corpses near their pits down into the hole (to feed or butcher).

## Plan
- Pull frames from the clip, find why quadruped legs detach, fix.
- Make the player's arm reach and hold the grip point while dragging (first and third person).
- Digger behaviour: take a nearby corpse into the pit.

## Notes
- Stopped by Andy before any code was written ("ill have another agent pick it up"). Worktree and branch removed; no PR.
- Found so far, for whoever picks it up: the earlier drag-arm ask isn't worded as such in Decisions.md (closest: 2026-11-22
  meat-hook note, "use both arms when lifting anything other than small animals"); Kitchen MODLOG 1311 (`CarryPose`
  ONE_HAND) and 2600 (hold use drags by the legs). Diggers in Lore.md line ~2586 ("small kobold-kin ... hidden pits");
  "The brood's larder" (~2244) says diggers won't take from a spider larder. Client classes: `DragPose`, `CarryPose`,
  `Limp`, `ragdoll/LooseParts`, `RagdollPose`, `DragSim`, `FirstPersonHandsMixin`.

- 2026-11-28: Andy, via the coordinator: "Finish what was stopped". Claude coordinates only (CLAUDE.md "Who does the
  work"). Codex hit its usage limit (back Dec 1, 10:47 AM); Gemini (all models) is out for about 115 hours. So the work
  went to the bots: Inbox task `dragged-bodies` (full brief in it), and YOUTH was asked to assign Apollo or Bacchus.
  Lore.md has the (new) paragraph "What falls into a warren's pits". Claude reviews the bot's PR.

## Done
Nothing built yet.
- 2026-11-28 14:05 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-11-28: Andy cancelled all YOUTH/Hermes tasks ("Cancel all youth/hermes tasks"); the dragged-bodies Inbox task is cancelled and Apollo won't build it. Not re-delegated. Nothing built; the Lore.md (new) paragraph stays for Andy to approve or drop.
- 2026-11-29: Andy: "finish it here" / "Try again". PR #2360 (merged) had already built the digger pits and a first-person drag pose, but its leg fix (Limp.dangle from rest angles) changes nothing for a vanilla sheep. Real cause found: Fresh Animations (EMF) animates corpse bodies and the dragging player over Kitchen's poses, moving limb pivots; Powers' PoseTakeover pause list never had Kitchen's keys. PR #2370 adds them (Powers only). Built in CI only; not played. My Lore.md paragraph 'What falls into a warren's pits' predates #2360 and may not match its numbers.
- 2026-11-29 12:14 AM: Andy said "merge"; PR #2370 merged (all CI checks passed). Not played yet.
