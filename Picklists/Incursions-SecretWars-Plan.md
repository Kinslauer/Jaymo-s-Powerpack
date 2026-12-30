# Incursions, closer to the comics: build plan

Status: **approved by Andy 2026-12-28** ("start building, go with your suggestions"). Steps 1–6, 7a, 8, 9, 11, and 12–13 are merged (#4366, #4372, #4375, #4380, #4382, #4386, #4391, #4395, #4398, #4403, #4407). Remaining open for review/merge: Step 7b (#4466, ready for review, 9/9 green) and Step 10 (#4511, ready for review, 9/9 green). All steps of the plan are now built.
Picks: all 19 rows and 3 answers, 2026-12-28, in `Incursions-SecretWars pick-list.md`.
Checked against `origin/master` at dc5316f3e5 (Kingdoms 0.26.93), by reading the code. Nothing was played.

## Where the picks meet, and what I'd do

1. **"Winning slows it again" and "The last incursion".** If winning always resets the pace, nothing leads to a last one.
   *Suggested:* the pace goes up and down, but worlds lost are counted separately. Once four are gone, the next to fall on the Overworld is the last.
   World Making and a spared Gatekeeper can mend lost worlds, so you can still step back from it.
2. **The last one needs the old Overworld.** The joined land can't be struck again (Andy's Pangaea pick), so the last one can only come before the lands join.
3. **Win the last one and no more come, but killing the Gatekeeper only halves them.** Both stand: his death halves, the last one or the Cradle's brake ends it.
4. **"Two at once" replaces the earlier pick of one at a time.** *Suggested:* never on the first three incursions, never two on one world, never beside the last one.
5. **"Somebody else pushes the button" would punish players today.** When a living world breaks, `Endings` gives the karma loss to everyone who fought it, even those who only pushed it away.
   Step 1 fixes that first: only those who broke it (`Aftermath.breakers`) pay.

## Numbers to start from

| What | Start |
|---|---|
| Wait between incursions | 40 days, give or take 8, as now |
| One lands | The wait drops by a quarter, never below 10 days |
| One is stopped | One step back towards 40 |
| Gatekeeper dead | The wait doubles |
| Footprint | Half a day sooner for each big use, 5 days at most between two incursions |
| Sudden one | One in eight, 40 minutes left, never the first |
| Two at once | One in six once three have come |
| The last one | After four worlds lost |

## The steps

Each is its own pull request. Order: small and noticeable first, then the groundwork the big ones stand on.

### Step 1: The pace, and the bells `S`
*Built, PR #4366: open, not played.*
Rows: sooner, stars go out, bells; answers: winning slows it, half as often, a sudden one. Plus the karma fix above.
- `Comings` gets the changing wait and the sudden start (the Wroth's `Incursion.bring` already starts one at 40 minutes).
- `SkyTalk` gets lines for the pace, and for the Gatekeeper's death pointing to the Cradle.
- Worlds broken with people on them are counted from here on; older ones can't be recovered.
- *Check:* game tests on the wait after landing, saving and his death, and on who pays karma. The stars need looking at, with shaders on and off.

### Step 2: Room for two `L`
Row: two at once.
- `Incursion.State` is a single saved value read in about 30 files, and the landing keeps a single site. Both become one per falling world. A world saved with the old form must still load.
- Done early because every later step would otherwise be written twice.
- *Check:* every existing incursion test still passes, an old save loads, and two run, end and pay out separately.

### Step 3: Their champions are people `M`
Rows: talk first, people you know.
- Champions stop attacking on sight on a living world unless you strike first. Deals: push together, time to leave, or fight.
- They're `ZFighterRogue`s, not townsfolk, so taking a villager's name and face is new work.
- *Check:* game tests on each deal, and that hitting one ends it.

### Step 4: What they do back `M`
Rows: their heroes come down, a survivor who won't forgive you.
- *Check:* game tests on the charge going off and being stopped, and on a survivor only coming after a living world was broken.

### Step 5: The rulers `M`
Rows: the vote, the button, made to forget.
- `Council` sits every 30 days. This adds a sitting out of turn, without touching the usual one.
- The vote never limits players. The button always gives a warning.
- *Check:* game tests on the vote, the warning, and that no player pays karma for a ruler's act.

### Step 6: The bomb `M`
- Single use, carried to the heart, counted through `Aftermath.breaks` like any other breaking.
- *Check:* it does nothing off a falling world, and costs the same karma.

### Step 7: The trail to him `M` then `L`
Rows: the shard, something worse, the women in black. Two pull requests: the shard and his talk, then the order.
- The order's name, look and lore go to Andy before they're built. They break up once he's dead.
- 7b approved and implemented in draft PR #4466. The Unmarked serve the Quiet Hand. The first two eligible visits, capture, questioning, town talk, confrontation and disbanding are in the draft. Awaiting playtest.
- *Suggested lore:* they think they serve a patron nobody else remembers. It fits "The man who knelt": he killed those patrons and could wear their names.
- *Check:* the shard leads to a gate and goes quiet once he's dead.

### Step 8: Footprints `M`
- Counts wormhole trips to the future, World Breaking and World Making. Short wormhole hops in the same world don't count: they can be done every 20 seconds.
- *Check:* the cap holds however often a power is used.

### Step 9: The stripped world `L`
- A new kind beside living, dead and Wroth. Much of the code asks only "dead or not", so each of those places needs its own answer.

### Step 10: The scene for your first one `M`
- Built in PR #4511 (`claude/incursion-first-scene`, open for review): one-time street-and-sky cutscene (`FirstSkyScene`, `story_scenes/first_incursion.json`) aimed at the falling world via `Aftermath#skyLook` / `PowersCompat#skyLook`, with elevated look targets in `Staging` and a `"sky"` upward camera shot in `SceneCamera`.

### Step 11: The last incursion `L`
- Built in PR #4407 (`claude/incursion-last`, open for review): triggers after 4 lost worlds on the next Overworld fall (or `/incursion start home last`), runs solo with tougher resistance/champions/defenders and faster combined last-day raids, ends all future incursions on win, and seals both Oskar's and the Gatekeeper's/World Making's ways back on loss. Townsfolk recognize it in `SkyTalk`.

### Step 12: An angry patron `S`
Andy, 2026-12-28: "another cause for incursion should be upsetting a patron".
- Hangs on what's there already: at seven broken commandments the patron's colossus comes hunting (`colossus/Colossi`). As it comes, the next incursion comes sooner. If it reaches you, one starts with no warning.
- It shares step 8's cap, so one player can't bring them down on everybody again and again. Never a third while two are falling.
- Townsfolk say whose patron was angered.
- *Check:* game tests on the hunt starting, on the stamp, and on the cap.

### Step 13: Kill a patron `L`
Andy, 2026-12-28: "or even killing one like the gatekeeper". Today only their champions can be fought: the colossus and the shade take no damage.
- *Suggested:* beat its champion first, then the colossus itself can be broken, one patron at a time. A world starts falling at once. That patron's blessings stop for everybody, and its shrines go blank like the forgotten ones'. Whoever killed it has its portion of power.
- *Suggested:* the Truth can't be killed. The Gatekeeper couldn't fool it either ("The man who knelt").
- For Andy before it's built: how the fight goes, what each portion does, what becomes of the sworn, and the new lore. Several pull requests.

## Not checked

- Whether the night sky's stars can be thinned under Iris shaders.
- Speed with two worlds falling at once, on the Deck.
