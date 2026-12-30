---
type: picklist
source: Dragon Ball Wiki — Big Gete Star (The Return of Cooler)
url: https://dragonball.fandom.com/wiki/Big_Gete_Star
licence: Dragon Ball / Toei / Shueisha, all rights reserved · verdict: ideas only, our own words, names and looks
status: waiting-for-picks
created: 2026-12-29
tags: [inbox, picklist, space, zfighter, big-gete-star]
---

# Machine-star (Big Gete Star): pick-list

Ideas pulled from the Big Gete Star wiki page, checked against the released pack (Powers 0.40.19, Kingdoms 0.27.23). Verdict up front: **ideas and mechanics only** — no Dragon Ball names, characters or looks go into the mod, and what we already have in space (the Verdant World, the Maw's wrecks, pods, Instant Step, wild nanites) is listed at the bottom instead of repeated. Nothing here is built yet.

Tick what you want and add a note under any row. Sizes: S is small, M is a normal pull request, L is several.

## Questions

### Who is the mind fused into the machine-star's core? ^who-core
In the film, a defeated space tyrant's broken remains drift into the scrap-computer and take command of it.
- (*) **A defeated warlord from our far worlds (like the Iron-Master)** ^tyrant
  Beat a far-world tyrant (Rustfall's Iron-Master, Glacia's warlord or Cinder's forge-lord) and their ruined mind drifts into the drifting scrap-star, coming back in gleaming metal bodies to settle the score.
- ( ) **An original scrap-mind born in the Maw's graveyard** ^maw-mind
  No prior boss needed: a stray relic core from the Warrior-born's dead fleets grew on its own until it woke up and started hunting worlds. Needs new lore for you to approve.
- ( ) **Whoever you last beat in space** ^rival
  Assimilates the last major space boss or Z-Fighter rival you killed, so the star's metal clones copy their look and fighting style.

### Which world does the machine-star clamp onto? ^target-world
This only matters if you tick "Clamping onto a planet with metallic roots to drain it".
- (*) **The Verdant World, with a distress call** ^verdant
  Mirrors the wiki: the Verdant send word that a metal moon has wrapped itself around their world (`FarWorld.VERDANT`) and is draining it dry, giving you a reason to fly back and fight for it.
- ( ) **Any far world on the star map** ^any-far
  Can latch onto Rustfall, Glacia, Cinder, the Pale Moon or the Verdant World — whichever you liberated or built on — as a recurring late-game space crisis.
- ( ) **Our own Overworld** ^overworld
  Appears in Reason's own sky like a mechanical moon clamping down, alongside incursions (`ZFighterSpace`, `Incursion`).

### Is the machine-star old scrap-tech, or tied to our Wild Nanites? ^tech-kind
We already have self-assembling grey-cube swarms (`WildNanites`, `NaniteNest`) with a cold weakness (`NaniteCold`).
- (*) **Old cobbled scrap-tech and cables ("getemono" style)** ^scrap
  Welded ship hulls, dead pods, tangled wire webs and cold chrome clones — clearly separate from our cube-based Wild Nanites.
- ( ) **An apex Wild Nanite hive-planet** ^nanite-hive
  The largest form of `WildNanites` and `NaniteNest`: a whole world of swarms that remembers every fight and shares the nanites' weakness to cold (`NaniteCold`).

## The machine-star itself

### World, arrival and planet drain
- [ ] **A rogue machine-star grown from a space graveyard** `L` ^bgs-world
  From the wiki: began as a single discarded chip drifting through dead ships and satellites, swallowing scrap until it grew into a planet-sized AI.
  For us: a new space destination in `ZFighterSpace` (drifting out past the Maw or beside its target world) — a jagged metal moon of welded ship hulls, dead pods and pulsing conduits, with a hollow interior you can breach.
  Notes:

- [ ] **Clamping onto a planet with metallic roots to drain it** `L` ^bgs-drain
  From the wiki: wraps sprawling metal tendrils around a living planet to siphon its core energy and wither its land as fuel.
  For us: a planet crisis on the target world (via `ZFighterSpaceMissions`): colossal metal root-towers pierce the ground, tint the sky, drain nearby plant life and send a distress call on the pod band until the Core is broken.
  Notes:

- [ ] **The hollow interior: wire-tangled corridors and the living-machine Core** `L` ^bgs-interior
  From the wiki: inside the star lies a maze of cables, factory shafts and metal plates leading to the Main Computer — an organic head/brain strung up in a web of wires running the whole army.
  For us: an interior dungeon inside the machine-star (assembly lines, holding bays, conduit halls) leading to the Core Chamber where the fused mastermind hangs wired into the ceiling.
  Notes:

- [ ] **Salvage assimilation around the star and its roots** `M` ^bgs-assimilate
  From the wiki: expands by pulling in derelict ships, machines and scrap metal to repair and grow itself.
  For us: near the star's surface roots or hull, broken pods, downed drones, iron golems or loose metal get dragged in to mend root-towers or print fresh guards — and mining its scrap veins yields rare salvage metal.
  Notes:

## The mechanical army and the chrome duplicate

### Mobs and bosses
- [ ] **Single-eyed robotic infantry ("Cyclopian Guards")** `M` ^bgs-guards
  From the wiki: mass-produced single-optic robot soldiers in austere armor and capes that occupy the planet, herd captives and guard the roots.
  For us: a heavy mechanical soldier (`ActingMonster` / GeckoLib) patrolling root-towers and interior halls with a sweeping optic beam, volley fire and stun strikes, all dropping dead together when the Core falls.
  Notes:

- [ ] **The adaptive chrome duplicate ("Meta-Cooler" boss)** `L` ^bgs-chrome-clone
  From the wiki: a gleaming, self-repairing metallic clone of the core's warlord. Break a limb or land a heavy hit and it knits the metal back, analyzes the flaw and upgrades itself to resist that move next time.
  For us: a flying boss (`ZFighterRogue`-style fighter) that visibly mends damaged or severed parts (`Dismember`), tracks the damage type or technique hurting it most, and builds resistance to repeated moves — forcing you to switch weapons, forms or powers mid-fight.
  Notes:

- [ ] **The "army on the ridge" endless-clone escalation** `M` ^bgs-army-reveal
  From the wiki: after an exhausting battle to shatter one chrome duplicate, hundreds more step up along the ridge — proving you cannot win on the surface and must hit the Core.
  For us: a staged scene (`Staging` / `BossIntros`) once you beat the first chrome clone: fresh copies appear along the rim and replace fallen ones faster than you can clear them, pushing you to breach the hull (or get dragged inside).
  Notes:

- [ ] **Counter-blink fighting against Instant Step and teleports** `M` ^bgs-blink-duel
  From the wiki: the chrome duplicate intercepts Instant Transmission mid-blink, catching the fighter out of their own teleport.
  For us: lets the chrome duplicate (and the Core's elite guard) read and counter-blink against `ZFighterInstantStep`, `NadirRift` and Chrono hops — meeting you at your exit point to punish predictable teleports.
  Notes:

## Capture, energy drain and the overload finale

### Climax and rewards
- [ ] **Prisoner roundups and getting dragged into the Core on defeat** `M` ^bgs-prisoners
  From the wiki: guards herd captured natives into fuel bays, and beaten heroes are hauled inside to the Core instead of killed outright.
  For us: builds on `Breakouts` and `PrisonTalk` — root-towers abduct Verdant villagers to rescue before the star blows, and going down against the clone swarm can wake you wired into the Core's holding chamber instead of a normal death.
  Notes:

- [ ] **Overloading the Core with your own energy to destroy it** `L` ^bgs-overload
  From the wiki: the Core hooks captives up to drain their power, but flooding it with more ki than its systems can process short-circuits the whole star from the inside out.
  For us: a two-way boss finale in the Core Chamber — smash the conduits the hard way, OR deliberately pour maximum ki, ultimates, lightning or magic into its siphon cables (`ki and mana are the same thing`) to push an overload meter past breaking, triggering a meltdown and a timed escape to your pod.
  Notes:

- [ ] **Chain-reaction shutdown when the Core dies** `S` ^bgs-shutdown
  From the wiki: the instant the Main Computer blows, every chrome clone and robot guard across the planet sparks out and collapses into scrap.
  For us: tied directly to the Core's death — every active clone, guard and root-tower on the target world shuts down at once in a shower of sparks, lifting the sky tint and leaving salvageable wrecks behind.
  Notes:

- [ ] **Salvaged adaptive alloy and a dormant Star Chip** `M` ^bgs-loot
  From the wiki: the star grew from one self-repairing, combat-learning chip and flexible self-mending metal.
  For us: beating the Core drops Tinkerer/Smith salvage — an adaptive alloy (armour trim or Tinkering material that slowly knits durability out of combat or grants brief resistance to the last hit type taken) and a dormant Star Chip relic to study (dangerous if left powered near scrap).
  Notes:

## Already ours, so not listed

The Verdant World (`FarWorld.VERDANT`), space flight and craftable pods (`ZFighterSpace`, `PodEntity`, `PodClimb`), and planet liberation/conquest missions (`ZFighterSpaceMissions`). A space graveyard of dead ships and fleets (the Maw, `Perrito`) and a tyrant mining a far world (Rustfall's Iron-Master, `ZFighterRustfallStart`, `RustFactory`). Self-assembling tech swarms and nests (`WildNanites`, `NaniteSwarm`, `NaniteMobs`, `NaniteNest`, `Unbound`). Instant Transmission (`ZFighterInstantStep`), Ki Sense and Scouters (`ZFighterSenses`), ki and mana being the same energy (`Lore.md`), captive breakouts (`Breakouts`, `PrisonTalk`, `ZFighterRustfallStart`), and cutscenes/boss intros (`Staging`, `BossIntros`).

## Left out of this list

Dragon Ball's names, characters and exact designs (Big Gete Star, Cooler, Meta-Cooler, Cyclopian Guards, New Namek, Goku, Vegeta, Dende) — ideas and mechanics only, built with our own names, looks and lore. The "spaghetti star" parody/meme references from the wiki are left out (the wire-tangled Core interior is covered in `bgs-interior`).
