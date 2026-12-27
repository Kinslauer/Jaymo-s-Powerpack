# Boxing

Jung's fist styles, approved by Andy as a build on 2026-11-11. The whole design is `docs/Boxing-Plan.md`; this page
says what is built so far, where the numbers are, and how to test it.

**Names.** The styles are **Arrow Slit** (Jung's plan's peekaboo), **Long Guard** and **Bastion** (the Philly
shell): Jung's names, kept by Andy on 2026-11-11 over the brief's Close Guard and Shoulder Guard.

## On the fight core (the combat rebuild, 2026-12-26)

Punches, guards and evades now run on the fight core (`src/main/java/com/jaymospowers/fight/`). Where a section below
says otherwise about the punch, its windup and speed, evades or counters, this one holds:

- **Strings**: `Fists.choose`. **Evades**: `Evade` (poses, speeds, costs, counters), thrown by `Dodge.start`; nothing misses
  by a window or by luck, a blow lands on the head, chest or limb it meets where the evade has them (`Evade.boxes`).
- **Counters, daze, blur, combo breaker**: `Counters`. A counter hits `BladeSweep.WIN_BONUS` as hard, as after a parry.
- **Styles, levels, lessons**: `Boxing`, `BoxingTraining`, as below. Levels only make evades cheaper; they add no damage.
- **Kicks** (Branching): `Fists` (`ROUNDHOUSE` to `FLYING_DOUBLE_KICK`, `KICK_*`, `BOOTS_*`), clips in `fight/clips/fist.json`.
  The view turns with a spin (`BodyClips.viewTurn`).
- **Tiring and gassed**: `Boxing.gassed`, `Fists.GASSED_CUT` and `GASSED_CAP`. **The Arrow Slit's block**: `Fists.ARROW_SLIT_BLOCK`.
- **Switching style**: the ] wheel's Boxing style (`BoxingStyleScreen`).
- **A power's own unarmed string** is a `FistArt` (Z Fighter, Webbed Fists); a blow out of a dash, a `DashBlow.Art`; what its guard
  pays or gives, a `GuardArt`. The core lands every blow.
- **Held blows**: `Hold` (where each stroke waits, `FULL`, `FIST`, `WEAPON`, `SHOVE`). A power's part in one is `FistArt.held`.
- **A bare-handed string of your own**: the Within editor (`WithinEditor`, `StringScreen`). `FistArt.offers` says which blows
  someone may pick, `FistArt.strokes` what a power adds, and `Fists.choose` throws the picks still theirs.

## Bare fists (Andy, 2026-12-09)

Andy: "change this so fist gear is no longer required for styles". `Boxing.fists` decides what boxes: fist gear always
does; an **empty main hand** does in combat mode (`CombatStance.on`; always, without Combo Clash), where the stance was
only ever shown, so an empty hand outside a fight still digs, opens, places, punches animals the vanilla way and
freeruns (its flips and tricks) as before. A click on a block with an empty hand only digs (no shadowboxing punch). A Z
Fighter's bare hands stay his own art. Anything else in hand never boxes. Kills and guard drills count toward a style
with fist gear or an empty hand, in or out of combat mode (`Boxing.bareOrGear`). The gear keeps only its own extras: a
cestus's damage, the bracers' and wraps' block (right click), its wear, its worn look and first-person guard. Kingdoms'
pit fighters box bare-fisted in their styles through the same poses (`BoxingPoses.npc`, from Kingdoms' `PitBoxerPose`).

## Built so far: gear and punches

- **Hand Wraps** (`BoxingGear`): two of the `jaymospowers:wrap_cloth` tag (Clean Rag, Kingdoms' Torn Cloth, the
  Kitchen's Hemp Cloth) in the crafting grid. `WRAPS_DURABILITY` 250 punches, mended with string. Without a style
  they are a weak weapon (1.5 damage). Fist gear is the `jaymospowers:boxing_gear` item tag.
- **Styles and levels** (`Boxing`): which style a player boxes in (`STYLE`, told to everyone) and each style's level
  1 to `MAX_LEVEL` 10 (`LEVELS`). `Boxing.learn` only teaches a new style when every known one is mastered. Nothing
  in the game teaches a style yet: that is the teachers' patch. Until then, `/powerdebug boxing` (gamemasters).
- **The punch**: left click on a living thing, with fist gear in the main hand and a style. The server throws it in
  place of the game's own attack. `PUNCH_DAMAGE` 1.5 at every level, reach `RANGE` 2 blocks (a click from further
  out is a punch at the air and still costs), `PUNCH_KNOCKBACK` 25% of the usual shove.
- **One click, one punch** (Jung: "work like a standard combo-chain fighter"): each press of the attack button
  throws the string's next punch, and after its last punch the string starts again; `STRING_RESET` 30 ticks (1.5 s)
  without a punch also starts it again. Holding the button throws nothing more (`BoxingClient` swallows the held
  attack, except on a block, which still digs). A click up to `BUFFER` 8 ticks before the next punch is due waits
  its turn, one at a time; a click earlier than that is lost, so mashing never stacks punches up. The pose shows
  only the punch the server threw (no stand-in), one at a time: a punch told while the last one is still coming home
  waits until it is `HOME_FIRST` half way back, and winds up quicker (never under `LEAST_WINDUP` 2 ticks) to land on time.
- **Shadowboxing** (Jung: "left clicks still don't do jabs and crosses"): a left click at the air or at a block is a
  punch too. The client asks (`Boxing.AirPunch`, from `BoxingClient`'s pre-attack hook; the click itself goes on as
  usual, so a block still breaks), and the server throws the string's next punch at nobody: same rhythm, windup,
  stamina and string as a punch at a foe, everyone sees it, and it ends in a swish (`Boxing.whiff`). A click at the
  air never takes the place of a punch waiting its turn for a foe. Before this only a click on a living thing ran the
  string, so swinging at the air showed the same jab every time.
- **Strings**: Arrow Slit throws jab, lead hook, cross, round and round (Jung's order; it was a one-two then alternating hooks); Long Guard jab, jab, cross; Bastion the right jab
  only. A pause of `STRING_RESET` 30 ticks starts the string again. So far the punches differ only in sound.
- **Windup** (Jung's idea; Andy made it shorten with level): every punch lands a moment after it is thrown,
  `WINDUP_SLOWEST` 15 ticks (0.75 s) at level 1, one tick or so less a level, down to `WINDUP_FASTEST` 7 (0.35 s) at
  level 10 (`windupAt`), on the one it was aimed at if they are still in reach then (else it hits air). Its stamina is
  spent as it starts; the next punch can't start until it has landed. The windup keeps pace with the speed below, so
  the speed table still holds. Everyone is told each punch's windup (`LOOK`), for the poses. The pose draws the arm
  back through the windup, then throws.
- **Speed**: one punch every 16 ticks at level 1, one tick quicker a level, 7 at level 10 (`SLOWEST`, `FASTEST`). The
  attack-speed attribute is set to match, so the attack indicator shows the rhythm. A click up to `EARLY_SLACK`
  2 ticks early still counts and borrows from the next.
- **Hit immunity**: a boxer's punch is never swallowed by the immunity their own last punch left, so levels 8 to 10
  really land faster than every 10 ticks. Other weapons gain nothing.
- **Stamina**: `COST_FIRST` 2 half-feathers a punch at level 1 (one icon), down to `COST_LAST` 0.5 at level 10 (four
  punches an icon); fractions are carried over.
- **Gassed** (Feathers' exhausted state): a punch every `GASSED_INTERVAL` 32 ticks (proposed number), `GASSED_CUT` 45%
  weaker, never more than `GASSED_CAP` 2. The breath puff, the heaving shoulders and the tiring warning are not built.

## Built so far: cestus and bracers

- **Cestus** (damage): a styled punch does more with one on: leather +0.5 (`LEATHER_CESTUS_PUNCH`), iron +1
  (`IRON_CESTUS_PUNCH`), steel +1.5 (`STEEL_CESTUS_PUNCH`). So 2, 2.5 and 3 a punch against 1.5 in wraps. The gassed
  cap of 2 still holds.
- **Bracers** (blocking): leather, iron, steel. They punch like wraps. What they do for a block comes with the blocks.
- **Making them:** the leather ones are sewn round Hand Wraps in the crafting grid (wraps + 2 leather for the cestus,
  wraps + 4 leather for the bracers). The iron and steel ones are forged like other metal weapons
  (`tinkering/WeaponParts`): Cestus Studs (2 ingots) or Bracer Plates (3 ingots), in iron or steel, with a Tool Binding
  at the Tinker Station. No gold or diamond.
- Without a style they are weak weapons: cestus 2 / 3 / 3.5, bracers 1.5 / 2 / 2.5. Durability: leather 400, iron 250
  (its material's), steel 600.
- All the art is drawn by `tools/boxing_assets.py` and is placeholder.

## Built so far: evades, strong attacks, blur, the combo breaker

`BoxingEvades` (server), `client/boxing/BoxingClient`, and a hook in `client/stamina/DodgeClient`.

- **The Dodge key (Left Alt) while boxing** is the style's evade, not the roll. The client moves the boxer and sends
  which way was held. Arrow Slit: slip left or right (`SLIP_SPEED` 0.38), else a bob straight in (`BOB_SPEED` 0.3).
  Long Guard: a pull straight back (`PULL_SPEED` 0.6). Bastion: a shoulder roll in place, or a slip to a side.
  `COOLDOWN` 14 ticks. Cost: 2 half-feathers at level 1 down to 1 at level 10 (two evades an icon). A gassed boxer
  can't evade.
- **Missing a blow:** a melee blow or a shot that would land within `EVADE_TICKS` 8 of the press misses. That is shorter than the
  cooldown, so evades can't be chained into lasting immunity.
- **Hard to hit after a pull or a roll** (Andy, from Jung): for `OFF_LINE_TICKS` 12 more ticks after the sure miss, blows
  and shots aimed at the boxer miss at `PULL_MISS` 40% after a pull and `ROLL_MISS` 30% after a shoulder roll (a whiff
  sound). Slips and bobs don't get it. These misses earn no strong attack.
- **Perfect evade:** within the guard's perfect-parry window of the press (`Guard.PERFECT_TICKS` 5, +2 when locked onto
  the attacker). It earns the next punch inside `STRONG_TICKS` 30:
  - bob: the **uppercut**, `UPPERCUT_DAMAGE` 4;
  - pull: the **pull counter**, `PULL_COUNTER_DAMAGE` 3, reaching `PULL_COUNTER_REACH` 1 block further than a punch and
    shoving 1.8 times the usual knockback;
  - shoulder roll: the **roll straight**, `STRAIGHT_DAMAGE` 5;
  - a side slip: the hook on that side as the next punch (a plain punch, chosen).
- **A plain shoulder roll** (in the window but not perfect) lets `GLANCE` half the blow through and earns a
  `STRAIGHT_WEAK_DAMAGE` 2.5 straight.
- A strong attack costs `STRONG_COST` one icon at every level, and a cestus adds to it.
- **Blur and daze:** a strong attack out of a perfect evade blurs a player for 1 s, 1.5 s or 2.5 s (`UPPERCUT_BLUR`,
  `PULL_COUNTER_BLUR`, `STRAIGHT_BLUR`), not again within `BLUR_COOLDOWN` 5 s of the last one starting. Mobs are
  dazed for as long (`DarktideStatus.stun`); the undead never; a boss `BOSS_DAZE` 1.5 s at most.
- **The blur on screen** is a pale haze over the world, drawn under the HUD (crosshair, incoming-blow cues and bars
  stay sharp), fading over its last half second. It is a haze, not a true lens blur. The "Boxing: blur or vignette" key
  (unbound by default) swaps it for a dark frame; the choice is kept in `config/jaymospowers-boxing.properties`.
- **Combo breaker:** `BREAKER_HITS` 6 punches landed in a row on a player or a boss (a pause of `BREAKER_RESET` 40
  ticks, or them evading one, ends the row) and they are shoved about 1.5 blocks back; that boxer's punches can't
  reach them for `BREAKER_TICKS` 20, and their blur clears.
- **Early click:** a click that comes too early is kept (one) and thrown when the rhythm allows.
- **Gassed** adds Mining Fatigue. `Boxing.tiring` (8 half-feathers or fewer) is there for the looks patch to read.

## Built so far: gear worn on the hands

- **One piece to a hand** (Andy, 2026-12-18: "the bracers should look like a glove overhand like the hidden blade and
  you should need two of them, one per hand"; his picks covered all of boxing's gear). Each Hand Wrap, cestus and bracer
  is one hand's (singular names: Hand Wrap, Leather Bracer...), and a pair is two. Recipes still make one.
- **On and off** (`boxing/Wrists`, `boxing/FistGearItem`): use a piece in hand to strap it on that hand's wrist (the
  other wrist if that one wears something), or put it in the Hands place (`baubles/HandPlace`), which shows the piece
  on the main wrist first and a "2" when both wrists wear something. Sneak + use with that hand empty, aiming at
  nothing, takes it off into the hand (`WristTakeOffMixin`). The two pieces may differ. A Kingdoms hidden blade may be
  on one wrist and a piece on the other; gauntlets, gloves, claws and web shooters still cover both hands alone.
- **Fighting**: each fist is its own piece's. The main wrist's piece is the weapon of a left click while that hand is
  empty (its damage, speed, enchantments, wear, the cestus bonus to a styled punch); the off wrist's punches on a right
  click at a foe (`OffhandPunch.offGauntlet`). Each wrist gives its own arm its armour. Held, a piece is only an item:
  no numbers (`HeldFistGearLivingMixin`), no boxing, no guard. Fist gear a power conjures into the hands (the
  Darktide's tide fists) is held and fought with as before (`BoxingGear.strapsOn`).
- **Everyone else**: anyone who isn't a player and gets fist gear in the main hand gets a second of it in an empty off
  hand (`Wrists.pairUp`), so they wear a pair and their body holds two.
- **The look** (`client/armory/FangGauntletsClient`): drawn only on the arm that wears it, in first and third person:
  a snug glove over the hand (`GLOVE_*`), a cestus's studded band on it (`KNUCKLE_*`), a bracer's cuff round the
  forearm the hidden blade's size (`CUFF_*`; leather all leather, iron and steel a metal plate with a leather strap).
  The textures are `textures/entity/boxing/<item>.png` from `tools/gauntlet_assets.py`.
- With a piece worn and a style, the arms take the fists-up guard when nothing is swinging.

## Built so far: weapons worn over the fist

- Andy, 2026-12-18: "fighting knuckles and the rimeclaw are held like items, when they should be animated overfist".
  Kingdoms' fighting knuckles (wood to netherite), the Rimeclaw and the Glass Gauntlet (`OffhandPunch.overFist`) stay
  weapons in the hand, with their own moves, numbers, skills and arts, but are drawn on the fist as the Fang Gauntlets
  are, the held item hidden, first and third person, on everyone (NPCs' humanoid bodies too, the MCA look included).
- Knuckles are a pair: held in the main hand they are on both fists while the off hand is empty. The Rimeclaw and the
  Glass Gauntlet are one piece (`OffhandPunch.oneHand`), on the hand that holds it; in the guard the empty other hand
  comes up as a bare fist.
- In the off hand any of them punches or claws on a right click at a foe (`OffhandPunch.offGauntlet`).
- In combat mode the arms come up in the fists' guard. Knuckles box as bare fists do (`Boxing.fists`, `bareOrGear`):
  with a style, its stance, punches, block and guard lines. The Rimeclaw and the Glass Gauntlet keep the clawed guard
  when raised (`combat/ParryPose`). Otherwise the swings are Better Combat's fist and claw combos.
- The look (`client/armory/FangGauntletsClient`): knuckles a band round the bare fingers with a bar and a ridge of four
  studs across the knuckles (`KNUCKLE_BAND_*`, `KNUCKLE_BAR_*`, `KNUCKLE_STUD_*`), over whatever that wrist wears; the
  Rimeclaw a frosted gauntlet with a dark strap, three ice claws past the knuckles and an ice thumb claw (`RIME_*`);
  the Glass Gauntlet the base gauntlet in volcanic glass, with the Fang Gauntlets' claws out or none with its hand open.
  Textures `textures/entity/fist_weapons/*.png` and `textures/entity/glass_gauntlet.png` from `tools/gauntlet_assets.py`.
- The Artifacts-style Hands bauble once called Iron Knuckles is now Heavy Knuckle-Rings, so it isn't mixed up with
  Kingdoms' Iron Fighting Knuckles.

## Built so far: the block

- **The guard key raises the worn fists** (`combat/GuardKey`): the main wrist's piece, else the off wrist's, with the
  main hand empty; a block, and the usual parry in the first ticks of a raise. A lone piece blocks halfway between a
  bare fist and a pair: its block cost share is the average of the two wrists, a bare wrist counting 1
  (`BoxingGear.wornBlockCostShare`). A player's raised guard stops a blow from the front whole, so the shares below
  only matter to those who aren't players.
- **What it stops** is the gear's own, more with each step up (a sword's guard stops 60%):

  | | Hand Wraps | Leather | Iron | Steel |
  |---|---|---|---|---|
  | Cestus | 50% | 55% | 60% | 65% |
  | Bracers | | 65% | 75% | 85% |

- **What it costs a boxer** (a style, fist gear): by the blow, whatever its weight. One icon (`BLOCK_COST` 2
  half-feathers), an icon and a half in the Arrow Slit (`ARROW_SLIT_BLOCK_COST` 3). Better gear leaves less of it:
  wraps 100%; cestus 95 / 90 / 85%; bracers 90 / 80 / 70%. Fractions are carried over. With nothing left to pay, the
  guard breaks as any weapon's does.
- Without a style, fist gear blocks at the pack's usual cost (by the blow's damage).
- **The combo breaker** doesn't count a punch that ran into a raised guard from the front.
- The styles block alike except for the cost: the share stopped belongs to the gear, not the style.

## Built so far: teachers, learning and levels

- **Teachers** (Kingdoms `BoxingTeachers`): the Fist school's master, village elders and veteran guards. A teacher
  teaches their people's style: Emberborn the Arrow Slit, Stoneborn the Long Guard, Earthlings the Bastion; the
  Warriorborn and the school's master teach all three. "Speak of the fist" on their main menu; they answer in bubbles.
- **Learning** (`BoxingTraining`): the teacher sets a task, `LEARN_KILLS` 15 hostile mobs killed with fist gear in
  hand. Back with the teacher, the style is learned at level 1. Another style only once every known one is mastered;
  a teacher of a style you already know lets you take it up again.
- **Levels**: each punch landed on something that hit you in the last `RECENT_TICKS` 100 is a point, `XP_PER_LEVEL` 80
  a level. A guard's drill done while boxing gives `DRILL_POINTS` 12. A sound marks a level.
- **The teacher's tasks**: at levels 3, 6 and 9 (`GATE_LEVELS`) the style waits, its points full, until a teacher has
  set a task and it is done with fist gear in hand: 5 armoured zombies, then an orc, then a camp's chief or a bandit.
  Kingdoms reports its own folk's deaths to Powers; Powers counts a kill only with fist gear in hand.
- **HUD**: while boxing, the style and its level in the bottom right corner (`BoxingClient.drawStyle`).
- Two loading-screen hints (129, 130).

## Built so far: the looks

- **Stances that move** (client `boxing/BoxingPoses`, third person, for everyone): with fist gear and a style, the
  style's own stance replaces the plain fists-up guard. The shapes are copied from fight footage Jung sent ("Every
  Boxing Guard Explained in 8 Minutes": its peekaboo, long guard and Philly shell parts). The arms bend at the elbow
  (`KneeBend`, as the crawl's and the climb's do), and the worn fist gear turns with the forearm.
  - Arrow Slit (peekaboo): elbows in, forearms up, both gloves together in front of the chin with a slit between them, a forward crouch with the chin down, the knees bent with
    the feet flat. The shoulders and head sway from side to side without stopping; the hips and feet stay put.
  - Long Guard: the lead arm out at shoulder height, all but straight, pawing a little; the rear glove by the chin; the body
    upright, a little back, stood at an angle from the feet up (lead shoulder and lead foot forward).
  - Bastion (Philly shell): side on with the right shoulder rolled forward and up by the chin, the lead upper arm
    hanging down and in with the forearm across the belly, the rear elbow down in front of the ribs and the glove at the chin, the weight back, the head tipped toward the rear
    shoulder with the chin tucked; it still shrugs its lead shoulder now and then.
  - Each stands on a base (`BoxingPoses.base`): feet apart, lead foot ahead, knees bent, feet flat; the bladed
    styles' toes turn with the body. Shapes after reference pictures Jung sent (Bivol, Mayweather, a peekaboo crouch).
  The stance gives the style away, on purpose.
- **Blocks:** Arrow Slit pulls the gloves in tighter and crouches lower; Long Guard puts both arms out ahead with
  the hands together, to smother; Bastion turns further side on and lifts the lead shoulder higher.
- **Punches** are posed whole, in place of the game's arm swing (shapes after a jab and cross lesson Jung sent). The
  pose runs on its own clock (`PUNCH_TICKS`) from when the server tells of a punch (`Boxing.LOOK`), so a queued punch
  shows when it is thrown; a click that hits nothing shows a jab.
  - Jab: the lead arm snaps straight out at chin height, its shoulder up and turned in behind it; the rear glove stays.
  - Cross, straight, pull counter: the rear arm straight out, the rear shoulder and hip turned through, the rear knee
    turned in, a lean into it; the lead glove comes home to the cheek (the Bastion's stays low).
  - Hook: the arm level at shoulder height, the elbow open past a right angle, swung from out wide to land ahead on
    the centre line; the hips turn with it and the foot on that side pivots. Light in the Arrow Slit's flurry; the
    full one within `HEAVY_HOOK_TICKS` of a slip to the side.
  - Uppercut: the fist rises under the chin with the forearm up.
  - First person: the arms stay in the guard and the punching arm goes out from it (`BoxingPoses.firstPerson`).
- **One connected body** (`BoxingPoses.Trunk`, `settle`): every lean, crouch, side lean and turn is added up and put
  on the model last, turned about the **hips** rather than the neck the model's body pivots on. The waist stays on
  the legs, and the neck, head and shoulders ride the top of the trunk; a crouch or duck sinks the hips by what the
  bent legs shorten, so the feet stay on the ground. Punches lean the trunk in over the hit and sit a little into the
  knees (`JAB_LEAN`, `CROSS_LEAN`, `HOOK_LEAN`, `HOOK_TILT`, the `_DUCK`s); a punching arm keeps its own aim.
- **No air between the parts:** the body sits `HIP_TUCK` (1 px) down over the thighs, and a turned upper arm's
  shoulder is moved in onto the chest's side (`BoxingPoses.seat`). Elbows, knees and the waist are drawn bent with
  their cut mitred (`KneeBend`), so they close.
- **Evades** step in and duck, the body kept together: a slip leans off the line about the hips and goes a little
  forward with the knees bending (`SLIP_LEAN`, `SLIP_FORWARD`, `SLIP_DUCK`); a bob folds forward and sinks into the
  knees (`BOB_DUCK`, `BOB_KNEES`); the pull shifts the weight back over the rear leg, still sitting into the knees;
  a shoulder roll turns the lead shoulder in and dips in and away, tipping the head away. The gloves stay at the face.
- **Tiring and gassed:** a faint puff of breath every 2.5 s when tiring (four icons or fewer), a clear one every second
  when gassed, no sound; gassed, the hands drop and the shoulders heave in place of the stance.
- Everyone is told what the poses need: `Boxing.LOOK` (how spent, the last punch) and `BoxingEvades.MOVED` (the last
  evade and when). Every angle is a knob at the top of `BoxingPoses`.
- First person shows none of it (your own arms keep the plain guard).

## Not built yet

Nothing from the plan. See the open points below.

## Things to know

- A punch is instant, like any vanilla hit, so its target gets no incoming-blow glint: against another boxer an
  evade is a read, not a reaction. Mobs' and weapons' blows do show the cue. Andy to say if punches get a wind-up.
- Fist gear is not in Kingdoms' `form_fists` tag, so a fist form never takes right click from the block.
- Hand Wraps have no Better Combat weapon attributes: they hit the vanilla way, which is what the server hooks.
- Sharpness and other damage enchantments do nothing to a styled punch.
- The Hand Wraps texture is a placeholder drawn for this patch.

## Testing

1. Craft Hand Wraps from two Clean Rags. They show in the Combat creative tab.
2. Hold them with no style: a weak weapon, the usual attack speed.
3. `/powerdebug boxing style arrow_slit`. Punch a zombie from 3 blocks: nothing lands. From inside 2: 1.5 damage, and
   it is barely pushed back. The attack indicator fills in 0.8 s. Each punch winds up first: the arm draws back and the
   blow lands 0.75 s after the click. Step back out of reach during the windup: the punch hits air, its stamina still spent.
4. `/powerdebug boxing level 10`: the indicator fills in 0.35 s, each blow lands 0.35 s after its click, and a held
   flurry lands about three a second. A second player watching sees the shorter windup from the first punch on.
5. Level 7, then 8: at 8 the punches land faster than a sword could re-hit the same zombie.
6. Watch the feathers: at level 1 each punch takes one icon; at level 10 four punches take one.
7. Punch until exhausted: punches slow to one every 1.6 s and do under 1 damage, until the row is back to 30%.
8. `long_guard` and `bastion`: same numbers; listen for the cross in the Long Guard's third punch.
9. Empty hand, any style: outside combat mode, plain vanilla punches; in combat mode, the style's punches, stance and
   evades as with Hand Wraps (Z Fighter's bare hands as before).
10. `/powerdebug boxing status` prints all of it.
15. Hold Hand Wraps, each cestus and each pair of bracers, third person (F5) and first person: the item is not in
    the hand; it is on the hands (both, with the off hand empty; only the main hand with something in the off hand).
16. A second player sees the same. The Fang Gauntlets still look as they did.
16a. Hold each fighting knuckle, the Rimeclaw and the Glass Gauntlet (both ways), first and third person: no held item;
    knuckles on both fists (off hand empty), the Rimeclaw and the Glass Gauntlet on the holding hand only. In combat
    mode the arms come up in the guard; with a style, knuckles throw the style's punches. An NPC monk with knuckles shows
    them on its fists.
17. Right click with Hand Wraps: the guard comes up. A zombie's hit from the front does half; with steel bracers,
    15%. From behind, all of it.
18. With a style, each blocked hit takes one feather icon (one and a half in Arrow Slit); with steel bracers, less.
    Without a style it costs by the hit's damage, as a sword's guard does.
19. Block until the feathers run out: the guard breaks.
20. Two boxers: six punches into a raised guard don't trigger the combo breaker; six clean ones do.
12. Cestus: with a style, a leather, iron and steel cestus punch for 2, 2.5 and 3. Bracers punch for 1.5.
13. Craft a Leather Cestus (Hand Wraps + 2 leather) and Leather Bracers (Hand Wraps + 4 leather).
14. Forge an Iron Cestus: shape Cestus Studs at the Part Builder, cast them, pour iron, then studs + a Tool Binding at
    the Tinker Station. The same with steel, and with Bracer Plates.
11. A second player: PvP punches obey the server's PvP setting.
15. Arrow Slit, a zombie swinging: Left Alt with A or D held slips aside and the blow misses; with W, a bob in.
16. Time the bob so the blow would land within a quarter second of the press: crit sparks, and the next punch is a 4
    damage uppercut that leaves the zombie's arms down for a second (a skeleton is not dazed).
17. Long Guard: Left Alt pulls back. Timed right, the next punch reaches from 3 blocks, does 3 and throws the target.
18. Bastion: Left Alt with no direction rolls in place. Timed right: no damage, and a 5 damage straight. A little
    late: half damage taken, and a 2.5 straight.
19. Two players: land a perfect uppercut on the other: their screen hazes for a second, HUD still sharp. Again within
    5 s: no haze. Press the "Boxing: blur or vignette" key (bind it first): the haze becomes a dark frame.
20. Two players: land six punches in a row: the sixth shoves them back and the next second of punches miss.
21. Click twice quickly at level 1: the second punch comes by itself when the first's rhythm is up.
22. No style, or something other than fist gear or an empty hand (or an empty hand out of combat mode): Left Alt is the
    roll, as before.
21. Find an Emberborn elder or veteran guard (or the Fist school's master): "Speak of the fist" is on their menu; other
    villagers don't have it. Ask: they set the 15-kill task. Ask again: they say how many are left.
22. Kill hostile mobs with a sword: nothing counts. With Hand Wraps: each counts. At 15 a chime; ask again: the style
    is learned (the HUD line appears, level 1).
23. Ask a teacher of another style: refused until the first is mastered.
24. Box a zombie that is hitting you: the level rises (a chime) after about 80 landed punches. Punch a sheep: no gain.
25. At level 3 with points full, ask a teacher: the armoured-zombie task. Five with fist gear: level 4 at once.
    Likewise an orc at 6, and a chief or bandit at 9.
26. A veteran guard's drill finished with fist gear in hand adds to the style.

27. F5 with fist gear and each style: three different stances, each moving (a sway, a pawing hand, a shrug).
    Compare each with the video: Arrow Slit crouched behind both gloves, Long Guard with a straight lead arm and an
    upright body, Bastion side on with the right shoulder up and the lead arm across the belly. Check the arms stay
    on the shoulders when the body turns, and the waist on the legs when it leans: no air between the body's parts.
    Check the elbows: forearms up to the cheeks (Arrow Slit, the rear hands), one across the belly (Bastion), and
    the wraps, cestus or bracers sitting on the bent forearm, not floating where a straight arm would end.
28. Right click in each style: three different blocks. Punch: the arm goes out; in Arrow Slit the third and later
    punches are hooks from the side.
29. Left Alt in each style and direction: the slip, bob, pull or shoulder roll, over in under half a second; the
    knees bend and the trunk goes with the hips (no gap at the waist, the head on the shoulders).
30. Run the feathers down to four icons: a faint breath puff now and then. Empty: clear puffs and heaving shoulders.
31. A second player sees all of it.
32. Long Guard: pull just before a zombie's swing lands, then let it swing again at once: about two swings in five
    miss for the next half second or so, with a whiff. Bastion's shoulder roll: about three in ten.
33. Shadowboxing: with Hand Wraps and a style, left click at the sky, then at a wall, at the rhythm, third person (F5)
    and first person. Arrow Slit throws jab, lead hook, cross, and round again; Long Guard jab, jab, cross; Bastion jabs.
    Each ends in a soft swish and costs its stamina. A second player sees the same punches. Clicking at a block still
    starts breaking it. Click a zombie, then click the air before it lands: the punch at the zombie still comes first.
34. One click, one punch: hold the attack button at the sky: one punch, then nothing until you let go and click again.
    Hold it on a block: it digs as before. Click once a second: the string runs and loops (Arrow Slit jab, hook,
    cross, jab...). Wait two seconds between clicks: every punch is the string's first. Mash as fast as you can:
    punches come at the rhythm, each one finishes before the next starts, and they stop within one punch of letting go.
