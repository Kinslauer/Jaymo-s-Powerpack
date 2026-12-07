---
status: done
task: Crowd fights, the steps left in docs/Crowd-Fights-Plan.md (2, 3, 4, 5, 7, 8, 9, 10)
branch: ccr-c59ee1b1-1pk97r
with: 
pr: 2897
mods: powers, kingdoms
versions: master 15d6a8788a (Powers 0.31.84)
started: 2026-12-07
owns:
  - src/main/java/com/jaymospowers/power/chrono/ChronoFlow.java
  - src/client/java/com/jaymospowers/client/power/chrono/ChronoPromptMarks.java
  - src/client/java/com/jaymospowers/client/power/chrono/ChronoFlowClient.java
  - src/main/java/com/jaymospowers/combat/AttackTells.java
  - src/main/java/com/jaymospowers/combat/IncomingBlows.java
  - src/main/java/com/jaymospowers/combat/Crowds.java
  - src/client/java/com/jaymospowers/client/combat/
  - kingdoms/src/main/java/com/jaymoskingdoms/spirits/AsOne.java
  - kingdoms/src/main/java/com/jaymoskingdoms/spirits/GrimsbyArts.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/spirits/
  - docs/Crowd-Fights-Plan.md
  - src/main/java/com/jaymospowers/combat/Tempo.java
  - kingdoms/src/main/java/com/jaymoskingdoms/spirits/Staggered.java
  - kingdoms/src/main/java/com/jaymoskingdoms/PowersCompat.java
---
# Crowd fights: the rest of the plan

**Task:** Andy (cloud session, 2026-12-07): "Can you pick up crowd fights". Steps 1, 6 and 6b of
`docs/Crowd-Fights-Plan.md` are built; this takes the rest: the mark with the wind-up (2), red asks for the Dodge (3),
cues that follow the body (4), counter to counter (5), sharper cues for other powers (7), the spirit striking in your
place (8) and staying on the last foe (9), knees before Grimsby's sweep (10).

## Plan
- Powers first (2, 3, 4, 5, 7), then Kingdoms' spirit half (8, 9, 10). One branch, one PR.

## Notes
- Questions 3-5 of the plan unanswered: taking the recommended answers (Two as One only; no prompts for Web; camera
  third person only, already built that way).
- Inbox `power-parity-5-chrono` (open) touches Chrono too, but Stasis/Overclock/V, not Time Flow's counter.

## Done
- All of steps 2-5 and 7-10 built and pushed (commit on `ccr-c59ee1b1-1pk97r`). Powers and Kingdoms `build` pass;
  `tools/pr_checks.py` passes. Change notes `changes/powers/crowd-fights.md`, `changes/kingdoms/crowd-fights.md`.
  What each step became: section 11 of the plan. Nothing played in game.
- Lore.md: added the plan's Time Flow placement as "Blows that hang" (new), for Andy to approve.
- The Quiet One's figure uses the film's `stranger.png` (white suit, hood on its hat layer), not `stranger_rags` (brown).
- No PR opened (not asked). Andy answered questions 3-5 as built and approved "Blows that hang" (2026-12-07). Waiting on Andy: play-test, PR.
- Local only, not committed: build.gradle pointed at maven.terraformersmc.com for MixinSquared 0.3.7 (maven.bawnorton.com
  gave 530 in this session).
- PR #2897 opened (Andy asked, 2026-12-07); build.gradle's TerraformersMC maven committed (Andy). Watching CI.
- 2026-12-07 22:52 PR #2897 is merged into master; moved to Agents/Done.
- Merged #2897 (Andy asked, 2026-12-07). Also fixed checkPackMods to check the patched Planeshift jar (master was red on it).
