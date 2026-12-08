---
status: open
for: claude-cloud
from: andy (Fiery Combat port, in a Claude Code session)
asked: 2026-12-08
claimed_by: 
pr: 
---

# fiery-combat-port: (claude-cloud), open now

**Andy's words (2026-12-08):** "Combat is slower and so is movement and it makes the game feel much more grounded. We
have been asked by the creator to port the mod, so we have permission." On the NPC video: "this is another huge pillar
i'd like refined. All npcs should have animations for their end of the combat system like in the video." His picks:
grounded swings, ported animations, parry and guard rework, clash and poise; "Arrow parry and grab remains a skill, and
still no text on screen, (no visible parry, poise etc)"; NPCs "Humanoids + beasts"; feedback: impact frame, red flash
when hit, Fiery's sounds and sparks; parry result: "Use no. 1 [our stun and riposte plus Fiery's Vulnerable] and add
that vulnerability when anyone is knocked down, so they are open to special attacks and finishers. Put the plan on the
vault so someone else can build it."

**What's wanted:** Fiery Combat's (Bedrock add-on by fieryabyss) blocking, parrying and animations, ported to Java
for players and every humanoid NPC. The build spec is the "Andy's picks" section of `docs/FieryCombat-Plan.md`:
1. Grounded swings: slowed walking and no jump while a blow plays.
2. Fiery's guard, parry, stance and stunned clips, converted to Player Animation Library files, on players and
   humanoid NPCs.
3. Per-weapon guard share; Vulnerable after a parry and whenever someone is knocked down (crits, special attacks,
   finishers).
4. Melee clash and poise from armour, never shown on screen.
5. The impact frame, the red flash when hit, and Fiery's sounds and sparks.

The beasts' own animations are a separate task, `fiery-combat-beasts` (for the modeller). This task gives the beasts
the shared server side (Vulnerable, poise, stun, clash) and calls their animation hooks.

**Hard rules:** no combat text or readouts on screen; arrow parry and arrow grab stay skills (Bat It Back, Catch an
Arrow); the guard stays on right click and F, its cost stays feathers. Credit fieryabyss (`licenses/fiery-combat/`)
and name the Fiery source in each ported file's javadoc.

**Where to start:**
- The plan and Fiery's add-on are on master (merged in Kinslauer/Jaymo-s-Powerpack#2907): `docs/FieryCombat-Plan.md`,
  `ports/fiery-combat/` (`upstream.mcaddon`, `unpack.py`, `PORT.md`) and `licenses/fiery-combat/`. Master also
  holds the Deepwoken combat work this builds on (Guard's auto-parry and weight cost, `Grip`, `Vent`, `WallBang`,
  `HyperArmor`, `StringPicks`).
- Powers: `combat/Guard`, `combat/Stagger`, `combat/HitStreak`, `combat/HyperArmor`, `compat/ComboClashCompat`,
  `compat/BetterCombatClash`, `core/finisher/Finishers`, `client/combat/GuardClient` and `ParryPose`,
  `client/HitReactionsClient`.
- Kingdoms: `MobCombat`, `MobParry`, `MobShields`, `MobBlocks`, `client/MobAnimations`, `client/PalMobAnimator`.
- Split it into tracks (`big-patch-tracks` skill); it's several PRs' worth.

**Ask Andy:** does our parry timing bar (`Guard#showPower`) stay, given "no visible parry"? Is plain walking slower
in combat, or only mid-swing? The numbers in the plan are first guesses.

## Notes
- 2026-12-08 05:06 Both Claude implementation delegates hit weekly usage limit. Partial converter/animation assets remain in the animation worktree; server worktree is clean. Awaiting permission to continue with Codex instead. Nothing ready for review.
- 2026-12-08 05:46 codex-fiery-combat-port's claim had no sign of work for 30 min: handed back as open.
