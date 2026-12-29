# The Farwatch wreaths: nine sigil wreaths, one for each element

Status: **approved by Andy 2026-12-28** (the lore, and every suggestion in section 8), then changed by him the same day from rings to
**sigil wreaths** (section 0). Step 1 is built with its suit (PR #4353), and step 2 (branch `claude/eight-wreaths`); the rest isn't.
Picks: `docs/vault/Live/Picklists/Farwatch-rings pick-list.md` (2026-12-28, 71 of 73 rows, all 17 questions). Written against `origin/master` at 94ad6dfe76.

## 0. From rings to wreaths (Andy, 2026-12-28)

> "I'd like to change the idea from rings to sigil wreaths, each in their own color, a small contained sigil, that when equipped as a bauble
> materializes over the chest, and then materializes the energy suit at will."
> "go with your suggestions and build the azure hope wreath but build all the suits without headgear, it should all just be the suit."

**Wherever the rest of this plan says "ring", read "wreath".** What that settled:

- **Slot**: the amulet slot, so one wreath at a time, and a wreath instead of an amulet. That drops `sys-two` (two at once).
- **Worn**: the wreath's powers work whenever it's worn. It hangs over the chest and turns, and the amulet's eye button hides it.
- **The suit**: called and sent back from the skill bar. It protects (8 armour and 4 toughness, 60% beside a power) and drains the charge,
  about eight minutes from full. It goes back when the charge runs out. **No headgear on any of them.**
- **The suits changed the same day** ("what if the wreath imbued the actual armor sets the watchers wear?"): each is now a Fantasy Armor set in the
  wreath's colour with its trim alight (`client/wreaths/WreathFantasyArmor`). What the next line describes is drawn only without that mod.
- All nine suits and wreaths are drawn and animated already (`client/wreaths/WreathSuitMesh`): earth's slabs from the ground, water pouring out,
  fire burning outward, five strikes of lightning, blood's veins then plates then thorns, a wind, crystal, ash, a climbing line of light.
- So step 6's harness is done and needs no model from Gemini. Left of step 6 is the Shoulder Beam. In section 6 the ring icons and the
  harness are no longer needed; the beacon still is.

## 1. What Andy wants

Nine rings, one of each in the world, that call to somebody by what they've done. In his words:

- "they should also relate to the elements rather than emotions"
- "it is stronger for those without a power. The xeno band should work in the same way, as it is a bauble that empowers you while equipped"
- "they should also drop in meteors if noone in game has that one"
- Resolve: "should be on our druid farwatcher". Hope: "mage farwatcher"
- The white ring is the one a Solmeri can wear: "this is the only one they can use"
- Ring flight: "the higher speeds are good for space travel"

Not picked, so left out: the Solmeri Sovereign Core and the Codex.

### The nine elements

Our magic has nine (`List.of("water", "fire", "earth", "air", "lightning", "ice", "restoration", "death", "blood")`), so each ring
gets one. The names stay Gemini's, as picked.

| Ring | Element | Why it fits | Starts with |
|---|---|---|---|
| Verdant Resolve, green | Earth | Aegis, Ground Slam, standing firm | The druid of the Farwatch |
| Azure Hope, blue | Water | Mending, cleansing, putting out fire | The mage of the Farwatch |
| Crimson Wrath, red | Fire | Every one of its powers burns | A villain |
| Amber Dread, yellow | Lightning | Strikes from afar, and its yellow is our lightning's | A villain |
| Ochre Avarice, orange | Blood | It takes what others have. Blood is forbidden, so a villain suits it | A villain |
| Indigo Mercy, indigo | Air | Blink, Exchange, pulling a friend to you | Nobody: it calls a player |
| Violet Devotion, violet | Ice | Crystal shuts a foe in ice | Nobody: it calls a player |
| Ashen Eclipse, black | Death | Raising the dead, Reap, Drain | A villain |
| Starlight Dawn, white | Restoration | Healing, and burning the undead | Nobody: the seven, or a Solmeri |

The rings that help or fight each other already line up with this. Water calms fire (Hope and Wrath), water feeds earth (Hope and
Resolve), earth grounds lightning (Resolve and Dread), fire fights ice (Wrath and Devotion), and death fights restoration (Eclipse and
Dawn). The weakest fits are Avarice as blood and Devotion as ice; swap those first if any feel wrong.

## 2. The lore (Andy approved 2026-12-28)

In `Lore.md` under "Fallen stars":

> **The nine rings**. Most stars that fall are only iron. Nine that fell long ago had something awake in them, and each took after the
> first thing it touched. One went into a hillside and one into the sea. One dropped down the throat of a burning mountain. One was struck
> by lightning the whole way down, and one never landed at all until the wind was done with it. One lay under the ice on Glacia. One came down
> on a battlefield, among the wounded, and one in the deep dark, where nobody who went to look came back. Whatever was left of each had drawn
> itself into a ring. A ring wants somebody to wear it, and it's particular: it goes by what you've done, not what you say about yourself. It
> comes in a dream first, then through the air. If nobody has it, it goes back up, and falls again somewhere else. The ninth came down on
> Solmere, and everyone there who had been hurt was well by morning. The Solmeri will tell you power has never once come to one of them. Ask
> about that night and they stop laughing.

It touches these, none of which it edits:
- **The crater spider**: star iron "is soaked through with the Quiet One's mana". That's why a star can have something awake in it.
- **Nothing to answer**: power "has never once come to one of the Solmeri". The white ring breaks that, as picked. The last lines are how.
- **The forbidden arts**: Death and Blood are crimes everywhere. So wearing Eclipse or Avarice where a realm can see should count as one.
- **Called in a dream**: how a ring first reaches you.

## 3. What's already ours, and stays

- **The Farwatch** (`power/zfighter/farwatch/Farwatch`): fourteen people, one of each, who die for good and are replaced after 30 days
  (`HEIR_DAYS`). **None is a druid or a mage.**
- **The Star-Iron Token** (`StarIronToken`): what makes you one of them. A ring is something else, and gives no place among them.
- **The Gatekeeper** (`kingdoms/.../starlight/boss/TheGatekeeper`): he already talks, trades and fights, "in earnest" once he's faced with
  what he did. The rings hook into that fight. He's never replaced by the jar's boss.
- **One in the world**: `XenoBands` already does this for the Xeno-Band, down to it going "back among the stars" when it's lost. The rings
  copy how it keeps count.
- **Bonds** (three at most), the two ring slots in `Baubles`, `WornLooks` for drawing a ring on the hand, `DreamCall`, `FallingStars`,
  `FlightRoll`, `GravityMeteorCrater`, the skill bar (`SpellContainerSourceMixin`) and deep space (`SpaceFlight`).

The jar's code isn't dropped in. The main reasons: it never looks in our ring slot, only 8 of its 52 deeds are noticed, passing a ring on
copies it, its summoned skeletons can turn on you, and it cancels weightlessness on every player who isn't ring-flying.

## 4. Steps, most noticeable first

Each step is a PR of its own. "Check" is what proves it.

1. **One ring, start to finish (simplest first step).** Azure Hope: found in a fallen star, worn in our ring slot, bonded, its four powers and
   its passive on the skill bar, charge kept on the ring and refilled slowly at rest. The world's count of the nine is in from the start.
   *Check: game tests that it works from the ring slot, does nothing unbonded, and that a second one never falls while the first is out.*
   **Built.** As built: one star in four holds it while nobody has it (`WatchRings.STAR_CHANCE`; stars are rare). The Ward stands two
   seconds instead of one instant, so it can be timed. Death's cost in charge (`sys-deathloss`) is in already. Left for step 2: the ranks
   (`sys-conviction`), and Resolve gaining charge near Hope, since there's no Resolve yet. A ring made in creative isn't the world's one
   until somebody wears it in survival.
2. **The other eight and their powers**, by the table in section 5. *Check: a test for each power that friends are helped and foes hurt, never the other way round.*
   **Built**, all eight and all their powers, with the ranks, the pull of one wreath on another, Wrath's curse and Dawn's rule. As built:
   - Until steps 3 and 4, every one of them falls in stars, the villains' too. Dawn only falls while somebody who could wear it is on.
   - Ranks go by hours worn (0, 1, 3, 8, 20), not deeds: +6% strength and -5% cost each. Crimson Wrath clings by Kingdoms' own clinging curse, so a
     priest can lift it. Without Kingdoms it doesn't cling.
   - Avarice's and Eclipse's powers are the forbidden arts' crime when seen, not wearing them.
   - Mercy fills at a vanilla beacon for now. Its staff, and our own beacons, are step 8.
   - `all-water` is in: any wreath lets you breathe under water, for a little charge.
   - Left for later: Eclipse's call from the deep dark and `sys-hardcore` (step 4, with the villains).
3. **How a ring finds you.** Deeds, then the dream, then it flies in; take it out of the air or walk away. Falls in a star when nobody has it.
   Handing it to somebody moves it, never copies it. *Check: tests for accept, refuse, hand over, holder gone.*
   **Built** for Resolve, Hope, Mercy, Devotion and Dawn. As built:
   - 27 deeds, never told, worth 100 to be called, and at most 40 from one kind in a day (`WreathDeeds`). No one kind can do it in under three days.
   - A wreath calls nobody who already carries one, but for Dawn. It is made only as it's taken, so a crash can't lose it.
   - The 14 days count only while the server runs (gamerule `jaymospowers:wreath_days_away`, 0 for never).
   - Andy: "keep the villains' wreaths silent until the villains exist". So Wrath's, Dread's, Avarice's and Eclipse's deeds, Eclipse's call from
     the deep dark and `sys-hardcore` come with step 4. Those four still fall in stars.
4. **Who has them to begin with.** The druid and mage of the Farwatch (Bryony and Cael, both new), and the four villains. The blood witch
   with Avarice spawns in one of the vampire holds: the haunted castle (`CastleCourts`) or the hill palace (`HiddenCourt`).
   **Built: the druid and the mage** (`WreathKeepers`). As built:
   - Nobody else can have Resolve or Hope while Bryony and Cael live and have them. One a player has, or has had, never goes back to them.
   - They hand it on after four meetings, to somebody who has helped to stop a world as one of the Farwatch or has the wreath's own deeds in them.
     Never to one who carries a wreath, nor to the Solmeri's blood.
   - They wear the wreath and its suit, and fight with Ground Slam and Mend.
   **Built: the villains** (`WreathKeepers`, `VillainWreaths`). As built:
   - Wrath: the tyrant who leads a raid on a kingdom, whichever he is, but never Hask. Dread: the ruler of the Wroth's most grown hold (`WrothLord`), while
     they rule. Avarice: one blood witch at a haunted castle's court (Kingdoms' `CourtWitch`). The hill palace hasn't one: a wreath over somebody's chest
     would give away a court that hides. Eclipse was the Gatekeeper's already.
   - Only a player's win lets one out into the world. Killed by anybody else, whoever comes after has it. One a player has, or has had, never goes back.
   - Two powers each, one close and one far, as strong as a player's and seen coming for about a second.
   **Built: the villains' calls** (`WreathDeeds`, `WreathCalls`). As built:
   - All nine call now, each only while nobody has it. The four's deeds are fire, lightning, blood and death, and are never told.
   - Eclipse calls only those who died in the deep dark or were left for dead there.
   - `sys-hardcore`: in a hardcore world, the death that would be the last is a coin toss (`WreathCalls.raises`). It is asked where a heart crystal would be,
     after one, so an execution, lava, the void or a beheading is still the end.
5. **Flight.** Gears, the boom, landings and craters. **Top gears open only in deep space.** Near ground it stays under `TerrainAhead`, which
   already stops fast flyers outrunning the world. Craters use `GravityMeteorCrater` and leave towns' ground alone.
   **Built** (`WreathFlight`, `WreathFlightClient`). As built:
   - Double-tap Jump in mid-air to hover (gear 0); Sprint to cruise (gear 1); Sprint + scroll to shift gears (1-3 in air, 4-5 only in `DEEP_SPACE`).
   - Breaks the sound barrier on gear 3 in atmosphere with Wind's sonic boom and `Shakes.heavy` (silent in deep space's vacuum).
   - Hard landings throw nearby foes back (sparing friends and bosses); full-speed crashes dig a crater via `GravityMeteorCrater` (leaving towns and claimed land alone).
   - A charged wreath also keeps its wearer breathing in deep space, and `TerrainAhead` skips its 20-tick render-section throttle in deep space so top gears can open up.
6. **The Starlight Harness and the Shoulder Beam**, with the merged beam. Needs Gemini's model (section 6).
   **Built** (`WreathBeam`, `move_wreath_beam`): the harness/suit was already done in section 0; the Shoulder Beam toggles from the skill bar, reaches 48 blocks in the wreath's own `MagicFx.beam` colour for ~25 seconds from full charge, joins `BeamClash`, and merges either solo (sneaking with the wreath suit up) or with an allied wreath bearer firing nearby along the same aim.
7. **The Gatekeeper's ring.** He wears one when he fights in earnest, his Power Absorber drains yours, his false Gatekeepers go for ring
   bearers first, and the swap key. **Built in steps 1 to 3 of `docs/Gatekeeper-Plan.md`**, all but the swap key, which comes with his power in its step 9.
   He has Ashen Eclipse till somebody beats him for it, and no star holds it while he lives.
8. **Beacons, the Citadel Core, the staff and the gilding**, each with a way to get it.
   **Built** (`WreathBlocks`, `WreathBeaconBlock`, `CitadelCoreBlock`, `WayfarerStaffItem`, `tools/gen_wreath_blocks.py`). As built:
   - Nine knee-high star-iron brazier beacons crafted from star metal, amethyst and an elemental focus; refill matching wreaths within 8 blocks in ~5 s (Indigo Mercy at any beacon).
   - Star-Iron Citadel Core crafted from meteoric iron, star metal and a nether star, and placed at the centre of the Farwatch Station's round table; refills every wreath within 16 blocks and empowers nearby beacons.
   - Wayfarer's Conduit Staff crafted from star metal, meteoric iron, a breeze rod and amethyst; casts Blink, Solace (Sneak + use) and Exchange (use on a creature), refilling at any beacon or drawing at half cost from Indigo Mercy.
   - Solmeri Gilding crafted from gold ingots and star metal (8 per craft), in 16px Reason-style art.
9. **The Xeno-Band as something you put on and take off** (its own PR; see question 1).
   **Built** (`XenoBandItem`, `XenoBands`, `XenoformPower`, `Powers`, `Baubles`). As built:
   - Both the Xeno-Band and the Rival Band are wrist baubles (`Baubles.Kind.WRIST`, no bond required). Once on, a band stays on until it's mastered (all four abilities learned), or the star smith, an Ocellan, takes it off (Andy, 2026-12-29); beside another power it teaches nothing, so there only the smith can. Existing wearers from older saves are migrated into the wrist slot on join.
   - Someone with no power gets the full band (full charge, mastery, ascension, Ultimates), with their Xenoform mastery and fate remembered across taking it off and putting it back on.
   - Someone who already holds another power can wear the band at half charge (`XenoBands.BESIDE_CHARGE`) and without Ultimates; their own power, mastery and fate stay untouched and return the moment the band comes off.
   - Aliens, reforges, modules, skills and looks are mirrored onto the worn band stack as they change, so removing, swapping, dropping on death or tearing off a downed wearer preserves everything without duplicating the band.

## 5. Every row picked

### Rules for all of them
- **Strength.** Full strength for somebody with no power, 60% for somebody with one (a first number, to tune in play).
- **Bosses and players.** Reap's killing blow, Exchange, Enthrall and Crystal never work outright on bosses. Enthrall never works on players.
- **Friends** are people on your side, not every animal in range. Rescue only pulls people and pets.
- **Looks.** Each power gets its element's effect from `MagicFx` or `Fx`, in the ring's colour. The jar draws most of them as nothing.

| Rows | What we build |
|---|---|
| `res-*` (5) | Costs a quarter less. Steadfast clears only bad effects. Force Blast spares friends. Aegis is a dome you can see. Slam throws up stone |
| `hope-*` (5) | Slow healing, and Resolve nearby gains charge. Sanctuary is a circle that stays and keeps monsters out. Ward turns only foes' shots |
| `wra-*` (5) | Stronger the more hurt you are. Plasma, Eruption, Raging Charge and Burst all burn, and spare friends |
| `dre-*` (4) | Terror makes them run. Cage is bars of lightning. Spikes come up from the ground. Searing Fear |
| `ava-*` (4) | Covet leaves other players' drops alone. Plunder takes coin or what they hold. Hoard's echoes fight for you. Grasp |
| `mer-*` (6) | Refills at any beacon. Blink checks you'll fit. Exchange, Rescue, Solace, and the staff |
| `dev-*` (5) | Friends near you mend and hit harder. Crystal shuts them in ice until it breaks. Enthrall, Devotion, Embrace |
| `ecl-*` (6) | Never drown or wither. Drain. Rise's dead obey you. Reap, Harvest, and The Long Dark, when the sky goes dark |
| `daw-*` (6) | Stops you dying while it has charge. Life and Radiance heal friends only. Purge, Bloom, and The First Dawn |
| `all-*` (8) | Beam and merged beam, harness, gears, boom, landing, craters, breathing under water |
| `sys-conviction`, `sys-two`, `sys-interplay` | Five ranks. Two rings use both ring slots and two of your three bonds. Opposites weaken each other |
| `sys-wrath` | Won't come off without Hope: a real curse, on top of `Bonds`' curses |
| `sys-mantle`, `sys-deathloss` | Handed over in person. Dying costs a quarter of its charge |
| `sys-deeds` | 52 deeds, rewritten from feelings to elements (see below) |
| `sys-darkdeath`, `sys-hardcore` | Eclipse calls those who died in the deep dark, and may raise you in hardcore, only while nobody has it |
| `blk-*` (4) | Beacon, Citadel Core and gilding, with new art for the rings and beacons |
| `gk-*` (4) | Step 7 |

**Deeds** stay unspoken, as our awakening deeds do: nobody is told what they did. A few of each, all rewritten in step 3: earth, a fall
survived or a field planted; water, somebody cured or pulled from drowning; air, a long flight or a friend caught; ice, a night frozen
through or a companion kept warm. The four villains' rings call by theirs only once they're free.

## 6. For Gemini: the models

Paste this as it is:

> Make three sets of art for a Minecraft mod. Everything must be your own work: nothing traced or copied from another mod, film or comic,
> and no Lantern Corps symbols.
>
> **1. Nine ring icons**, 16x16 PNG with a clear background. A band of dark star iron with a stone set in it, drawn at the same three-quarter
> angle as the ring attached. Give every ring its own setting, not one ring in nine colours:
> earth (green, rough stone and root), water (blue, a drop held in a wave), fire (red, a cracked ember), lightning (yellow, forked prongs),
> blood (orange-red, a thorned band), air (indigo, an open swirl), ice (violet, a jagged crystal), death (black and ash, a hollow socket),
> restoration (white and pale gold, a small sunrise).
> Also send each as worn on the hand: 64x16 PNG, laid out like the second file attached.
>
> **2. A ring beacon**, one Blockbench block model with nine textures. An old brazier of star iron about knee high, with a flame or stone of its
> element floating in the bowl. It must fit in one block, using 16x16 or 32x32 textures. Send the .bbmodel and the PNGs.
>
> **3. The Starlight Harness**, a suit made of light worn over the player. Build it as thin plates on the normal player skeleton (head, body,
> both arms, both legs), with nothing hiding the face. It must follow the player's own joints: no extra bones for arms or legs. One model in
> greyscale, so the mod can colour it, and a second texture showing only the parts that glow. Send the .bbmodel, both PNGs, and pictures of
> the front, side and back.

Attach with it: `textures/item/bauble/delvers_ring.png` (16x16) and `textures/entity/worn/delvers_ring.png` (64x16).

## 7. The sceptic

- **One in the world against "any player it calls".** With Resolve and Hope on Farwatchers and four on villains, only Mercy and Devotion can
  call anybody on day one. That's three quarters of the powers locked behind a fight. On a small server it makes each ring matter. It also
  means one player could hold two for good.
- **Somebody can sit on a ring.** So a ring leaves whoever hasn't been on for a while. The number is a setting; 14 real days is my suggestion.
- **Dawn needs the seven.** With one of each, that means having worn each at some time, not all at once. A Solmeri can also be called
  straight to it, so they will often get there first.
- **The band and the rings aren't alike today.** The band "closes round your wrist and never opens again" and refuses anyone with a power. It
  gives a whole power, with dozens of aliens, where a ring gives four moves. Letting it sit beside a power needs its own limits.
- **The names are still feelings.** Azure Hope as the water ring reads well. "Ochre Avarice" as blood is a stretch.
- **Size.** Nine steps and about fifty powers. Step 1 is worth playing before the rest is built.

## 8. Questions for Andy (all answered 2026-12-28)

> "lore approved, go with your suggestions and build Azure Hope first and the avarice with should spawn in one of the vampire holds"

So each *Suggested* below is what we build, and the Avarice witch lives in a vampire hold.

1. **The Xeno-Band beside a power.** Should somebody with a power be able to wear it? *Suggested: yes, at half its charge and without
   Ultimates. Taking it off gives your own power back. Somebody with no power gets all of it.* This changes your older rule that it never opens again.
   *Since then (Andy, 2026-12-29): it stays on until it's mastered, or the star smith takes it off.*
2. **The druid and the mage.** New members, or do two of the fourteen change? *Suggested: two new members, Bryony the druid and Cael the mage,
   making sixteen places at the table.* The names are mine to start with.
3. **When do their rings call a player?** *Suggested: when they die, or when they've come to trust you enough to hand it on.*
4. **Who has the villains' rings?** *Suggested: Wrath, a Warrior-born tyrant. Dread, the strongest lord in the Wroth. Avarice, a blood witch.
   Eclipse, the Gatekeeper himself, which is also the ring he wears in his last fight.*
5. **Is the element table right,** above all Avarice as blood and Devotion as ice?

## 9. Checked, assumed, not checked

- **Confirmed** in the code at 94ad6dfe76: the fourteen and their gifts; the nine elements; the band's rules (`XenoBandItem`, `XenoBands`); the
  Solmeri's (`HeavyBlood`: nothing but the band reaches them); three bonds and two ring slots; the Gatekeeper's earnest fight; `TerrainAhead`.
  From the jar's code: every power, the 8 deeds of 52, and the faults in section 3. No open PR touches the rings.
- **Assumed:** that a ring's powers can sit on the skill bar beside a class's skills without crowding it. Weapon forms already do.
- **Not checked:** nothing was run in the game. How ring flight feels at high gears in deep space, and whether the server accepts moves that
  fast, need a test in step 5.
