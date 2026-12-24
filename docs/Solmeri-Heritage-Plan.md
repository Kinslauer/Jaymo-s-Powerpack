# Plan: the Solmeri as a heritage, and their power

Andy, 2026-12-24: "they should all have a similar valor", "similar to the gold warrior plate"; "it's part of why they are so
strong, scratch that they are z fighters, the power is just similar. maybe another list on how we can flesh solmeri out into a
heritage with more to the valor power". Built so far: steps 1 and 2 below. The people themselves: `docs/Hidden-World-Plan.md`. The art:
`docs/Solmere-Art-Brief.md`, part 3.

## Andy's answers
From https://claude.ai/artifact/1Vd1uzQVt2MvdaeySoW6aP and https://claude.ai/artifact/XAeRJ3yBEhLbCeQdctj1H4.
Text in quotes is Andy's; the rest is the option Andy picked.

**The power**
- It is called **Gravitas**. It is their own power, which looks and works like Valor.
- Every Solmeri has it, children too. How far up the arm it goes differs from person to person: some ordinary ones have more than a
  warrior. "they comment on it often, the one source of pride and ego among solmeri".
- It is real strength, on top of what they have: the shares of Valor's ranks (Tempered 29% less harm and 22% more dealt, Steeled 35%
  and 30%, Unbroken 40% and 40%).
- It shows when they fight. It runs on nothing: no bar and no ki.
- Same gold, three shapes (bands, scales, long plates), yours for life. Bands block better, scales turn some blows aside, long plates
  hit harder.
- Only whoever rules has the glowing lines: the ruler, or the player who holds the throne.
- It grows through fights won alone; beating someone stronger counts most, helpers make it count for little.
- Enough harm at once cracks a plate off with a clang, and that part of the arm is bare until the next day.
- It covers a held weapon, and at the very top reaches the chest. Both need more art.
- On the heritage key, **All of It**: for ten seconds the plates cover everything and nothing throws you back, then they are gone for a
  minute.
- It glints for a moment after a win or a compliment.

**The player**
- Beating their ruler wakes the blood. Your own blood changes only in your next life, as with other earned bloods, but you have the
  plates from then on.
- Weak at first and grows into it: the plates start at the hands.
- Short flights at first; free flight once the plates reach the elbow.

**Pride**: two who meet show their arms and the lesser one looks away or picks a quarrel; they judge you by yours; children show off
their hands; you can measure yourself against one, arms locked and no blood.

**The body**: heavy ground does not slow you, and elsewhere you feel light, jump higher and carry more; you throw people through walls,
more of them as the plates spread; you mend once a fight is over; a drop from high up hurts whoever is under you and not you.

**What it costs**: poor with ki (blasts cost more and do less); being downed or running from a fight sets the plates back a step for a
day; long away from heavy ground weakens you until you train or visit; always hungry; now and then a Solmeri comes to test you.

**Kinds**: city-born, island-born (dark, rough bronze), the blood that stayed (thin, broken plates). A start of their own. Marriage and
children, who have golden hands from birth. Three paths: guarding the ring, sailing, wanting the throne.

**The numbers** (https://claude.ai/artifact/VuMZcEmymuEmf2BHRGjfQS, answered 2026-12-24)
- On the Solmeri: most ordinary ones to the forearm, 1 in 5 the whole arm, 1 in 20 the shoulder; warriors from the forearm, 1 in 4 the
  shoulder; the ruler all. One blow worth a twentieth of their health cracks a plate off, until the next day: "they complain often about
  broken plates". Bands 10% less harm, scales turn 1 blow in 6, long plates 10% harder.
- Growing from the hands to the shoulder takes about 150 fair fights won alone; a Solmeri warrior counts as five.
- Before the elbow a flight lasts eight seconds, longer with each step.
- Away from heavy ground you jump two blocks and fall harm starts twice as high up.
- Carrying more: people, carcasses and heavy blocks cost you no speed, and your pack has one more row.
- Someone you throw goes through one wall at the hands, up to four at the shoulder.
- You mend a heart every two seconds from ten seconds after the last blow.
- Blasts cost twice as much ki and do half the harm.
- Twenty game days away from heavy ground, then a step lost every ten, never below the hands. Solmere or heavy training puts it right.
- Only fighting makes you hungrier.
- A Solmeri comes to test you about every twenty game days.
- Lose the throne and you keep the plates; the glowing lines go out.

**The blood** (https://claude.ai/artifact/RCHA2L66ZXwLoAU3YRjEhs, answered 2026-12-24)
- Courting: once you have earned your stay, like anyone else; a kind word about their arms goes further than a gift. Any grown Solmeri but
  the ruler. You ask them where to live: home with you, or on Solmere where you visit.
- Children: golden hands every time, whatever blood they take; one Solmeri parent is enough. The gold climbs only on heavy ground: raised
  on Solmere they reach what other Solmeri have, raised at home it stays at the hands. A player without the blood who won the throne can
  have some Solmeri-born children.
- Body: built like anyone; nobody can tell until the arms show. Points: Might and Grit.
- Towns don't mind until they see the gold, then keep their distance for a while; nobody knows what it is.
- Starts, pickable once you have won the throne in an earlier life: city-born in the great city, island-born on the wild islands, stayed
  blood in an ordinary town. Born on Solmere you are one of them and may stay; the throne must still be won.
- Kinds: city-born as built; island-born start a step further up, but the city treats them as ringward; stayed blood never gets past the
  forearm, but time away from heavy ground costs it nothing.
- Paths: ring: harder to hurt near water and against beasts; sailing: longer and faster flight; throne: gold grows faster from duels.
- Testers: a win counts as a Solmeri warrior does, a loss sets you back a step for a day. You can turn them away; they leave unimpressed
  and the Solmeri talk about it. Measuring arms gives bragging and a little growth once a day (about a fifth of a fair fight).

## Where it fits in the code
- The look: `ValorLook` and `ValorPlates` (Kingdoms client) draw a coat and plates from a look, a rank and a shape. Gravitas needs its own
  data beside `Valor.VALOR`, because `Valor.unbound` refuses Valor to a player who is a Z Fighter.
- Giving it to the Solmeri: `Workers` sends them to `ZFighterFolk.step`, which never reaches `ValorFolk.step`, so none of them can roll a
  Valor today. It is given where `Solmeri` sets a standing.
- The blood: a new `Heritage.Kind`, appended last (ordinals are in packets and life stories), earned; `BloodWakes`, `HeritageVariants` for
  the kinds, `HeritageKits` for the move and flaws, `HeritagePaths` for the three ways, `LifeStory` for the start, `VillagerHeritage` so
  only Solmeri and their children are ever born to it.
- Ki cost and strength: the way `ZFighterDivineGrace` is hooked from `ZFighterPower`. Walls: `WallBreak`. The throne: `SolmereThrone`.

## Order (one pull request each)
1. (Built) Gravitas on the Solmeri: the look, the strength, cracking, the ruler's lines, and their talk about it. `Gravitas` (Kingdoms)
   holds and gives it, `ValorLook` and `ValorPlates` draw it, `SolmereArms` and `SolmereTalk` (Powers) are their pride in it.
2. (Built) Gravitas on a player who has held the throne: `GravitasPlayers` (Kingdoms: growth, setbacks, flight, falls, mending, All of
   It), `SolmereArms.strong` and its neighbours (Powers: walls, throws, weight, ki), `StrongRow` (the extra pack row). Settled while
   building: a player's plates crack at a quarter of their health, because a twentieth of twenty is one point and any hit would do it;
   running is being 24 blocks from something that hurt you in the last 15 seconds and is still after you; the extra row is the
   player's own and opens on the backpack key; All of It covers the arms and shoulders until step 5's chest art.
3. (Built) The heritage: the blood, its body and flaws, the wake at the throne, the next life, marriage and children. `SolmeriKin`
   (Kingdoms) holds courting, where they live, the children and the towns. Settled while building: a kind word is worth 15 hearts, once
   a day; "raised on heavy ground" is more than half of growing up; towns mind for a day after seeing it from within 24 blocks.
4. (Built) The three kinds, their starts, the three paths, the ones who come to test you, and measuring arms. The kinds are looks of the
   blood (`HeritageVariants`: city-born, `ISLANDBORN`, `STAYEDBLOOD`), the paths are in `HeritagePaths`, the testers in `SolmereTesters`
   (Powers). Settled while building: each kind wakes in its own place on the one Solmeri start; the Keeper of the Ring opens at 30 beasts
   or fights by water (within 6 blocks), the Sailing at ten minutes in the air or aboard, the Wanted Throne at two duels won; every step
   of the ring is 4% off near water and 4% off from beasts, of the sailing a fifth longer and 5% faster, of the throne a fifth more from
   a duel; a tester comes by day, in the open, in the Overworld; monsters blundering into their fight do nothing to them; being turned
   away is talked about for ten days; measuring arms goes to whoever's gold climbs further, a coin toss when even, and is worth 20 of a
   fair fight's 100 either way, once a day.
5. The plates over weapons and the chest, once that art is drawn.

## Settle before building
- More art for Codex: the island-born and stayed-blood plates, the weapon and chest covers.

## Lore (all four approved by Andy, 2026-12-24)
**Gravitas.** The Solmeri do not call it Valor. Their word is Gravitas, and they say it the way other people say a family name. The first of them to stand upright on the heavy ground found their hands had gone the colour of old gold, and that the gold did not break. It has come to every one of them since, before they can walk. How far it climbs is nobody's gift. They say the ground only weighs what a person is worth. So they look at each other's arms before they look at each other's faces, and nobody on Solmere has ever been told that it might be only the ground.

**The island-born.** Past the ring of sea live the island-born. When the sea was carved, some of those who carved it had their homes on the wrong side of it, and the city did not send for them. They have hunted the great beasts out there ever since. Their gold is dark and rough, like metal nobody has polished. In the city they are called ringward, which is not a kind word. The island-born call the city people dry.

**The blood that stayed.** Not everyone went up. There were some who would not leave a sick mother or a field half cut, and the city went without them and did not say goodbye. They took other names and told nobody. The gold thins without the heavy ground. In most of their line it never shows at all. But now and then, in some town that has never heard of Solmere, a frightened child's hand shines through the cracks of something that was once whole. The old ones cover it with a sleeve and say it is nothing.

**The bell.** The sea was carved from both sides. One crew dug outward from the city and one dug inward from the far bank, until there was only a wall of rock between them that a child could have kicked down. The far crew had their homes out there, and on the last night they went back to them to sleep. A bell had been hung on the last landing to call them across before the water was let in. The city teaches that it was rung, and that they chose not to come. A boy of sixteen had hold of the rope that night. He was told to let go of it.
