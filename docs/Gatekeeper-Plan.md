# The Gatekeeper: his real fight, his false selves and his power

Status: **approved by Andy 2026-12-28** ("Start building", then his picks: all twelve steps, and section 0's changes). Steps 1 to 6 are in the game
(PRs #4355, #4357, #4365, #4367, #4370 and #4390) and step 7 is built (branch `claude/gatekeeper-combinations`); the rest isn't.
Picks: `Picklists/Gatekeeper.picks.txt` on `vault-live` (2026-12-28) and rows `gk-drain`, `gk-wears`, `gk-hunt` and `gk-swap` of the Farwatch list.
Checked against `origin/master` at 52ab87c77 (Powers 0.39.95, Kingdoms 0.26.90).

## 0. What Andy changed (2026-12-28)

> "red white and gold should form only once the portion is aqcuired"
> "the red white and gold is the most powerful, he discards the wreath for it, so make that kingslayer suit the final one"

**Where the rest of this plan differs, this section wins.**

- **His colours:** black from the first time you meet him, at his gates and in the trial too. White is his second stage.
- **His last stage:** he calls the black wreath's suit at its start and wears it through it.
- **The Kingslayer suit is the end of the fight:** he throws the wreath away, draws on the Patron Portion, and the red, white and gold forms on him.
  It's the strongest thing he does, and the name changes with it.
- So the wreath is lying there to be won before he's beaten. *Suggested: it's yours only once he is, so nobody ends the fight by running off with it.*
- This is not the film's order (version 7: white all through, and the last blow breaks the black suit). Ask him when step 3 starts whether the film should follow.
- Everything else as suggested in section 5.

## 1. The short of it

- The false Gatekeepers are step 1 (built) and the Power Absorber is step 2. Neither needs a new model.
- The black wreath goes on him in step 3. That closes step 7 of `docs/Farwatch-Wreaths-Plan.md`: its hunting comes with step 1, its draining with step 2, wearing it with step 3, and the swap key with his power in step 9.
- Ashen Eclipse, the wreath itself, is built in PR #4354 (step 2 of the wreaths plan), open and not merged when this was written. Steps 2 and 3 here should start from it.
- The wreaths are being built in order by another session. It should leave step 7 to this plan, or the same thing gets built twice.
- Only the machine and guard models, the Rig finish and the seven costumes wait for Gemini.
- Eleven of the saved picks don't fit today's Gatekeeper as written. Section 4 has each with a fix.

## 2. What's his today, and stays

- He waits at ruined portals. You can talk, trade, accuse him, or take his trial (175 health). The fight to the death has 400.
- Eighteen moves run one at a time: sword, greatsword, hammer, bow, fireballs, leap, dash, teleport, his carrot, and the tendril moves Seize, Stalk and Burst. Between them he parries.
- Beaten in earnest, he kneels. You free him, and what he took comes back, or you finish him and he's gone for good.
- The one who finishes him takes the Patron Portion, which gives World Breaking or World Making.
- The trial isn't touched by any step here. Everything new is in the fight to the death.

## 3. The steps

Each is its own pull request, and each waits for Andy's "merge". Numbers such as 16 blocks are starting points.

### Step 1: False Gatekeepers

*Built.* As built:

- The machine you fought first falls apart where it stood, whatever the last blow was, and he has two thirds of his health left. Nothing reaches him while he steps out.
- He calls two at once, straight after. When both are gone it's 25 seconds before he calls again.
- With two people there, each machine takes a different one: a wreath's wearer first, then whoever he isn't fighting.
- They can't parry, which is how they're told from him in a fight, with the lit seam down the hood.
- They're never saved: leave the world mid-fight and he calls new ones.
- Repulsor Wave, Sonic Disruptor and Gauntlet Missiles start from the jar's numbers, brought down for use on players
  (the wave 6 for its 9, the cry 6 for its 12). The jar's bot has 80 health, as these do.

**In play:** In the fight to the death, he drops to two thirds health and his hood splits open: it was a machine. The real one steps out behind it. From then on up to two machines fight beside him, with 40 hearts each, for two minutes at a time.

- They use a short list of his moves, plus the three machine ones from your picks: Repulsor Wave, Sonic Disruptor and Gauntlet Missiles.
- They go for whoever wears a wreath first, then for anyone he isn't fighting. Today he only fights one player and ignores the rest, so this is also what gives a friend something to do.
- If a blow would kill him while one stands within 16 blocks, they trade places and the machine dies instead. Twice in a fight at most, so it can't go on for good.
- They're never in the trial, drop no gear, and don't count as beating him.
- Built on today's model with a cracked, lit seam. Gemini's machine replaces it later.

*Check:* Game tests: two at most, gone after two minutes, a wearer is chosen over a nearer player, two trades at most, no reward from a machine. A picture of the split hood before the pull request.

### Step 2: The Power Absorber

*Built.* As built:

- Only the real one has it, once he has stepped out: never the machine, and never in the trial.
- The ring is 8 blocks. A blow gives him two fifths of what it would have done, and he holds 16 damage at the most. The burst never takes more than 70% of anybody's whole health.
- Fed nothing, nothing comes out. What he drains from a wreath feeds him a little too: standing by with a full one is worth about 6 damage.
- He's spent for two seconds afterwards and doesn't parry. Then 45 seconds, from when he began, before he can do it again.
- Force Field (step 4) has to keep clear of it when it's built.

**In play:** He plants his feet and a dark ring opens round him for 8 seconds. Every blow you land in that time feeds him, and he lets it all out in one burst at the end. Wreaths within 16 blocks lose 8% of their charge a second.

- The answer is to stop hitting, or get out of the ring. Your wreath's suit goes back if it runs dry.
- A full wreath that stays the whole 8 seconds loses 64% and takes about 11 minutes of sitting to win it back.
- It never runs beside his parry or his Force Field, or there'd be long stretches where nothing can touch him.
- The burst has a ceiling, so a strong player can't be killed in one hit by their own power.

*Check:* Game tests: the drain against a known charge, nothing drained at 17 blocks, the burst stays under its ceiling, never beside parry or Force Field.

### Step 3: Three stages, and the black wreath on him

*Built.* As built, after section 0 and not the film:

- **Black** at his gates, in the trial and till his hood splits; **white** from then; at a third he goes down on a knee and calls the **black wreath's suit**, which he wears
  for the whole last stage. His hood and cloak stay white over it, as in the film.
- The wreath hangs over his chest from the start of the real fight. Powers draws it and its suit (`WreathLayer.hangOn`, `suitOn`), as it does on a player.
- In the suit he has its Long Dark: 14 blocks, ten seconds. Whoever stands in it withers for a heart a second, till they step out.
- **The Kingslayer:** the blow that would have beaten him breaks the suit. He throws the wreath away, and gets up in red, white and gold with 120 health in a fresh bar, a king's
  cape and no hood. He's a quarter harder and rests half as long, and he has no machines, no Power Absorber and no carrots left.
- The wreath lies where it fell and can't be taken. Beat him and it can. If somebody has it already, his was only its shadow and there's nothing to win.
- Ashen Eclipse no longer falls in stars while he lives.
- Fixed on the way: brought to a knee, he parried, so a riposte never landed on him. That's in the trial too.
- What was planned, before section 0:

**In play:** His bar gets three parts, each with its own colours. The black wreath turns on his chest from the start of the fight. Near the end he's pinned to his knees, time slows, and the black suit closes over him. The last blow breaks it.

- **This is step 7 of the wreaths plan.** Its hunting part comes with step 1 here, its draining with step 2, and him wearing it with this one.
- The suit, all nine of them, is drawn already for players. It has to be taught to sit on him too.
- It follows the film: the hood and tendrils stay, the suit covers the rest, and it shatters on the last blow.
- With the suit on he can use the wreath's own Long Dark, so the sky goes black for the last stretch.
- You win the wreath from him. Ashen Eclipse is already built as an item in pull request 4354, which is waiting for your merge.

*Check:* Game tests: stages change at two thirds and one third, the suit comes once, is gone after he falls and after a reload. Pictures of all three looks and the suit on him, beside a film frame.

### Step 4: His spells, first stage

*Built.* From the start of his real fight, and his foe reads each one's name as he begins it:

- **Blast:** his line is drawn for half a second before the ray goes down it. 12 damage, 28 blocks, stops at the first block, breaks nothing.
- **Mystic Volley:** six bolts of 5 that close on where his foe was when each was loosed. They never follow.
- **Eldritch Storm:** seven strikes of 8, two blocks wide, each marked 0.9 seconds before. It goes on while he fights.
- **Force Field:** up for 5.5 seconds, and broken by 50 damage. Broken, he reels for 2.5 seconds; left alone, it bursts for 10 within five blocks, and he's spent for 1.7.
- **Decree:** ten blocks and in sight of him: 5 damage, Weakness, Slowness II for six seconds. Every lesser creature within 22 blocks runs.
- His Force Field and his Power Absorber keep twelve seconds apart, and the Kingslayer has neither.
- Gripping Bands, Passage and Earthbreaker are his Seize, his teleport and his leap, with the names and a stronger look in that fight.
- His talk says the five came from the patrons he killed, whose names nobody has now (question 9). The seven he fooled gave him what PR #4350 says.

*Check:* One test per spell: it hits what it shows, and it ends.

### Step 5: His spells, second stage

*Built.* From the time his hood splits. He draws five of the ten for each fight: two of the four that hold, and three of the other six (`GatekeeperSpells.has`).

- **Hold:** Kneel (nine blocks, in sight of him, 4 damage), Shackles (5), Force Cage (6 as it breaks) and Levitation (6 as they're thrown down). The last three mark the spot 0.8 seconds before.
- A hold is 1.5 seconds. Nothing else may hold anybody while one's on or for ten seconds after, his Seize included. Who's held can still strike, guard and eat.
- **Vortex** draws in within seven blocks for 3.5 seconds, then 10 within three. **Hellfire** is 9 where it lands, then 2 every half second for five seconds, and no block burns.
- **Gatekeeper Storm:** 28 strikes of 8 round him within 14 blocks, each marked like Eldritch Storm's, none of them aimed. The two never run together.
- **Life Siphon:** 2 from them and 6 to him every half second for up to three seconds. A blow, eleven blocks or a wall ends it, and it never mends him past where his stage began.
- **Domination** turns up to five wild monsters within 17 blocks for 15 seconds. Never pets, guards, villagers, players, named monsters, great foes, or anything on somebody's side.
- **Four Images:** `GatekeeperImage`, three of them for ten seconds. They take his poses and do nothing.

*Check:* `GatekeeperSpellTests`: the hold limit, whom Domination can reach, and that each does what it shows and ends.

### Step 6: His spells, last stage

*Built.* From the black wreath's suit on he has Disintegration Ray, Unmake, and one of Temporal Stasis, Edict and Petrify. The Kingslayer has Godsun and Ascension too (`GatekeeperLastSpells`).

- They come before anything else he could do, and never within seven seconds of each other.
- **Disintegration Ray:** a thin line follows his foe for 1.7 seconds, stops, and 0.9 seconds later it's a ray. It takes a third of anybody's whole life whatever they wear, over 32 blocks (a fifth in Hearth, by Andy's rule there, and a little less for whoever has Toughness). A wall stops it, and it breaks nothing.
- **Temporal Stasis:** a mark three and a half blocks round, shown for 1.2 seconds. Whoever's on it stops, and so does any arrow there. 6 as time comes back.
- **Edict:** three bells, 0.7 seconds apart. Whoever still moves a quarter of a second after the third is stopped, for 4. Every arrow in the air falls.
- **Petrify:** 13 blocks, 30 degrees to each side, shown along the ground 0.9 seconds before. In his sight and before him, they're stone. 6 as it breaks.
- Those three hold by step 5's rule: a second and a half, never two at once, and none for ten seconds after.
- **Unmake:** a wild monster within 20 blocks, or a false self of his. Gone 1.7 seconds after it's marked, with 12 to whoever's within four blocks and 20 to him. Killed first, he gets nothing.
  Never a player, pet, villager, golem, horse, named or led or ridden one, great foe, or one that's there to stay (it may have somebody's things).
- **Godsun:** eight seconds, seven blocks over where he stood. 3 and a moment's fire each second to whoever it can see within 14 blocks. Anything solid is shade, and it lights no block.
- **Ascension:** the first thing the Kingslayer does, if there's room. Six tenths taller and a third harder for 15 seconds, and he can't turn a blow aside till it's over.

*Check:* `GatekeeperLastSpellTests`: a wall stops the ray, Unmake refuses everything on the safe list, only one that stops them in a fight, and that each ends.

### Step 7: His combinations

*Built, the 27 he has every part of* (`GatekeeperCombinations`). Of Andy's 51, 13 more need a spell he gave to a class, the Rig or the Arsenal (they come once those exist), and 11 one he left out.

**In play:** From the black wreath's suit on, two or three of his moves run straight into one another: Storm Lance, Thunder Passage, Siegebreaker and the rest.

- He draws four for each fight, only from those whose every part he has in it, and no more than one he can only sometimes begin (Force Field, his machines, Domination).
- 16 seconds from the start of one's last part to the next (8 as the Kingslayer), and never the same twice running if he has another.
- As it begins his foe reads its name and its parts in order ("Conquest: Passage, Kneel, Eldritch Storm"), over two circles at his feet. Then each part's own name, and all that part always shows.
- He's never idle between parts, so he parries nothing from the first to the last.
- **It breaks off** if his foe is out of reach or sight of the next part, isn't where his tendrils reached, or brings him to a knee.
- Only one part of each holds anybody. In Tyrant's Grasp the shackles only bite. What follows a hold lands once they're free.
- The real one uses his machines' wave, cry and missiles here and nowhere else (Repulsor Wave, Sonic Disruptor and Gauntlet Missiles were in Andy's list as his own).
- In Legion Volley the machines he calls loose their missiles as he looses his Blast.

*Check:* `GatekeeperCombinationTests`: every part of every one is his, all 27 run through in their order, and getting clear breaks one off.

### Step 8: His film, his words and the scare

*Can start now.*

**In play:** The first time you see him he wipes a far tower away. In the last stage a box asks if you want to delete your world. Losing to him gets its own lines.

- The tower is one put up for the film. Nothing in your world is touched.
- The scare is a picture of a question. It has no code that can reach a save, it goes away by itself, and it shows once per player.
- He speaks to Nightborn, Endborn and Dawnborn as one who was Nightborn and turned, and tells of the gates of the Lost Ender Empire.

*Check:* A check that the scare's code never touches files. All his lines in one list for you to read first.

### Step 9: His power for players

*Can start now, best after you've fought him.*

**In play:** Beat him, take the Patron Portion, and his power is yours: four abilities, a mode and an ultimate, on the skill bar. The key that trades you with your summon comes with it.

- World Breaking and World Making stay as they are, beside whatever power you have.
- The name Gatekeeper Kingslayer goes with it.

*Check:* Game tests: refusing keeps your old power, leaving and coming back keeps the new one.

### Step 10: What you win from him

*Parts can start now.*

**In play:** His book, which teaches Hex, Astral Form, Rewrite and the others you gave away, a deed for each. His boots, which fly. One new material from him and his machines. A Rig finish. The seven looks at the Costume Table.

- The spells for the Mage, Warlock, Rig and Arsenal are built here, so his book has something to teach.
- Meteor is done already: Gravity has one.
- The Rig finish and the costumes wait for Gemini.

*Check:* Game tests on each deed, and on flight ending when the boots come off.

### Step 11: His hall, his guards and his towns

*The hall and towns can start now, the guards wait for Gemini.*

**In play:** Machines come to towns to collect, which is how you first hear of him. Towns he holds kneel until he's beaten. His hall has Servo-Guards on the way in.

- Servo-Guards have 20 hearts and hit for three and a half.

*Check:* A test that every town he holds stands up again when he's beaten or freed.

### Step 12: Lost castle gates and longer capes

*Can start now, on their own.*

**In play:** Clear a lost castle and its portal ring is yours to name. A map screen takes you between rings you've found, and only those. The tailor sells longer capes to anyone.

- Neither needs him, so either can move up if you want it sooner.

*Check:* Game tests: an unfound ring can't be reached, and a blocked ring never puts you in a wall.

## 4. Picks that don't fit as written

| Pick | The trouble | Suggested |
|---|---|---|
| He is white now | Your pick was made on his old dark look. He turned white on Dec 28, to match the film. | He stays white at his gates and in the trial. The black comes in the real fight. See question 1. |
| Black suit over the red, white and gold | The suit would hide his last look just when it arrives. | He wears red, white and gold for most of the last stage. The suit comes only for the final stretch, as in the film. |
| "The mask falls off" | You asked for no masks, so there is nothing to fall. | His hood splits and the face behind it is a machine. |
| When he becomes Kingslayer | Your note says he takes the name after getting the Patron Portion, but in today's lore he has had it all along, and you take it from him. | He takes the name in his last stage, and whoever takes the Portion from him gets it next. See question 2. |
| What beating him already gives | The Patron Portion gives World Breaking or World Making today, to whoever lands the last blow. | Keep that. His power is a second thing you may accept or refuse. |
| His throne and hall | He waits at any ruined portal, so he has no throne and there are many of him to find. | Fight him where you find him, and see the throne through his gate. The hall comes later. See question 3. |
| Three moves he already has | Gripping Bands, Passage and Earthbreaker are his Seize, teleport and leap. | Give the ones he has your names and a bigger look. |
| 24 combinations he can't cast | 13 use a spell you gave away and 11 use one you left out. | Build the 27, then the 13 once those spells exist. Drop the 11. |
| Too many ways to be untouchable | He parries between moves already. Force Field, the Power Absorber and the trade would stack on top. | Only one at a time, with a gap after each where he can always be hurt. |
| The black wreath can fall in a star | In pull request 4354 the villains' wreaths fall in stars for now, so a player could be wearing Ashen Eclipse before they ever meet him. | Once step 3 is in, it stops falling and he has it. If a player already does, his is a shadow of it that breaks with the suit, and there is nothing to win. |
| Meteor | Gravity already has one that does the same. | Nothing to build. |

## 5. Questions for Andy

The first answer to each is the suggestion.

**1. What does he wear, and when?**

- *Suggested:* White at his gates and in the trial. In the real fight black first, then white, then red, white and gold.
- White the whole way, like the film.
- Black from the first time you meet him, so today's white only comes in stage two.

**2. Who is Gatekeeper Kingslayer?**

- *Suggested:* Him in his last stage, then whoever takes the Patron Portion from him.
- Only him.
- Only the player who beats him.

**3. Where does the last stage happen?**

- *Suggested:* Where you found him, with his throne seen through the open gate.
- He pulls you through into his throne hall. It has to be built first, so stages come later.

**4. Can you keep your own power?**

- *Suggested:* His replaces yours if you accept it. Refuse and you keep yours, with World Breaking or Making as now.
- His sits beside yours at 60%, like a wreath.

**5. Who gets his power?**

- *Suggested:* The Portion goes to the last blow, as now. His power is offered to everyone who fought.
- Only whoever lands the last blow.

**6. What does his power do?**

- *Suggested:* Blast, tendril grab, Passage and Power Absorber. The mode opens the cloak so the tendrils carry you. The ultimate is the Disintegration Ray.
- Mystic Volley, Force Cage, Passage and Kneel. Same mode. The ultimate is Godsun.
- Something else. I'll say in the note.

**7. How many combinations?**

- *Suggested:* The 27 he can cast, then the 13 later.
- Only the 27.
- All 51, so the 11 spells you left out get built for him too.

**8. When does the black suit come?**

- *Suggested:* For the final stretch, once he's pinned, as in the film.
- For the whole last stage, so red, white and gold is mostly hidden.

**9. Are these three bits of new lore right?**

- *Suggested:* Yes: his spells were the patrons', his machines are how he took the towns, and the throne is the Lost Ender Empire's.
- Change something. I'll say in the note.

## 6. For Gemini: the models

**Changed 2026-12-28.** Andy turned down hand-built plates ("blocky panel issue, use the original or existing applicable outfit like the fantasy
armor sets, and rigs") and approved these instead. Don't wait for `.bbmodel` files, there won't be any for sets 1 to 4.

| Set | What it is now | State |
|---|---|---|
| 1. First suit | `GatekeeperOutfits.Look.DARK` (Eclipse Soldier) | Built, on him till his hood splits |
| 2. Second suit | `Look.WHITE` (Redeemer) | Built, his second stage, and what his false selves wear |
| 3. Last suit, the Kingslayer's | `Look.THRONE` (Dawncrest) | Built, his end |
| 4. Master mage | `Look.MAGE_ROBES` (Wandering Wizard) | Built, nothing uses it yet |
| 5. Dark powered suit | Our Rig in gunmetal, with his cowl and cloak: the Rig Forge's "Gatekeeper" finish (`RigFinish.GATEKEEPER`, client `RigKeeperCloak`) | Built, for whoever beats him in earnest |
| 6. Guard machine | `servo_guard`: our `android_mech_warden` in dark steel, with a smooth steel hood and one lit slit (`kingdoms/art/servo_guard.bbmodel`) | Model, glow and moves built (`idle`, `walk`, `attack`, `cast`, `hurt`, `death`); step 11 makes it a mob |
| 7. False Gatekeeper | Whatever he wears, with step 1's `SplitHood` | Built |

- His look by stage is `TheGatekeeperRenderer.Dress`: a `Look`, and his skin, clothes, hood and cloak in the same colours (`tools/gatekeeper_looks.py` makes the dark and red ones).
- The black wreath's suit on him is Powers' own (`GatekeeperWreath`), not a `Look`.
- All of it needs Fantasy Armor loaded. Without it he keeps his old clothes.

What was first asked for:

Paste this as it is:

```
Make seven sets of art for a Minecraft mod. Everything must be your own work: nothing traced or copied from another mod, film, game or comic, and nothing that could be mistaken for a famous comic character. No iron masks, no arc reactors, no famous emblems.

The files attached show our Gatekeeper as he is in the game, our own armour for the level of detail, and the seven looks we are replacing.

For every set:
- Build it on the normal player skeleton: head, body, right_arm, left_arm, right_leg, left_leg. Use exactly those bone names. No extra joints in the arms or legs.
- No masks and no closed helmets, unless the set says otherwise. Use the Gatekeeper's own head from the attached file: a dark face and two pale eyes.
- Build the armour as separate thin plates on top of the body, not painted onto plain boxes. About 40 plates for a full suit.
- One colour texture, and a second texture showing only the parts that glow. Both PNG, the same size.
- Make the cloak its own piece with its own bone, cut in at least four strips from the shoulders down, so the mod can move each strip as a tendril.
- Send the Blockbench file (.bbmodel), both PNGs, and pictures of the front, side and back.

1. The first suit. Black cloth and dark steel with silver trim, in the colours of the older dark Gatekeeper texture attached. Two versions: (a) a king's cape with no hood, (b) his black cloak with the cowl up.
2. The second suit. White and pale grey with black trim. The same two versions of the cloak.
3. The last suit. Red, white and gold, the richest of the three: he has taken a throne. The same two versions.
4. Robes for a master mage. Deep purple cloth, no armour plates, a long open coat over a robe. Hood down.
5. A dark powered suit. Keep only the cowl and the cape from the old one and design the rest new: gunmetal plates, thin lit seams, no chest light in a circle or triangle.
6. A guard machine. Heavy, broad, plainly not a person. A new head: a smooth steel hood with one lit slit. It walks, swings and stands guard.
7. A false Gatekeeper. From a few steps away it is the first suit, version (b). Make a second state where the hood has split down the middle and the workings behind it show, lit from inside.

For 6 and 7 also send keyframed moves in the Blockbench file: idle, walk, attack, cast, and for 7 the hood splitting open.
```

Attach with it the six pictures in the `for-gemini` folder beside the plan (his white look, his older dark look and our Rig's suit), and Gemini's own seven looks from the jar on your PC.

## 7. How the pieces fit the code

- `TheGatekeeper` extends `StarlightBoss` and picks moves with `Behaviors.Phase`. New spells are new phases, gated by stage and by whether it's the fight to the death.
- The three-part bar can use `BossStages.show`, which is public. He doesn't need to become a `StagedBoss`.
- Pinned: `BossPosture` already brings a boss to his knees.
- The suit: `WreathSuitMesh` has Ashen Eclipse drawn, but `WreathLayer` only fits a player's model. He needs a layer of his own over the same mesh.
- In PR #4354 `SigilWreaths.worn`, `charge` and `CAPACITY` are public already.
- The drain: `SigilWreaths` keeps charge from 0 to 1000 on the item. Kingdoms reaches Powers by `PowersCompat`, so Powers needs one new public call for it.
- `strikeable` only lets him hit his one foe. The false ones need their own rule for who they may hit.
- World Breaking and World Making live on the ] wheel beside any power. His power is a normal `Power` with R, G, V, B, a mode and an ultimate.

## 8. The sceptic

- **It's a lot.** Twelve steps, and about 30 spells. The first three are the fight he asked about, and worth playing before the rest.
- **He could stop being fun.** A boss who parries, shields, drains, trades places and freezes you can feel like waiting. Hence one guard at a time, and holds of a second and a half.
- **Many of his spells look like powers we have.** They should reuse those effects where they can, and be told apart by his black tendrils.
- **The false ones are the riskiest part to balance.** With one player they must not make it three against one the whole time, so they come and go.
- **The film may move on.** This follows version 7. If the suit's moment changes there, step 3 changes with it.

## 9. Checked, assumed, not checked

- **Confirmed** in the code at 52ab87c77: everything in sections 2 and 7. From PR #4354's branch at 37d55f949: what the black wreath does and that it falls in stars. From the original pick page: what each spell does and what we already have like it. The combination count was worked out from its own list of parts.
- **Assumed:** that "the gatekeeper's current black cloak color scheme" means the dark blue, black and silver look he had before Dec 28. That his false selves can share his model without slowing a fight.
- **Not checked:** nothing was run in the game. Andy sent the jar (the-gatekeeper 0.4.0) after this was written, so later steps can start from its own numbers. Work in T3 Code that hasn't been pushed can't be seen from here.
