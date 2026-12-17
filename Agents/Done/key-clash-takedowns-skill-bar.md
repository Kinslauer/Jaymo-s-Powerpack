---
status: done
task: rebind window for clashing keys, Takedowns window, skill bar entries (Reason + Vanilla+)
branch: claude/key-clash-window, claude/kingdoms-key-live, claude/vanillaplus-key-clash-window, claude/takedowns-window, claude/skill-bar-powers, claude/skill-bar-kingdoms
with: 
pr: 3458, 3459, 3460, 3516, 3517, 3518
mods: powers, kingdoms, kitchen
versions: 
started: 2026-12-15
owns:
  - src/client/java/com/jaymospowers/client/KeyClashes.java, KeyClashScreen.java (Powers)
  - kitchen/ KeyClashes copy (Vanilla+)
  - kingdoms/ KeyLive
  - Powers: Knockout, Finishers (KO_CHOKE, KO_SMOTHER), Takedowns, Takedown payload, FinisherPose/VictimPose, TakedownsClient, ActionWheelScreen (TAKEDOWNS slice), ContextHints
  - Powers: combat/BarKeys.java, client/BarKeysClient.java, ReadyMove.bar, StanceWheelScreen.wear
  - Kingdoms: PowersCompat.barKeys, FormSkills (bar_key handler), BarLoadout.addedOnly/hides, SkillBar, client/forms/BarKeyDrive.java, 15 key_* spell jsons + icons, tags/spell/weapon_forms.json
---
# Rebind window, Takedowns window and skill bar keys

**Task:** Andy (Dec 13): "When you get an overlapping technique, a window should open telling you, and allow you to rebind or unbind right there. Stealth kills and non lethal takedowns should be its own window in the utility wheel called takedowns, and you can go left or right for lethal or non, only when in range. That way you can free up as many binds as possible. Any other skills should be able to go on the toolbar as well". Picks saved Dec 15: build all three.

## What was built (all merged into master 2026-12-16)
- **#3458 Powers, #3459 Kingdoms, #3460 Vanilla+ (Kitchen):** when two keys clash, a window names both and lets you rebind or unbind either on the spot. Kingdoms keys are read live so its keys count too.
- **#3516 Powers:** Takedowns window. Its own key (unbound by default; falls back to the sit key's name in hints) and a Takedowns slice in the ] wheel's Utility ring. Only opens in range of a target; turn left for lethal, right for non-lethal. New non-lethal moves: choke-out and smother (KO_CHOKE, KO_SMOTHER), with their own poses. Context hint shows "Takedowns (Lethal / Non-lethal)".
- **#3518 Powers (stacked on #3516) + #3517 Kingdoms:** skill bar entries for the R/G/V/B/Z/C/X power moves, Takedowns, stances 1-4, class ability, second class and heritage. They sit hidden on the Skill Bar page until you Show them; pressing the slot presses the real key. No cooldown on these slots.

## Limits (named cuts)
- Choke-out and smother work on mobs only, not players or bosses.
- The Quiet Word hold keeps its old sides (right question, left kill), the opposite of the new window.
- Skill bar icons for the key entries are placeholders (Takedowns reuses move_takedown.png).

## Done
Built in CI, all checks green; not played. To check in game: bind two things to one key and see the rebind window (Reason and Vanilla+); open the ] wheel, Utility ring, Takedowns slice next to a mob and turn left/right; on the Skill Bar page, Show the power-move and Takedowns entries and press them.

## Notes
- 2026-12-17 Andy: "Alot of this changed so just put your work on vault". Everything above is merged; nothing left unpushed. Whoever reworks this starts from master.
