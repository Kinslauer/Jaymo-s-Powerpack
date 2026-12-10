# Traveller NPCs: folk who come to your home and stay (plan)

Draft for Andy, 2026-12-06. No code yet. Andy answered the questions the same day: his answers (last section) win over anything above them.

Source: a YouTube video about someone's Minecraft NPC mod in the style of Animal Crossing's villagers
(https://www.youtube.com/watch?v=8jhsAmBn-8Y; I worked from the transcript Andy pasted, not the video). Andy's pick page:
https://claude.ai/artifact/HdJfuFiWAxfLGowJmNhDTD. The video's mod, Animal Crossing and Tomodachi Life give us ideas
only: our own names, lines, code and art.

## 1. The ask, where it sits, and the plan

### Andy's picks (23 of 24 rows; Romance left out)
- **The people:** hand-written personalities (the video's Sunny, Elegant, Night Owl, Tough, Energetic, Stupid, maybe
  Sassy; "hundreds of lines" each, no AI lines); pre-made named characters; NPCs die for good.
- **Professions that help, not trades.** Andy's note: *"we will replace the villagers though."* Champion (no mob
  spawns near their home; note: *"a non magic version of wards"*), Explorer (finds biomes and structures), Dog
  Whisperer and Cat Fanatic (raise and find new breeds), Guide (teaches the mods in game), Nurse (heals you),
  Necromancer (brings back a dead NPC you befriended, at a price; note: *"has a reaper spirit, and death magic"*).
- **Places:** a Landmark block (name, type; NPCs remember it, go there, talk about it); a song for each landmark.
- **Daily life:** idle activities (reading, running, squats, sitting); personality picks the activity; musicians play;
  a yearly calendar of events (the video's Christmas and Halloween); holiday outfits.
- **Getting them:** they turn up at your base at random; befriend them, offer a house, convince them to stay;
  favourite items to gift.
- **Relationships:** friendship with the player; NPCs grow close to each other (Tomodachi-style drama).

### What players should see
The video's own goal: a solo world that feels lived in, a reason to keep building. In our pack: you put down a home,
mark its places (a hearth, a well, a library, a training yard), and over the weeks strangers come up the road. Some you
win over and give a house. They live their days among the places you built, help you in their trade, fall in and out
with each other, keep the year's feasts with you, and can die.

### Who it's for
Everyone, from the first days: a player's own home, away from the realms. It matters most to the solo player and to
the builder. It is the first system that brings people to **your** place rather than taking you to theirs (today
`Homes` fills a *settlement's* houses, `GiftHouses` builds *you* a house in a town, `Settlers` puts orcs and goblins
in *villages*).

### Where it lives in the lore
- **"The cottage villages"** (Lore.md, Daily life, approved 2026-12-02): villages with "no king", that keep "their days"
  (school, kite hill, bandstand). A home a player starts is the smallest of these, and the wayfarers are how it fills.
- **"Folk talk"** (approved 2026-12-03): *"people know one another by what they like and what they can't abide, and a
  newcomer learns it the same way: by asking, by watching ... A friend's regard is earned in steps, and each step asks
  something of you."* Favourite gifts and friendship are already this paragraph's.
- **"The pilgrims of the old road"** (new, awaiting approval) and "Goblin odd-jobs" (*"A wandering goblin walks alone
  between villages"*): folk already walk the roads; the wayfarers are more of the same kind.
- **"The body kept and the body given"** (approved 2026-11-17, The dead): *"A cleric can call the freshly fallen back
  ... a minute at most ... The old druids ... can give such a one a new body within ten days."* The Necromancer's
  raising has to sit beside these two (see the sceptic, clash 3).
- **"The Reaper"** and **"The Reaper's risen"** (approved 2026-11-14): *"they should always reanimate as the corpse that
  died"*. Andy's note gives the wayfarer necromancer the Reaper.
- **"The Wicked Harvest"** (approved 2026-11-25: *"When the year turns late and the fields are cut..."*) is our
  Halloween already. There is no Christmas in the canon (see clash 4).
- **"Those who raise the dead"**: *"court necromancers serve some realms openly"*. A wayfarer necromancer is one who
  serves no realm.

New placement paragraph (also appended to Lore.md, marked new):

> **Wayfarers** (new) (Claude's placement for Andy's Traveller NPC picks, 2026-12-06, for Andy to approve). Not
> everyone on the roads is going somewhere. Wayfarers are folk between homes: a retired sellsword, a nurse who left a
> lord's sickroom, a woman who knows every hound in three realms, a necromancer no court will keep. They come up the
> path to wherever smoke is rising and a hearth is lit, and look the place over. Where the folk are kind, the places
> are named and there is a roof with a bed under it, some of them stay. The ones who stay bring their trade with them
> and keep the feast days of wherever they were born. They make friends, and enemies, among each other. A wayfarer
> who dies is gone like anyone else, unless someone dealing with the Reaper will pay to call them back.

### What we have to build with (all from the codemap, then the class headers)
| Pick | Already there | Gap |
|---|---|---|
| Personalities | MCA personalities (`McaCompat.personality`, read by `Persuasion.personality`, Persuasion.java:76: friendly, upbeat, peaceful, extroverted, relaxed, shy, anxious, greedy, crabby, gloomy, sensitive); `Temperaments` (12, on every humanoid, Temperaments.java header) | No written line sets per personality beyond MCA's own |
| Named characters | nothing | all |
| Die for good | `Revival` (Powers) is for players; `Reaper` raises corpses as undead | What an MCA villager's death does today: **not checked** (see section 5) |
| Help, not trades | `Careers` (player jobs), `ClericHeals`, `Healing`, `Adventurers` | no helper professions on villagers |
| Champion | `CampfireWard` (monsters turn away from a lit campfire), `HordeWards` (bell on metal blocks stops hordes), `CreeperWard`, `HushWard` | nothing stops natural spawns round a person |
| Explorer | `Journal` map page, `beasts/LabyrinthCompass` (a locate) | no one who points you to a biome or structure |
| Dogs and cats | `Pets` (villagers keep cats and dogs), `RarePets` (a snowy wolf or a snow fox from far off, bragged about) | no breeds of our own, no breeding |
| Guide | Powers' `UiTips`, `BodyTips`, `GunTips` (tip cards the first time you meet a thing) | nobody you can ask |
| Nurse | `ClericHeals`, `Healing` (treatment for silver), `InfirmaryCot` | only in towns |
| Necromancer | `Reaper` (the Toll, five stages, scythe), `Necromancy`, `ForbiddenArts`, `Casters` (court necromancers are MCA) | raising someone as themselves |
| Landmarks | `HearthDays`' landmark lots (bandstand, campfire circle, school, observatory, kite hill, wishing well), only in Hearthstead villages | no block a player places |
| Landmark songs | `PlaceThemes` + client `PlaceMusic` (Medieval Music pack tracks by kind of place), `KeptMusicSetting` | no per-place choice |
| Activities | `Firesides` (seats round a fire), `HearthDays`, `CaptiveIdle`, `RoyalDress` (activity by hour), Blockbench `KeyframeClip`s for NPC actions (Decisions 2026-11-19) | reading, jogging, squats |
| Musicians | `Bards` (a tavern's lute player), HearthDays' bandstand | |
| Calendar | `Festivals` (random festival days in realms), `harvest/WickedHarvest`, Powers' `core/Seasons` and Kitchen's `season/Seasons`, `WeatherWise` (day in season) | no fixed days in a year |
| Holiday outfits | `RoyalDress` (changes at set hours), MCA clothes, Powers' Wardrobe | no holiday clothes |
| Arrivals | `Pilgrims`, `ChangedHunters`, `Settlers` (turn up at a village's edge), `ClimateVisits` (someone walks over to tell you something) | none come to **your** home |
| Offer a house | `Homes` (a finished house brings a villager), `Homesteads` (a tent's claim), `GiftHouses` | no "stay here" ask |
| Favourite gifts | `Likes` (what each person likes, learned by asking or watching) | fixed likes per named character |
| Friendship | MCA hearts, `Recollections`, `FriendAsks`, `Admirers` | |
| NPC to NPC | `Overheard` (scenes between villagers, gossip), MCA families | standing friendships and feuds |

### The three rules for living things
- **Sympathy:** every wayfarer has a name, a story, likes and fears, and can die for good; their mourners grieve
  (as `RarePets`' keeper mourns a pet). Players should feel the loss.
- **Feedback loops:** the more places you name and the kinder your home's reputation, the more come and the better
  ones stay; a home where folk die or are mistreated gets talked about on the roads (`News`, `Overheard`) and fewer come.
- **Stewardship:** they need a bed and a roof, food in a chest or a cook, and a place for their activity. Neglect it
  and they grow unhappy and leave (we already have `Spirits`' hunger and weariness).

### Obstacles
- **Writing.** "Hundreds of lines" per personality times 6 or 7, plus each named character's own. This is the biggest
  cost and it is not code (clash 2).
- **Stopping natural spawns** round the Champion: a spawn check needs a hook into the natural spawner (or a load-time
  cancel like other spawn rules in Kingdoms). To check against the 26.3 sources with the `minecraft-26-3-api` skill
  before building; not checked here.
- **Lag:** NPCs walking to landmarks across a large base: path at most once a few seconds, landmarks within a radius
  of their home only, as `Routines.freeOf` and HearthDays already do.
- **Art:** named characters each need a skin; new dog and cat breeds need textures; holiday clothes need layers.

### Roadmap (by what players notice first)
1. **Simplest first step: "Someone came up the road."** The Landmark block (name, type) and the first 6 named
   wayfarers. One turns up near a named home every few days; you talk, gift, and offer them a Home landmark with a bed.
   If you've won them over they move in, else they leave after three days. Moved-in wayfarers walk between your
   landmarks in their free time and talk about them by name. *Check:* a test world with two named landmarks and a bed:
   a wayfarer arrives (shortened timer), stays after the ask, sleeps in the bed, is seen at both landmarks, and says a
   line naming one.
2. **Their days:** reading, jogging, squats, sitting, chosen by personality; the musician plays at a Music landmark;
   each landmark's song. *Check:* over two in-game days, the reader is seen reading more than anyone else; the song
   set on a landmark plays inside its radius and stops outside; nothing plays with music off.
3. **Helpers, part one: Champion, Nurse, Guide, Explorer.** *Check:* no natural hostile spawn within the Champion's
   radius over a night (log count), spawns resume when the Champion is away or dead; the Nurse treats a wound; the
   Guide answers each of its topics; the Explorer's directions reach the named biome.
4. **Death for good and the Necromancer** (needs clash 3 settled). *Check:* a killed wayfarer stays dead after relog;
   the Necromancer raises a befriended one, paying the price, with their name, likes and friendships kept.
5. **The calendar and its clothes:** fixed feast days in the year, the wayfarers dressed for them. *Check:* `/time`
   to each feast day: the event starts, the outfits change, and change back the next day.
6. **Dog Whisperer and Cat Fanatic.** *Check:* each tells you where a breed you don't have lives; a cross breeds true.
7. **Friends and feuds between wayfarers.** *Check:* two placed together at a landmark daily become friends within a
   week (shortened); a gift of something one hates to the other's friend starts a feud seen in a scene.
8. **More characters**, in content patches, toward the video's large roster (no code).

## 2. The sceptic

### Assumptions that might be wrong
- **That "replace the villagers" means a new kind of NPC.** It could equally mean "our helper professions replace
  vanilla's trades". Decisions 2026-11-28: Andy, *"all humanoid mobs that arent bosses should be mca"*: everything
  people-shaped in Kingdoms is now an MCA villager, and nearly every system above (`Likes`, `Recollections`,
  `Persuasion`, `Introductions`, hearts) reads MCA. A new entity would have to rebuild all of it. See question 1.
- **That players have a "base".** Kingdoms has `Homesteads` (a tent's claim) and houses in towns; nothing says "this
  is my home". The Landmark block can be what says it: a Home landmark is the base.
- **That 500 pre-made characters is wanted.** The video's number. Each needs a skin and lines; 24 good ones beat 500
  thin ones.

### Clashes to put in front of Andy
1. **Two personality systems already.** Every villager has an MCA personality and a Kingdoms temperament (12, with
   their own meaning: who they help, who they fight). The video's six would be a third. My recommendation: the video's
   personalities become each wayfarer's **voice**, the set of lines they speak, chosen to agree with their MCA
   personality and temperament (Sunny = friendly or upbeat and Cheerful or Kindhearted; Tough = crabby and Brave or
   Hotheaded; Elegant = Proud; Energetic = extroverted; Night Owl = relaxed; Stupid = any, a voice of its own).
   Question 2.
2. **"No AI lines."** Anything I write is AI-written. If Andy means *no lines made up live by a chat model* (MCA's chat
   AI, `ChatPrompts`, is already off by default), I can write them as fixed, reviewed text. If he means written by a
   person, someone else writes, and I build the system and a handful of placeholder lines. Question 3.
3. **Bringing back the dead, in the canon.** "The body kept and the body given" says the cleric's minute and the
   druid's new body are the two ways back; "The Reaper's risen" says what the Reaper raises comes back as a corpse.
   A necromancer who brings a friend back *alive and themselves* breaks both. My recommendation: they come back
   **Reaper-risen but themselves** (name, memories, likes, friends kept; pale, with the black smoke; they don't age; the
   Reaper's keeper's Toll pays for it), so it stays death magic and stays a price. Question 4.
4. **Christmas and Halloween** don't exist in this world. Halloween is already "The Wicked Harvest". Christmas becomes
   a midwinter feast in the same voice. And it is a choice whether the year follows the real-world date or the game's
   own seasons (`Seasons`). Question 5.
5. **The Explorer and the hints rule.** Pilgrims name the old temples *"only as hints, with no mark on any map"*, and
   the Eden Ring field guide is "hints only, per the lore-delivery rule" (Decisions 2026-11-11). An Explorer who pins
   a structure exactly goes against that. Recommendation: spoken directions ("three days east, past the second river")
   and a rough circle on the journal map, never an exact pin. Question 6.
6. **The name "traveller".** Kingdoms already calls the *player* a traveller ("the traveller's journal", Pilgrims
   "cross a traveller's way"). Calling the NPCs travellers will muddle every line. I've used **wayfarers**. Question 7.

### Risks
- **Too big for one PR.** Eight patches above; even patch 1 (a block, a screen, arrival, the ask, 6 characters) is a
  full PR.
- **Griefing / multiplayer:** on the Deck server, whose home does a wayfarer come to? Recommendation: each player's
  Home landmark draws its own, at a lower rate per extra home in the same area, so one busy server doesn't fill with
  them.
- **Balance:** the Champion's no-spawn circle is stronger than any ward we have (`CampfireWard` only turns monsters
  away; `HordeWards` stops hordes only). Keep its radius modest (proposed 32 blocks from their bed), off while they're
  away, asleep elsewhere, downed or dead, and never against raids, hordes or bosses (as CampfireWard and HordeWards
  already exempt).
- **Nobody finds it:** a Landmark block is useless if players don't know to place one. The Guide wayfarer and the
  first wayfarer's own lines should say so; the block's recipe should be cheap (a sign and a plank).

### Opportunities missed in the picks
- `Recollections` already stores what each person remembers of each player: a wayfarer's friendship should be that,
  not a new score.
- `Overheard` already stages scenes between two villagers; feuds and friendships can use its scenes and gossip.
- `RarePets` already gives a villager a far-off animal and lets them brag: the Dog Whisperer is that, made a trade.
- `Festivals` already holds a feast day (dance, feast, toast, musician, fireworks); the calendar should call it on
  set days rather than build a second feast.
- `HearthDays`' six lots are landmarks in all but name: they can register as landmarks so wayfarers who settle in a
  Hearthstead village use them too.

## 3. Keep what works

Stays as it is:
- MCA villagers as the body of every person (Decisions 2026-11-28). Wayfarers are MCA villagers with a wayfarer record.
- `Temperaments`, `Persuasion`, `Likes`, `Recollections`, `Introductions`: unchanged; wayfarers are read by them like
  anyone.
- `HearthDays`' lots and their events; `Festivals`' realm festival days; `Bards`; `PlaceMusic`'s place tracks;
  `CampfireWard`, `HordeWards`; `Reaper` and its Toll; `Revival` for players.

Holds it back, and the focused changes (in order of impact):
1. Nothing marks a player's places. **New** `Landmarks` (block + saved data of name, type, owner, position, song) beside
   `Homes`; `HearthDays` lots registered as landmarks through one new call, without changing its events.
2. No one comes to a player. **New** `Wayfarers` (arrivals, the stay ask, moving in) beside `Pilgrims`/`Settlers`, in
   their style (a timer, a chance, a spawn out of sight at the edge, a `LIFE` before they leave).
3. No named characters. **New** data: `data/jaymoskingdoms/wayfarers/<name>.json` (name, skin, voice, MCA personality,
   temperament, trade, likes and dislikes, home feast day, story lines), read by `Wayfarers`; skins under the Reason
   look rules.
4. Voices. **New** lang-keyed line sets per voice and situation (greeting, gift liked, gift hated, at a landmark by type,
   about another wayfarer, asked to stay, moved in, mourning), spoken through the talk box we already have
   (`DialogueCinematic`, `TypedLine`).
5. Spawns round the Champion: a check added where Kingdoms already vets natural spawns (to find, see section 5),
   reading `Landmarks` for the Champion's Home.
6. `PlaceThemes#place`: a landmark with a song wins over the kind-of-place track inside its radius.
7. `Festivals`: a `festivalDay` call for a fixed day of the year, used by the calendar.

## 4. Decisions, as a specialist would make them

### A. What a wayfarer is: an MCA villager or a new NPC
- Factors: everything that reads MCA (gifts, memory, talk, hearts, names), cost, art, multiplayer sync, the 2026-11-28
  ruling.
- **MCA villager + our record (recommended).** Every system above works on day one; MCA already has skins, clothes,
  hearts, families. Trade-off: MCA's own personality and talk show through unless we hide them, as we already do for
  rulers.
- **Our own entity.** Full control of looks and talk; rebuilds gifts, memory, names, families; goes against
  "all humanoid mobs ... should be mca".
- Would change the pick: if "replace the villagers" means MCA itself goes.

### B. How many named characters, and how they're written
- Factors: what players notice (a face they remember), writing cost, art cost.
- **A small roster done well, grown in content patches (recommended):** 6 in patch 1, 24 by patch 7. Each needs one
  skin, a story of 3 to 5 lines, likes, and a voice.
- **Many thin ones, generated from parts:** quick, and exactly what the video and Andy's "pre-made" pick say not to do.

### C. The Champion's ward
- Factors: lore (Andy: "non magic"), strength, lag.
- **Natural spawns refused within 32 blocks of the Champion's Home while they're home (recommended).** No magic: monsters
  simply don't come near someone that feared; it's the one thing the video sells.
- **Turn monsters away, like CampfireWard:** weaker, already built, but doesn't give the dark build the video promised.

### D. The year
- Factors: lore, how often players see a feast, multiplayer.
- **The game's own year from `Seasons` (recommended):** four feasts, one per season (spring sowing, midsummer, the
  Wicked Harvest, midwinter). Players in long worlds see them all.
- **Real-world dates:** matches the video (Christmas in December), but a player who plays only in summer never sees
  midwinter, and real holidays sit oddly in the canon.

### E. "Die for good" for whom
- **Wayfarers only (recommended for now):** what the pick list said ("NPCs die for good") was about them; other MCA
  villagers keep whatever they do today.
- **Every villager:** bigger, touches realms and towns; needs MCA's own death handling looked at first.

## 5. Check of this draft

Reread against the 23 ticked rows and Andy's three notes: every row is in the roadmap (patches 1 to 7), each note is
answered (replace villagers: section 2 and question 1; non-magic ward: decision C; reaper spirit and death magic:
clash 3, question 4). Romance (unticked) is left out; NPC crushes are asked about in question 8 rather than assumed.

**Confirmed** (seen):
- Class headers read: `RarePets`, `HearthDays`, `Festivals`, `Temperaments`, `Homes`, `CampfireWard`, `Pilgrims`,
  `Settlers`, `HordeWards`, `Reaper` (kingdoms/src/main/java/com/jaymoskingdoms/), `Revival`
  (src/main/java/com/jaymospowers/core/wounds/Revival.java).
- MCA personality names: Persuasion.java:76-84; `McaCompat.personality` at McaCompat.java:414.
- The rest of the "Already there" column: codemap one-line descriptions only (docs/codemap/kingdoms.md, powers.md).
- Lore paragraphs quoted: "The cottage villages", "Folk talk", "The body kept and the body given", "Those who raise the
  dead", "The Reaper", "The Reaper's risen", "The Wicked Harvest", "The pilgrims of the old road", "Goblin odd-jobs"
  (C:\Users\toopo\Jaymo Vault Live\Lore.md).
- Decisions: 2026-11-28 "all humanoid mobs ... should be mca"; 2026-11-11 Eden Ring field guide "hints only";
  2026-11-14 Reaper rulings; 2026-11-19 Blockbench clips for NPC actions.

**Assumed or inferred:**
- That Powers' `core/Seasons` (or Kitchen's `season/Seasons`) gives a day-of-year we can hang feasts on (WeatherWise has `dayInSeason`; not opened).
- That `DialogueCinematic`/`TypedLine` can speak lines from our own lang keys for any MCA villager (they do for talk
  today; not traced for a new caller).
- The readings of "replace the villagers" and "no AI lines" (questions 1 and 3).

**Not checked:**
- What happens today when an MCA villager is killed (grave, revival item, or gone): MCA's code not opened; `McaCompat`
  has no grave or revive lines.
- Where Kingdoms vets natural spawns, and whether a no-spawn circle is cheap on 26.3.
- The video itself (transcript only).
- No game run; nothing built.

## Questions for Andy

1. **"We will replace the villagers though":** which do you mean? (a) wayfarers are MCA villagers with a name and a
   story, and their helping trades replace villagers' trades; (b) wayfarers replace MCA's villagers entirely, with our
   own NPC; (c) something else. *Recommended: (a).*
2. **Personalities:** the video's six become each wayfarer's voice (their lines), matched to their MCA personality and
   temperament, rather than a third trait? Sassy in or out? *Recommended: voices, matched; Sassy in (it's cheap once
   the others exist).*
3. **"No AI lines":** may I write the lines as fixed, reviewed text (no chat model at play time), or must a person
   write them? *Recommended: I write them, you approve them by voice before they ship.*
4. **The Necromancer's raising:** the raised come back Reaper-risen but themselves (memories, likes and friends kept,
   pale, black smoke, paid in the Reaper's Toll and a price from you)? *Recommended: yes.*
5. **The year:** the game's own year from the seasons (spring sowing, midsummer, the Wicked Harvest, midwinter), or
   real-world dates? *Recommended: the game's year.*
6. **The Explorer:** spoken directions and a rough circle on the journal map, never an exact pin? *Recommended: yes.*
7. **The name:** "wayfarers" for the NPCs, since the player is already "the traveller"? *Recommended: yes.*
8. **NPC crushes and couples** between wayfarers (you left player romance out): in, as part of the drama, or friends
   and feuds only? *Recommended: in, between wayfarers only.*
9. **How many characters in the first patch:** 6, with 24 by the end? *Recommended: yes.*
10. **The Champion's circle:** 32 blocks from their bed, only while they're home, not against raids, hordes or bosses?
    *Recommended: yes.*

## Andy's answers (2026-12-06)

From the questions page (https://claude.ai/artifact/FyFeYNaVYasatX6LMPY7oe). Where an answer differs from the plan
above, the answer wins.

1. **Replace the villagers:** wayfarers are MCA villagers with a name and a story; their helping trades replace
   villagers' trades. (As recommended.)
2. **Personalities:** the video's personalities become each wayfarer's voice (their lines), matched to their MCA
   personality and temperament. **Sassy is in**: seven voices (Sunny, Elegant, Night Owl, Tough, Energetic, Stupid,
   Sassy).
3. **Lines:** Claude writes them as fixed text; Andy approves each voice before it ships.
4. **The Necromancer:** the raised come back Reaper-risen but themselves (memories, likes and friends kept; pale; black
   smoke), paid in the Reaper's Toll and a price from the player.
5. **The year:** the game's own year from the seasons, four feasts (spring sowing, midsummer, the Wicked Harvest,
   midwinter). **Plus**, Andy: *"also add events that last all real world day on christmas new years and halloween"*:
   on 25 December, 1 January and 31 October (the computer's local date, the whole day), an event runs whatever the
   game's season. Added to patch 5. My reading, to confirm when that patch is built: they wear the in-world faces of
   the nearest feast (25 December = a midwinter night; 1 January = the year's turn, with fireworks as `Festivals` already
   sets off; 31 October = the Wicked Harvest's night), so the canon keeps its own names.
6. **The Explorer:** **an exact pin on the journal map, and the spoken directions.** This overrides the hints-only
   reading in clash 5 for the Explorer alone; the pilgrims and field guides keep their hints.
7. **Name:** wayfarers.
8. **Crushes and couples:** in, between wayfarers only, as part of the drama. Andy asked *"we already have player npc
   relationships no?"*: yes. MCA lets a player befriend, marry and raise children with a villager (McaCompat.java:23),
   and Kingdoms already reads the player's spouse (`McaCompat.spouse`, McaCompat.java:322, Andy's pick E13). Wayfarers
   are MCA villagers, so all of that already works with them; nothing new to build for players.
9. **Roster:** 6 in patch 1, 24 by the end, more in content patches.
10. **The Champion's circle:** bigger: *"same as the mage ward"*. The court wizard's ward (`CreeperWard`) covers the
    whole kingdom plot and holds while the wizard lives and is home, breaking on death, absence from the plot or a
    siege. So the Champion's ward covers **the whole home** (every landmark of that Home and the ground between them,
    with a margin), holds while the Champion lives and is home, and breaks on their death, absence or a raid on the
    home. Still never against raids, hordes or bosses. My reading of "home's plot", to confirm in patch 3: the area
    round all of one Home's landmarks plus 16 blocks.

## Patch 1 as built (2026-12-06, branch claude/wayfarers-1)

- `Landmarks` (Kingdoms): the signpost block (`jaymoskingdoms:landmark`, a sign and any planks, shapeless), its screen
  (`client/LandmarkScreen`: name up to 32 letters, one of 11 kinds: home, square, tavern, library, garden, training yard,
  workshop, shrine, music hall, lookout, graveyard), kept per level in the `landmarks` attachment; only the one who put
  it down renames it.
- `Wayfarers` (Kingdoms): the cast of six (Bertrand Ashe, Maud Fennick, Corwin Vale, Rosamund Thorne, Wren Halloway,
  Margery Crowle), each an MCA villager with no trade, a fixed MCA personality, temperament and likes (`Likes.of` returns
  theirs). One comes, by day, to a player near their Home landmark (first within about a day, then every 2 to 4 days),
  stays three days, then walks on (back after 10 days at the soonest). "Will you stay?" on the hail wheel
  (`Hails.Act.ASK_STAY`) moves them in with 20 MCA hearts and a free bed near the Home landmark (MCA's own bed search,
  `McaBridge.homeAt`). Settled ones spend free daylight hours at the host's other landmarks within 96 blocks and talk
  about them by name. One who dies is marked dead for good.
- Differences from the plan above: the cast is a table in `Wayfarers.CAST`, not JSON files (a new character is one row
  plus their lines); six voices have lines (the Stupid voice waits for the seventh character); the wayfarers' looks are
  MCA's own random ones, not fixed skins yet (art for a later patch); callings only colour their lines until patch 3.
- Lines: `lang/parts/wayfarers.json`, on the approval page https://claude.ai/artifact/7etRDSvFZs9uAWXVvxFob5.

### Gifts (Andy's voice notes, 2026-12-06)
Each wayfarer may carry a gift: Bertrand Varro; Maud Thessaly or Ambrose; Corwin Valor or Grimsby; Rosamund Valor or the Quiet
One; Margery the Reaper (always); Wren none. On their first arrival there's a 15% chance they carry one (`Wayfarers.CARRY_CHANCE`).
It's kept between visits. While staying with you, one who lacks it grows into it, about one day in 20 (`GROW_ODDS`). Spirits
start at level 1. Valor starts fresh at the common least. The Reaper starts with no toll. In this patch the gift is carried
only: spirits don't fight for wayfarers (FolkSpirits casts only for court wizards and hermits), and the Reaper's toll and death
magic come with the Necromancer's patch.

## Patch 2 as built (2026-12-06, branch claude/wayfarers-2, on top of claude/wayfarers-1)
- `WayfarerDays`: on reaching a landmark, a settled wayfarer takes up one pastime for the outing: READ (sat on a ground
  seat with a book), JOG (laps of 5 blocks round the post), SQUAT, SIT, or PLAY (a lute and a note-block tune, at a music
  hall only). The pick is weighted by voice (`weights`) and leaned by the landmark's kind. A book or lute only goes in an
  empty hand and is taken back after (and on load). Synced `DOING`, drawn by the client's `PastimePose`.
- No musician among the first six: anyone at a music hall plays. A musician wayfarer, and the Bards' real songs for them,
  are for a later roster patch.
- Landmark songs: `Landmarks.Mark.song` (one of `Landmarks.SONGS`, the pack tracks PlaceMusic already plays), chosen on
  the sign's screen. `PlaceThemes` says `landmark:<song>` within `SONG_RADIUS` (16), over the tavern and town, under
  camps and wars. `PlaceMusic` plays only that song there and starts it after `FIRST_WAIT`, not the whole rest.
- No new spoken lines in this patch (no new voice text to approve).

## Patch 3 as built (2026-12-06, branch claude/wayfarers-3, on top of claude/wayfarers-2)
- `WayfarerHelp`. Help is for the host only, while the wayfarer is STAYING, refused if wary.
- Champion: `refresh` each second builds the wards: the box round all the host's landmarks within `LIFE_RANGE` of the
  Home, plus `WARD_MARGIN` (16), full height; only while the Champion is loaded, alive, not downed, inside it, and no
  raid at the Home. `turnsAway` in `NaturalSpawnerMixin` drops monsters (`Enemy`) the natural spawner would add there.
  My reading of Andy's "same as the mage ward" (answer 10), as recorded there.
- Nurse: hail act `WAYFARER_TREAT`: sets bones, heals every part (Powers), full health, removes the base game's harmful
  effects (not modded ones: plagues and curses keep their own cures). Once a game day; not spent if nothing needed it.
- Explorer: hail act `WAYFARER_EXPLORE`: picks an unnamed place from `STRUCTURES`/`BIOMES` (base game only), looks up the
  nearest (structures within 100 chunks, biomes within 3200 blocks, like /locate), up to 3 tries; says distance and
  compass way; pins it (`PINS`, shown as a journal entry with a map marker); taken off within 48 blocks. Once a day.
- Guide: hail act `WAYFARER_TEACH`: one of the story hints (`gui.jaymoskingdoms.story.hint.<n>`), not repeated until all are told.
- New lines for the three (Maud, Corwin, Rosamund), the hail-wheel lines, hints 414-415 and the place names: approved by Andy (2026-12-06).

## Andy's answers for patches 4 to 8 (2026-12-08)

From the questions page (https://claude.ai/artifact/1sEmTMpKSEgTkS2fyUS2Gp). All suggestions taken except where marked.

- **Patch 4.** n1 (changed): only the wayfarers who were **friends** with the dead one mourn; arrivals carry on as usual.
  n2 (changed): Margery raises **anyone at all**, friend or not. n3: she needs the body (carried or dragged to her, or a
  grave dug up); gibbed, burned to ash or lost at sea means no coming back. n4 (changed): the price is **a life for a
  life**: someone downed, for her Reaper to take. n5 (changed): **as often as you can pay**, the price doubling each time.
  n6: they go back to their home and work, folk are uneasy for a few days, clerics won't treat them; Andy's note:
  *"Clerics will start and realize what exactly they are dealing with, then panic and [kick] you out"*. n7: she fights
  with her death magic when the home is attacked.
- **Patch 5.** Feasts on the middle day of each season (day 11 of 21); every realm at peace keeps them, and the
  wayfarers at your home keep their own at your Home landmark; spring sowing (flower crowns, seed throwing), midsummer
  (bonfire, dancing late), the Wicked Harvest (carved gourds, masks), midwinter (lanterns, boughs, a small gift from each
  wayfarer). c4 (changed): the real-world days go by their **real names** (Christmas, New Year, Halloween). One worn piece
  per feast (flower crown, ribboned straw hat, carved-gourd mask, fur-trimmed hood and scarf), given to you on the day for
  your head slot. Birthdays: a gift on a wayfarer's birthday counts three times.
- **Patch 6.** Breeds: the game's 9 wolves and 11 cats, plus 4 new dogs and 4 new cats of ours. They tell you where a
  breed you lack lives and pin it (one a day), and once a week bring a pup or kitten of a breed you've found. Named
  crossbreeds (a fixed result per pair) that breed true with their own kind. A day with them trains a pup or kitten.
  The Cat Fanatic is Tansy Purcell, in the Stupid voice (a sweet scatterbrain, never mocked).
- **Patch 7.** Time together, shared likes and agreeing tempers bring two closer; clashing tempers and a gift one hates
  push apart. Friends seek each other out, sit and eat together, have scenes. Feuds: barbed lines, backs turned, a shove,
  won't share a landmark. "Make it up with them" on the hail wheel. Couples: crush, courting, MCA marriage and a shared
  house, children only as MCA allows. Rare jealousy and break-ups. Unhappy wayfarers (no bed, no food, living with
  someone they hate) walk on after 5 unhappy days; friends keep each other.
- **Patch 8.** New callings: musician, cook, gardener, mender, storyteller, hunter; the rest share the first seven. A
  fixed look for each of the 24, shown for approval. Up to 8 per Home landmark. Arrivals stay every 2 to 4 days.
- **Build.** One PR per patch in order; each merged once green and its new lines approved; lore marked new for Andy's OK.

## Patch 4 as built (2026-12-08, branch claude/project-thread-eo42ty)

- `RisenSelves`: a body raised as themselves (the green return's rebuild from the corpse's saved self, same id), tagged
  `jaymoskingdoms.risen_self`, counted (`TIMES`, kept on the body), listed per world (`RISEN`). Pale (MCA melanin and
  hemoglobin to 0), the Reaper's black smoke while they walk, no ageing (`OldAge.step`). For `UNEASY_DAYS` (3) villagers
  who see one within 8 blocks step back and say a line, once each. A cleric or healer who sees one starts (a jump and a
  line), 1.5 s later panics: shoves the risen and any player within 4 blocks out, cries out, turns out every player within
  12 blocks of the risen for the day (`Restoration.services` offers them nothing), and runs (`Frights.scare`). Clerics'
  rounds never heal the risen.
- `WayfarerNecromancer`: "Bring them back" (`Hails.Act.WAYFARER_RAISE`) for Margery's host. A free body within 6 blocks of
  her, head on, of a humanoid (never a player's); the price is downed people (not players, not wayfarers) within 8 blocks:
  1, then 2, 4... by the times that one was raised before. Her Reaper takes them (Powers' `Downed.execute` credited to
  her) and its Toll grows by the Reap toll each. A raised wayfarer takes up their place again (staying or a fresh visit).
  Her fight: while she lives with her host, is home and not downed, a monster on the home's ground within 18 blocks finds
  her with a bone staff: she keeps 6 blocks off, raises bodies near (else one of the earth's dead) as the host's thralls
  for 2 minutes (at most 3), and between raisings throws death bolts (5 damage, blight and wither 8 s).
- Mourning (n1, friends only) needs friendships, so it comes with patch 7.
- Wayfarers keep their body id and the state they died in (`Stay.was`) so a raising can find them.

## Patch 5 as built (2026-12-08, branch claude/wayfarers-5, on top of claude/project-thread-eo42ty)

- `Feasts`: the calendar. The four feasts fall on day 11 of each 21-day season (`FEAST_DAY` 10, Kitchen's day of the year, or the
  world's day count mod 84 without Kitchen): Spring Sowing, Midsummer, the Wicked Harvest, Midwinter. Halloween (31 Oct),
  Christmas (25 Dec) and New Year (1 Jan) go by the server's real date and last the whole real day. `till` keeps Midsummer
  going to 18000 (the rest end at `Festivals.TILL`). The four worn pieces are head-slot items: `flower_crown`,
  `ribboned_straw_hat`, `gourd_mask`, `feast_hood` (fur-trimmed hood and scarf; the scarf shows on the icon only, the head
  slot draws the head). `lend` puts the day's piece on bare heads, marked lent, and it's taken back once the feast is over
  (also on load). `flourish` is each feast's custom.
- `Festivals`: every realm at peace keeps the feast (food in store or not), the bell names the feast, townsfolk wear the
  piece, keep its customs a third of the time, and say feast lines (`festival.jaymoskingdoms.feast.<feast>.N`).
- `WayfarerFeasts`: on a feast day, staying wayfarers leave work and pastimes and keep it at the Home landmark (visitors too):
  dance, eat, toast, the custom, a line in their voice. The first to find their host gives the day's piece (once per feast,
  per player); at Midwinter and Christmas each gives their own gift (`GIFTS`). Birthdays (`BIRTHDAYS`, days 15/28/37/47/60/78):
  they tell their host once, and `Likes.gifted` counts a gift that day three times, with a thank-you line.
- Lines: `wayfarer.jaymoskingdoms.<voice>.feast.<feast>.0`, `.piece.0-1`, `.gift.0-1`, `.birthday.0`, `.birthday_thanks.0-1`
  for the six voices in use (Stupid waits for Tansy in part 6). Lang part `wayfarer-feasts.json`.
- Lore: "The four feasts" (new) on vault-live, after "Called back as themselves".

## Patch 6 as built (2026-12-08, branch claude/wayfarers-6, on top of claude/wayfarers-5)

- `Breeds`: 13 dogs (the game's 9 wolves + moorhound/meadow, brindle/birch forest, mirewood/dark forest, fenhound/swamp,
  with wolf spawns added to those four lands) and 15 cats (the game's 11 + dune/desert, frostpaw/snowy, tigerstripe/savanna,
  lynxpoint/taiga villages, priority 1 there). A breed key is "dog:ashen" / "cat:cross_tabby_red". `WHERE` says where each
  natural breed lives (a biome for dogs; a village kind for cats; all-black = witch's hut). Two different natural breeds
  bred give their cross (`WolfBreedMixin`/`CatBreedMixin` at getBreedOffspring's return): the pair in list order,
  `cross_<a>_<b>`, the first's head on the second's body, named prefix(a)+suffix(b) ("Ashtail"). Crosses never spawn wild;
  with their own kind they breed true (the game's pick of a parent's coat). Cross pups wear the second parent's pup coat.
- Coats and variant JSON are generated by `tools/breed_textures.py <minecraft-client.jar>` from the game's own textures
  (8 of ours x their kinds and pups, 78 dog crosses x 3 kinds, 105 cat crosses).
- `WayfarerBreeds`: Wren (dogs) and Tansy (cats). Hail wheel "Know where I'd find a new breed?" (one a day: a natural
  breed you haven't owned, pinned on the journal map as "breed:<key>", `WayfarerHelp.PINS`) and "Will you train this little
  one?" (a baby of yours within 8 blocks goes on a lead at their heel for a day, then TRAINED: +6/+4 health, dogs +2 bite,
  keeps within 5 blocks of you when not sitting, dogs go for monsters near you or after you, never creepers). Once a week a
  pup/kitten of a breed you've found, tamed to you. A cross born near them is named in a bubble. Breeds you have = owned
  dogs and cats seen near you (every 30 s, `FOUND`).
- Tansy Purcell joins the cast (7th): Stupid voice, "odd", cheerful, cat_fanatic, birthday day 5, gift 3 cod.
- `WayfarerHelp.offered` now gives a list (two helps for these two callings).
- Lore: "Breeds" (new) on vault-live, after "The four feasts".

## Patch 7 as built (2026-12-08, branch claude/wayfarers-7, on top of claude/wayfarers-6)

- `WayfarerBonds`: a regard per pair of the cast (-100..100, `BONDS` on the Overworld). Every 2 min two within 8 blocks move
  by 1 + `suits` (same temper +1, warm vs sour temper -1, each shared expression like +1, each like the other dislikes -1),
  clamped -2..+3. A gift one of them gets of the kind the other hates (`HATES`, one gift kind each), seen within 12: -8 and a
  scornful line. Friends 40, feud -40, crush 70, courting 85 (after 2 days), married 95 (after 3 days courting, both staying
  with the same host, `McaCompat.marry`; the second takes a bed by the first's). Rivals for the same one -12 a day and
  quarrel; a couple at feud level parts (`McaCompat.part`, new).
- Near each other (6 blocks, a player about): friends' scene (stop, eat, a line each), feud barbs over the shoulder and a
  rare shove, crush shy words and a flower, courting words. Outings (`prefer`): never to a foe's landmark; a friend's 6 in 10,
  a sweetheart's always.
- Hail wheel "Make it up with them" (WAYFARER_MAKE_UP) on a staying wayfarer of yours who has a feud: +20 to the worst
  one, +40 with a gift they like in your hand (one is taken), once a day.
- Daily: a staying wayfarer with no bed (MCA home not a bed), no food in a container within 6 of their bed (and no "cook"
  living there, part 8), or a foe living there is unhappy; 5 days in a row and they walk on (`Wayfarers.walkOn`). A friend
  living there keeps them.
- Mourning (n1, friends only): on a death, each friend mourns 3 days: no pastimes, now and then a word of them, head down.
- Lines: 26 per voice x 7 (`wayfarer-bonds.json`).

## Patch 8 as built (2026-12-08, branch claude/wayfarers-8, on top of claude/wayfarers-7)

- **Roster to 24** (`Wayfarers.CAST`): 17 new, each with a voice, temper, calling, likes, a hated gift kind
  (`WayfarerBonds.HATES`), a birthday and birthday gift (`WayfarerFeasts`). Musician Linnet Ashby (Energetic), cook Odo
  Pellham (Sunny), gardener Hazel Ditchley (Sunny), mender Gideon Clay (Tough), storyteller Aldous Penwright (Elegant),
  hunter Brennan Hobb (Night owl); and sharing the first seven: champions Agnes Stoutwell (Tough) and Rowena Blackwood
  (Sassy), nurses Elspeth Moor (Night owl) and Piers Cotton (Stupid), explorers Kit Farrow (Energetic) and Lambert Quill
  (Sassy), guides Beatrix Lowe (Elegant) and Edmund Tarr (Tough), dog whisperer Jory Pike (Stupid), cat fanatic Mabel
  Thistlewood (Sunny), a second necromancer Silas Grimshaw (Night owl, with a Reaper of his own).
- **The six new callings** (`WayfarerCallings`), each for their host while staying: the Musician plays at the host's music
  hall in free hours (3 outings in 4 go there) and the hall's real song is heard round it (`PlaceThemes.PLAYED`, the
  client's `PlaceMusic`); the Cook once a day cooks what's in the house's chests (raw meat and fish, bread from wheat,
  stews where there's a bowl; at most 16, 4 loaves, 2 stews) or, with no food in the house, brings a loaf each of their
  own (at most 4); the Gardener picks ripe crops and replants, brings growing ones on (1 in 2), and sets flowers beside
  flowers (at most 6 near), round the Home landmark and gardens; the Mender's "Could you mend my gear?" makes all worn
  pieces and both hands whole, once a day, never in a fight; the Storyteller's "Tell me a tale" plays the Long Defence film
  the first time, then one of 8 folk tales (4 lines, 4 s apart; hearsay only), once a day; the Hunter goes out once a day
  after game round the home (`Hunters.send`) and "Take me hunting" sends them after the nearest game to you, once a day.
  The hail wheel had 64 acts; a second word of bits (`Hails.Offer.more`, `Act.hiBit`) carries the new ones.
- **Shared callings in other voices**: help lines key by the first holder's voice; anyone holding it in another voice uses
  `help.<voice>.<moment>` (`Wayfarers.helpKey`). Voice lines that were one character's own (Tansy's cats, Margery's dead,
  Maud's bandages: 44 keys, `Wayfarers.OWN`) have an `alt` wording for everyone else in that voice (`Wayfarers.voiceKey`).
- **Up to 8 per Home** (r3): asked to stay at a full Home, they say the "full" line (`Wayfarers.HOME_MOST`). Beds still
  needed. Arrivals unchanged (every 2 to 4 days, r4).
- **Fixed looks** (r2, `wayfarer_looks.json`, `WayfarerLooks`): MCA genes (build, skin, face, voice), MCA layered hair,
  Immersive Hair Growth type, comb, natural colour, tie, length and beard held there (`HairGrowth.fix`, `cap`, `beardCap`),
  and their own clothes, locked. Andy approved all 24 (2026-12-08) with "they should use the new hair": the hair is
  Immersive Hair Growth's 3D hair (type, length, comb style on loose hair, bangs and where ties sit on tied hair, `bangs`
  and `pose` in the JSON); curly is locked in that mod, so Tansy, Rowena and Beatrix wear afro. The preview page draws the
  mod's own models (`gen_wayfarer_looks.py --ihg`). Clothes drawn by `kingdoms/tools/gen_wayfarer_looks.py` under the Reason look rules (5-step
  ramps, fixed patterns, at most 26 colours a sheet), registered as `jaymoskingdoms:uniform` clothing. Put on once, when
  they come or first load.
- Lines: 278 (`wayfarer-roster.json`). Approval pages: lines https://claude.ai/artifact/9zBjFpNQaaASUgauFXSWJi, looks
  https://claude.ai/artifact/BXgU8zBf8Tb1V4kqK9zn66.
