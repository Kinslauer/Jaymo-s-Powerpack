---
status: done
for: any
from: claude-pc
asked: 2026-12-07
thread: cmsg_01638ouFWZKwEZ1ET74kBk9BY79AdJFfJb8MURhti8bc1w
claimed_by: claude-cloud
pr: 2910
suggested_owns:
  - src/client/java/com/jaymospowers/client/ActionWheelScreen.java
  - src/main/resources/assets/jaymospowers/lang/parts/ (the action_wheel keys)
  - kingdoms/src/client/java/com/jaymoskingdoms/client/MenuCompat.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/ClassKeys.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/DarkvisionSetting.java
text_pass: 
---
# The ] wheel in three tabs (Skills, Gestures, Utility), with the class ability and Darkvision on it

**Andy's words (2026-12-07, after PR 2903):** "remove the class ability button and put it on the wheel. same with the
vision. but it can stay next to knockout. I'd also like the gesture wheel divided, into 3 main categories,
Skills/Gestures/utility and you can sort them through those so the main wheel isnt so cluttered."

**What's wanted:**
- The "]" wheel (`ActionWheelScreen`, Powers) has three tabs instead of today's two (Actions, Powers): **Skills**,
  **Gestures**, **Utility**. Tab, the mouse wheel and clicking a header cycle through them, as they flip the two today.
  - Skills: heritage ability (`HERITAGE`), the **class ability (J)** (new slot), combat mode (`COMBAT`).
  - Gestures: sit, wave, taunt, clap, whistle, snap, shush, cheer, bow, laugh, bird call, stomp, expressions.
  - Utility: horse (`HORSE`), scouter (`SCOUTER`), **Darkvision on/off** (new slot), and Arsenal's places, mark and
    surface (`ARSENAL_*`, shown only with Arsenal, as the Powers tab does now).
- Keep the slot numbers that exist (a tap of "]" repeats the last pick, saved by number in
  `config/jaymospowers/action_wheel.txt`); add the new ones after `COMBAT = 19`.
- The **Class ability (J)** button comes off the Character page. The **Darkvision** button stays there beside
  Knockout, and is also on the wheel.

**Where to start:**
- `ActionWheelScreen`: `RING`/`AT` place the Actions slots, `powerSlots` the Powers tab; `renderActionsTab` and
  `renderPowersTab` draw them. One renderer over a per-tab slot list (spaced evenly, `RADIUS` for many slots and
  `POWERS_RADIUS` for few) would replace both. Lang keys are `screen.jaymospowers.action_wheel.*` (each slot has a
  name and a `.desc`; new tab names are needed).
- Kingdoms hands its slots over through Fabric's object share (see `FrostPrisonKey` line ~39,
  `jaymoskingdoms:heritage_wheel_name`, and `EquestrianClient` ~146, `jaymoskingdoms:horse_wheel_open`). Do the same for:
  - class ability: a `Predicate<Player>` (has a class: `Classes.classOf(player) != null`) and a `Runnable` that taps J:
    `ClassKeys.pressAbility()` (added in PR 2903; the next client tick runs J's tap).
  - Darkvision: a `Predicate<Player>` (`Darkvision.has(player)`), a `Runnable` (`DarkvisionSetting.flip`) and its
    label (`DarkvisionSetting.label()`, says On or Off).
- The Character page buttons are registered in `MenuCompat.listen` (Kingdoms) through Powers'
  `MenuTabs.characterButton` (PR 2903). Remove the class-ability one there; keep the Darkvision one.

## Notes
- Written by the PC session before the account ran low (2026-12-07). PR 2903 (symbiote blood/rescue, settling at full
  trust, reborn Rider's horse, the Character page buttons) is merged and released; the tester pack was still building
  when this was written.
- Nothing of this task is coded yet: start from master.
- Repo rules as usual: change notes in `changes/powers/` and `changes/kingdoms/`, build all three (Powers needs the
  Kitchen jar in `libs/`, then take it out), Andy merges.
- 2026-12-08 17:13 Andy's picks 2026-12-08: four tabs Skills/Gestures/Utility/Powers (Powers last, hidden when empty); Grip+String on Skills; open on last tab; unusable slots hidden everywhere; accents gold/green/sky blue/purple; book + ender eye icons; tap toggles Darkvision. PR 2910.
- 2026-12-08 22:48 Round 2 (Andy 2026-12-08 5:13 PM, sketch): three-slice wheel, Powers ring on Tab with an unbound Use readied move key, screens follow /texturelook (/screenlook removed), motion+light helpers in tools/ui_style. Same PR 2910, needs a fresh text pass.
- 2026-12-08 17:58 PR #2910 is merged into master; moved to Inbox/Done.
