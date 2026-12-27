# Sharks that follow blood: plan

Drafted 2026-12-27 with the `draft-addition` skill, from the transcript of a video about the next update to the mod
**Angling** (https://www.youtube.com/watch?v=g13nsCjOX2g). Updated with Andy's four answers on 2026-12-27.

Andy: "This video captures really good shark behaviors and other sea properties. the mod releases next year, but we could
implement it in the mean time".

## 1. Examine, place it, plan

**The problem.** The pack already has plenty of sharks. What it lacks is the video's reason to care about them: a shark
you can read, provoke by accident, turn on something else, and shake off.

**Who it's for.** Anyone who swims, dives, fishes, whales or falls overboard; Tideborn most of all.

### What the video shows, against what we have

| In the video | In the pack today | Gap |
|---|---|---|
| Sharks are neutral until something bleeds | Naturalist's great white picks players in the water when its light value is under 0.5; Cube Animals' shark always targets players | **Yes** |
| Damage sends a particle drifting to the shark; only when it arrives does the shark hunt | `SharkWake.blood` sets a ship's pack off at once, and only a ship's pack | **Yes** |
| Bite, flee, come back | Naturalist's `SharkAttackGoal` already charges, bites, retreats and charges again | Great white: no. Alex's hammerhead circles its prey |
| Three ranks of prey (undead and guardians, most mobs and players, fish), never stepping down | `SharkWake` takes whatever bled last | **Yes** |
| Hurt a fish to get the shark off you; a shark can fight a drowned for you | Nothing | **Yes** |
| Chainmail softens the bite | Nothing found | **Yes** |
| Porbeagle, whitetip, tiger, hammerhead, by water temperature | Great white, Cube's shark, Alex's Mobs' hammerhead and frilled shark; Powers' own catshark, dogfish, blue shark, hammerhead, great white | Porbeagle, whitetip, tiger |
| Shark pups, bucketed | `WildFish` keeps its own weight and size, and a released one grows 1% a day, but it can't be bucketed | **Yes** |
| Tropical fish breeding for colours | Not found | **Yes** (Andy wants reusable breeding that can apply elsewhere too) |
| Salmon kinds | Powers has seven salmon species | No |

### Can we take from Angling?

- The **released** Angling (1.0.1, Minecraft 1.19.2) is **CC0**, code and repo (github.com/8s2/Angling, as Modrinth and
  GitHub label it). We may port from it, with credit. It has sea slugs, seahorses, anemones, starfish and more, but no sharks.
- The **new version** is early access for supporters and its files aren't public. Its sharks, mats and sounds come from
  named artists. We build the *ideas* with our own code, models, textures and sounds, and copy none of it.
- The maker says it will be public three months after the video. When it is, we can look at its licence and choose again.

### Where it lives in the lore

- *The rogue courts* (approved): "Sharks leave a hunting pack alone; it's the lone swimmer and the bleeding one they
  follow." This plan makes that line true in play.
- *What the awakened blood does* (approved): an awakened Tideborn may have "a shark's nose for blood".
- New placement: **The red thread** (section 6).

### The three rules for living things

- *Sympathy*: real sharks follow scent to its source, test with a bite, and back off. Most leave an unhurt swimmer alone.
- *Feedback loops*: a wound draws a shark, its bite spills more blood, and that draws the next. A fed shark stops hunting.
- *Stewardship*: someone who throws sharks fish or limbs finds them calmer near that water. Ignoring them costs nothing.

### Obstacles

- **Three mods' sharks, three AIs.** We steer them from outside (`Mob.setTarget`, as `SharkWake` does) by entity id, so
  nothing breaks when a mod is missing. Making them neutral means removing their player-hunting goals as they load.
- **One hit kills a cod.** Decoys fail if scent needs a living victim. Scent from a dead fish must lead the shark to the
  *spot*, where it feeds and calms down.
- **Server time.** The server is a Steam Deck. Scent is made only by wound damage in water (at most one per victim a second)
  or severed limbs/viscera in water (checked every second on tracked gore), with a hard cap, and looks for sharks once when
  made. No scanning every tick.
- **Blood settings.** Use the existing blood flecks (`PowersCompat.blood`), paired with bubbles so scent stays readable
  even when gore is off on the client.

### Roadmap, by impact

| # | Step | What it achieves | Check |
|---|---|---|---|
| **1** | **Scent + limbs & viscera.** New `seas/BloodScent` in Kingdoms. Wound damage in water (not drowning) and severed limbs (`SeveredPart`) / soft viscera (`Gib`) in water release a slow red wisp toward the nearest shark in 32 blocks. On arrival, that shark hunts or feeds on the limb/viscera. Ranks: undead and guardians, then most mobs and players, then fish/sea life and limbs/viscera; a shark only switches *up*. **Simplest first step: playable alone.** | Accidents, allies, gore chum, and decoys | GameTest on ranks, switching, wounds vs drowning, chainmail, and gore; in game: get hurt, watch the wisp, hit a cod or drop a limb, lose the shark |
| **2** | **Neutral until blood.** All four wild sharks stop hunting unhurt players. Ship packs still trail. | A fin is tension, not a sentence | Swim beside each kind, unhurt, for two minutes |
| **3** | **Bite and break off** for the kinds that don't already (Alex's Mobs' frilled shark; `SharkWays` already circles Cube Animals'). Chainmail cuts bite damage, 15% a piece. | A rhythm you can fight or flee | Compare bite damage with 0 to 4 pieces |
| **4** | **Ship packs use scent.** `SharkWake` keeps its trailing and frenzy, but picks prey by rank. | One set of rules at sea | Man overboard with and without a fish bleeding |
| **5** | **Tideborn.** Packs of three or more are left alone. Greyfins see scent from further off. | The approved lore, in play | One swimmer hunted, three not |
| **6** | **Porbeagle, oceanic whitetip, tiger shark** as Powers `Species`, so they can be fished, weighed and mounted; able to bite. | New kinds by water temperature | Spawn check per ocean; catch one of each |
| **7** | **Pups**: born small, carried in a bucket, growing by the weight system. | Sharks in your tank | Bucket keeps weight; pup grows |
| **8** | **Data-driven / reusable breeding**: fish and aquatic breeding designed so trait inheritance, food, eggs, and mutations can apply to other mobs too. | A general breeding system across the pack | One PR |

Steps 1 to 4 are one PR (`gemini/sharks-follow-blood`). Each later row is its own PR (Andy, 2026-11-07: one task per feature).
Mats, clear glass panels, walking starfish, sea slugs and seahorses are held per Andy's Q4 answer.

## 2. The sceptic

- **Neutral sharks undo something Andy likes.** He asked for sharks after ships ("i kind of like the idea of a feeding
  frenzy") and kept the sea full of them. If every shark ignores you, the open sea gets *safer*. The scent has to make up
  for it.
- **Players bleed more here than in vanilla.** Wounds are a whole system. If every lingering wound gave off scent, a hurt
  swimmer could never escape. Step 1 counts only fresh wound damage, plus severed limbs and soft viscera in the water.
- **Decoys could be too easy.** One cod ends any attack. Real cost: you need a fish or limb in reach, and the shark stays nearby.
- **Undead bleeding.** Our ruling is that skeletons chip bone rather than bleed. Drowned give scent, skeletons don't. This
  is a deliberate difference from the video.
- **Drowning.** Andy confirmed: no, only wounds draw sharks.
- **Too many sharks already.** Three new species on top of what's here may add clutter, not interest. That's why they're
  step 6 and not step 1.

## 3. Keep what works

Must stay:
- `wild/SharkWays.java`: the leap at the shore, conduit friends, and Cube Animals' shark's circling. Its hunt for anything
  under 70% health gives way to scent.
- `whaling/Sharks.java`: sharks come to a whale's carcass and tear at it.
- `whaling/SharkWake.java`: packs of 3 to 5 trail a ship; blood starts a frenzy of up to 10.
- `FarGrounds.java:200`: sharks under a whaler's boats, sent straight at the crew.
- `SeaFloorThinning.java`: about a quarter of the starfish and urchins.
- `WildFish.Hunt`: fish eat fish by removing them, not by damage, so ordinary hunting gives off no scent and can't
  start an endless frenzy.

Changes, by impact:
1. New `seas/BloodScent.java`, registered beside `SharkWake.register()` in `Whaling.java:96`.
2. `PowersCompat` helpers for `SeveredPart.edible()` / `bite()`, and `KitchenCompat` helper for soft `Gib` pieces.
3. `LivingEntityHurtMixin` calls `BloodScent.biteDamage` for chainmail shark-bite reduction.
4. New entity tags (`sharks`, `shark_prey_low`, `shark_prey_high`) so other mods' animals can be added as data.

## 4. Decisions (Andy, 2026-12-27)

1. **Neutral until blood + limbs/viscera:** Yes, all wild sharks leave unhurt players alone (ship packs still trail), and sharks also go for severed limbs and viscera in the water.
2. **Existing sharks first:** Yes, build on the four wild sharks already in the pack; add porbeagle, whitetip and tiger later.
3. **Drowning:** No, only wounds draw sharks.
4. **Extras:** Just breeding — especially if it can apply elsewhere (general/reusable breeding). Hold mats, glass panels, walking starfish, sea slugs and seahorses.

## 5. Check

**Confirmed** (seen in code, jars or notes)
- `Sharks.java`, `SharkWake.java`, `SeaLife.java`, `SeaFloorThinning.java`, `WildFish.java`, `Species.java` rows 62 to 66.
- `SeveredPart` (`jaymospowers:severed_part`, `edible()`, `bite(ServerLevel, Entity)`) and `Gib` (`jaymoskitchen:gib`, `hard()`, `piece()`).
- Naturalist's great white, by its bytecode: 80 health, 8 damage, charge then retreats, hunts fish in its tag, and players
  in water when its light value is under 0.5. Spawns in warm and lukewarm oceans. Has no young.
- Cube Animals' shark (`cubeanimals:shark`) has `NearestAttackableTargetGoal` for players. Alex's Mobs Continued has
  `alexsmobs:hammerhead_shark` (circles prey, hunts injured <= 50% HP) and `alexsmobs:frilled_shark` (`AIMelee`, two
  `EntityAINearestTarget3D` goals).
- Angling 1.0.1: CC0, 1.19.2 only, no newer public version, on Modrinth and GitHub.
- The two lore lines quoted above, both approved.

## 6. Lore placement

**The red thread** (new) (Claude's placement for Andy's sharks, 2026-12-27). Coast folk say blood in the sea is a thread,
and a shark is only the one who follows it to the end. A swimmer without a wound may pass a shark as they'd pass a
stranger on the road. A bleeding one has sent it word. So a Tideborn hunter keeps close to the pack, and an old sailor
who has cut a hand over the side throws a fish the other way. The Deep Mother's people don't call the shark wicked. It
takes what the sea has already marked.
