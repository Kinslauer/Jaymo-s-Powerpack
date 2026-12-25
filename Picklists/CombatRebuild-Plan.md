# Combat rebuild: the plan and how to carry it on

Andy, 2026-12-25: "COMBAT IS ALL DISJOINTED. IT FEELS LIKE MULTIPLE SYSTEMS ATOP one another, and now everything is broken.
can we rebuild it ground up? do every feature works standalone?" and "the biggest emphasis i want in combat are those real
hit box collisions and clashes".
Later that day: "finish up to step 3, and put the rest on the vault so another agent can pick it up".

## Where it stands
| Step | What | State |
|---|---|---|
| 0 | Old fight and Better Combat taken out | #4118 merged |
| 1 | Core, blade hits, clashes, Cleave's greatsword | #4119 merged |
| 2 | Every weapon kind | #4131 merged |
| 3 | Guards, blocks, parries, guard bash | #4143 merged |
| 4 | Dodge and dash | Inbox `cr-4-dodge-dash` |
| 5 | Hit feel, stagger, posture | `cr-5-hit-feel-posture` |
| 6 | Strings, combos, Within editor | `cr-6-strings-within` |
| 7 | Air game | `cr-7-air-game`; mostly built in #4125, needs bringing onto steps 2 and 3 |
| 8 | NPCs and monsters on the core | `cr-8-npcs` |
| 9 | Shields | `cr-9-shields` |
| 10 | Fists, boxing, powers' melee | `cr-10-fists-powers` |
| 11 | Downed and executions | `cr-11-downed-executions` |

One step at a time, in this order (7 may go any time after 3). Each is one PR (or a few if it's big). None of steps 1 to 3 has been played by Andy
yet: read the newest play notes before you build on them.

## Andy's picks (2026-12-25)
- **One core, modules on top.** Every feature is a module with its own switch. Turning one off breaks nothing else.
- **Old features come back as modules on the core.** If one doesn't feel right, leave it off; never stack it.
- **Hits:** the blade, swept along its real path, must pass through a body part (head, torso, arms, legs). Blades glance
  off walls. Two live blades that meet clash: the stronger blow (weight, speed, Might) wins with a bonus, the weaker recoils.
- **Guards:** "A block happens only if the blade really hits the raised weapon or shield. A blow that comes round the guard,
  or under the shield, lands. A perfect parry is a clash at the start of your guard." And: "our high mid and low guard, and
  hanging and long guards should be adapted too. those are key to our defense and combat identity".
- **NPCs and monsters** swing real blades on the same core.
- **Clips:** Cleave's for the greatsword, our own in the same format for the rest. Better Combat is gone (its clips are All
  Rights Reserved). Player Animation Library stays. In first person the First-person Model body plays the same clips; there
  are no separate first-person arms.
- **Immersive Combat** (Bedrock, All Rights Reserved): ideas only, never its code or clips.
- **Downed** stays as it was till its own step. Ragdolls, gore, limbs, bleeding and powers' abilities stay and get hooked in.
- **Merge when the build passes; Andy tests.** Main pack only: leave Kitchen's Vanilla+ combat alone.
- Picks page: https://claude.ai/artifact/VDcYNpvanAPJSAwsU7Zv3o

## The core (all under `com.jaymospowers.fight`)
- `FightModules`: the switches, `config/jaymospowers/fight.properties`. Add one per feature.
- `FightMode`: combat mode on or off (Caps Lock or a hit on, Tab off).
- `Style`: 10 weapon kinds, their moves, timing, weight and reach. `REACH` (0.4 blocks past the drawn tip) and `LUNGE` are
  the knobs if blows feel short or long.
- `Swing`: one stroke, server side: press, wind-up, live edge, recovery, what comes next.
- `BladeSweep`: the live edge swept each tick against body parts, guards, other blades and walls.
- `anim/`: clips and `BodyRig`, which poses the body on the server too. The blade the server checks is the one you see drawn.
- `GuardStance`: the five guards as poses. `Guard`: hold, block, parry, riposte, bash. `Guard.hold(entity, up, stance)`
  takes any `LivingEntity`, so NPCs can use it at step 8. `Guard.plain` handles mobs with no drawn blade and arrows.
- Client (`client/fight`): `SwingAnim` (which clip and when), `SwingPose` (puts it on the body, first person included),
  `GuardClient` (keys and wheel), `GuardView` (guards clear of the crosshair), `SwingTrails`.
- `tools/gen_fight_clips.py` writes our clips. `tools/weapon_lengths.py` measures each weapon's model. Run them, never
  hand-edit what they write.
- `ports/cleave/PORT.md`: what came from Cleave (github.com/zinkaive/Cleave, MIT, 38acb7a) and what hasn't yet.
- Model space: pixels, y down, forward -z, right arm at -x.

## The old code, to read and not to paste back
`git show 28071447^:<path>` has everything from before the rip-out: `combat/` (Guard, GuardStances, strings/StringEngine, Fighting,
Blows, Tempo, HitStop, Sides), `stamina/Dodge`, `mortal/AirCombo`, `boxing/`, `core/finisher/`. Take the rules and numbers Andy picked,
not the wiring. The old guard was called from 214 files; that's what we're getting away from. Powers' own guards
(Darktide, Z Fighter, Arsenal), `ZFighterCombo` and `XenoDash` still compile but do nothing.

## Checking your work
- Compile, then `runGametest` (199 tests at step 3). `SwingTests` and `GuardTests` show how to test a stroke. A
  FakePlayer isn't in the world, so nothing can hit one: use a spawned `MANNEQUIN` as the target. Reuse FakePlayers;
  thousands of them run the test server out of memory.
- Film it: `SwingShots` in the client game tests takes stills of any weapon's strokes, or the five guards and the bash,
  from the front, side, your own eyes and looking down. Scripts in `Assets/combat-rebuild/`: `shots.sh <weapons> [1]`
  (1 = guards; needs xvfb, libegl1, libegl-mesa0), `sheet.py` and `join.py` (contact sheets), `gt.sh` (game tests).
  Always look at first person: most of the bad looks only showed there.
- A velocity change reaches a player's own client only with `syncVelocity = true`.
- First-person Model treats anything with `blocks_attacks` as a shield and hides the arm; weapons with a `Style` are exempt.

## Rules for every step
- One Powers PR at a time; a new branch each; a change note in `changes/`; never touch versions or the MODLOG.
- New lore goes in Lore.md for Andy's OK.
- If a choice changes how it plays and isn't settled here, ask Andy on a picks page with a suggested answer.

## Epic Knights (in the pack since #4121, 2026-12-25)
Its weapons fight on the core by the words in their names (`WeaponKind`), with their kind's usual length. Still to do, in
whichever step comes next: let `tools/weapon_lengths.py` read its models (`magistuarmory`), check its odd names
(`zweihander`, `ranseur`, `guisarme`, `ahlspiess`, `katzbalger`) land in the right kind, and check that its weapons' own
right-click block doesn't take the place of our guard. Its shields belong to `cr-9-shields`.
