# Nanite suit (from the suit-breakdown video): plan for five PRs

Andy, 2026-12-16 (project thread "Grab frames from nanite video"): the video's nanite properties, licensed names removed,
picked on two pages. Every row below is Andy's saved answer (picks page https://claude.ai/artifact/LqyQbnvjND1bTBmGuqG1gd,
follow-ups https://claude.ai/artifact/KBCkHCwLxCwSbyKxpDbUrj). Video frames by section: Andy's PC Downloads\nanite-suit-frames.
His o1 note: "I will have the bots take some of the work so put the pr plans on the vault." Claude builds PR 1 (the legs,
as 1a + 1b); bots take PRs 2 to 5 in order, each opening only after the one before merges (they all touch
`power/nanite`). Use no licensed names in code, lang, comments or PR text.

## Standing rules for every PR here
- Ask-before-builds is done: these answers ARE the questions. Anything still unclear: `--note` a question, `status=blocked`.
- No chat discovery text (sounds, bubbles, overlay fine). No slash commands for player features. No version numbers in comments.
- Energy = `form/EnergyRules` (pool 100), refilled by `form/Minerals` (eaten minerals; redstone 30). Powers open by
  `form/NanoOpening` (starter, then days of use). Wheel = client `PowerWheel`, keys = client `NanoInput`, powers page
  `NanoScreen` + `PowerGuide`, hints `ControlHints`, key list `KeyGuide`. Read `.claude/skills/powers-keys` before keys.
- Guard is the **F key** (`GuardKey` / `GuardKeyClient.powerOwns`), not right-click.
- Tock (`tock/TockMind`, `TockTalk`, `TockWorks`): any NEW Tock line needs Andy's OK before it ships (approve page, hold PR).
- Octo Core = `rig/RigOcto*` (four arms, charge from the Core); Reactor Implant = `rig/RigImplant`; Rig Forge = `rig/RigForgeBlock`.
- Server gametests live in `src/gametest/.../test/nanite` (`runGametest`); add tests for new rules.
- Lore: a short "Lore (new)" para in the PR body for Andy's OK; never edit Lore.md without it.

## PR 1a: four back legs (nanite) [Claude, this thread]
- x1: a STEP of the legs form: four armoured pointed legs from the back unit while you stand on your own feet. The risen
  six (`NanoForm.RISEN`, `form/NanoArms`) is stronger and gets everything the four get.
- x2: four streams of cubes pour out of the back (between the shoulders), each grows, locks into a solid beam, tips harden
  into points last; ~0.5 s out, run back in the same way.
- x3: legs out = brace: knockback, blasts, wind, twisters, currents, being grabbed/dragged are held (points stab the
  ground, you stay put; someone you hold stays with you). Energy per hold.
- x4: when you swing at a foe, two legs strike it a beat later (3 dmg each). Never friends, villagers or the downed.
- x5: all-out switch on the wheel (or tell Tock): each leg picks its own hostile in reach, strikes every 0.5 s, fast drain,
  hostiles only.
- x6: falling with legs out, they reach the ground first: no fall damage up to 30 blocks; anyone you carry lands safe.
- x7: legs out, hold attack on a foe = legs grab its held item and pull: a tug the stronger side wins (disarm). They can
  also drag a mob closer.
- x8 + f3: nanite legs NEVER break: past ~40 damage they burst into loose cubes that crawl back to the unit, gone 20 s,
  return costs 25 energy; empty pool = they wait until you eat minerals.
- x9 + f1: not on the wheel at first. The first crisis (about to be pulled off something, falling into the void or lava,
  knocked down in a fight) bursts the FOUR out on their own and saves you; from then on they're yours. A SECOND, bigger
  crisis later opens the SIX (risen) the same way. Crisis unlocks are only for nanite suits and swarms.
- r2: legs out, sneak against a wall or under a ceiling = they hold you there, both hands free.
- r3: legs out, getting up after a knock-down is a quick push-up (half the time). Downed get-up unchanged.
- c1: mostly automatic; one key puts them out/in; the wheel has the all-out switch. c2: with Tock awake they act a beat
  sooner and pick better targets; Tock says a word the first time (line needs Andy's OK).

## PR 1b: Octo Core arms get the leg tricks, and can break [Claude, this thread]
- f2: Octo Core arms do all of 1a from the start (brace, strike beside you, all-out, catch falls, disarm tug, hang on
  walls, get-ups), no crisis unlock, paid from the Core's charge instead of energy. x9 note: the Octo Core is built with
  these installed.
- x8 note + f4: Octo Core arms are fully mechanical and CAN break: each arm ~40 damage, then hangs limp and does nothing.
  Mend at a Rig Forge with Rig Salvage, or with iron ingots in the hand (slower); a Tinkerer mends them for coin.

## PR 2: the skin [bot, after PR 1 merges]
- s1: keep as now (nanite pieces fill empty slots only, real armour counts as itself).
- s2: automatic stiffening: the spot you're hit on stiffens for a moment and takes a quarter off that hit, for a little energy.
- s3: the helmet key pours the mask down into a thin collar ring at the neck (and back up), no hand to the head; the
  collar seals nothing. Nanite suits only: the Rig's helmets stay mechanical.
- s4 + f8: arm shield: suited and empty-handed, the GUARD KEY (F) grows a shield on your forearm that blocks like a real
  shield, each blocked hit costs a little energy. It forms with the same pour animation as the legs (streams that lock
  solid). The whole-body shield wall (`NanoForm.WALL`, client `cloud/WallShape`) is RETIRED like the ball was; its wheel
  and powers-page slot goes to the arm shield. The bridge stays (`NaniteBlock` is shared with it).
- s5: a hard hit dents the piece it lands on (a few armour points off); the swarm closes it over 3 s from energy; empty
  pool = the dent stays until you eat minerals.
- s6: a torn-off piece with too little pool to re-pour: the other pieces thin to cover; helmet goes first (face shows).
- s7: heavy grabs, big beasts and Octo Core arms can tear one piece off; the torn nanites fall as a small swarm that
  crawls back within 10 s unless someone with a Rig or nanites picks it up first.
- s8 + f10: wrist launchers: suited and empty-handed, the use key (right-click) fires a nanite dart: 2 damage, leaves a
  few cubes on the target (what PR 5's pairing reads), 5 energy a shot. Look at `gadget/ThrownTrackerDart`, `NaniteTagItem`.
- s9 + f11: a Sorcerer player's Imbue (Kingdoms `Sigils`/`Spellcraft`) sets their element on a suit piece you hold out
  to them (fire gloves, frost boots...), and a town Librarian or Court Wizard enchants a piece for coin at their table
  like books (Kingdoms `EnchanterOrders`). The piece keeps it every time it pours (`form/SuitEnchants`).
- r4: the swarm and suit pieces weigh nothing in carry weight.

## PR 3: seal and air [bot, after PR 2 merges]
- l1: helmet + chest on = sealed: water (as now, `server/NanoServer` helmet seal), thin air up high, fire smoke and
  lingering poison clouds can't get at you. Note "and space travel" (f6, f7).
- l2: a separate air store of 3 minutes, refilled in open air or at the Nanite Chamber (PR 4).
- f6: sealed in deep space (`power/zfighter/SpaceFlight`, vacuum choke) you don't choke while the store lasts, then you
  do. The store shows as a thin bar while draining. Refill in any world's open air or at the chamber.
- f7: sealed and fully suited, reentry burn is taken by the suit: no flames on you, 2 energy a second, glowing plates.
- l3: blacking out from no air (drowning, thin air, smoke) with nanites in you: helmet and chest pour on by themselves,
  you come to after 3 s instead of the full faint. Once per 10 minutes.
- l4: folded into the seal. l5: soft hiss as it seals, the world a little muffled while sealed, your own breathing when
  running or underwater. Sounds only. l6: no parachute (skipped).
- Thin air today: `zfighter/ZFighterHighSky`, `zfighter/breath/Breath`; smoke: Kingdoms `PowersCompat` reads fire smoke.

## PR 4: back unit, pod and chamber [bot, after PR 3 merges]
- a3: a small gunmetal unit with an amethyst seam shows between your shoulders while the suit or any form is on; the
  suit spreads from it instead of from the chest (client `SuitLook` ripple). PR 1a's legs already pour from it.
- f5 (a3 note): the Reactor Implant's four panels meet in a small gunmetal back unit with a seam in the Core's light
  colour, and the arms unfold out of it the way the nanite legs pour out (streams that lock, tips last), as plates sliding
  out instead of cubes (client `rig/RigOctoClient`).
- v1: a Nanite Chamber block made at the Tinkerer's bench: pour your nanites in to leave them home (safe from theft,
  captors and new-life wipes), feed it redstone to charge them, take them back by hand or call them by pod. Andy's note:
  it needs an animation of the swarm spilling into and out of containment.
- a1 + f9: the pod: call your chamber's nanites from the wheel or ask Tock; a pod launches from the chamber and flies to
  you (about a block a tick across loaded land) and docks on your back. It can also be fired at someone else (aim at a
  friend: player or villager on good terms) to pour a helmet and chest on them: sealed and caught from falls, and it
  STAYS ON THEM until you call it back.
- a2: booster and shell break off in the air and crumble into nanite dust as they fall. Nothing to pick up.
- a4: Tock: if you black out from no air, a fall or drowning, Tock pours helmet and chest on and seals your air (ties to
  PR 3's l3); ask Tock "take me home" and it flies you there on thrusters, like the Rig's autopilot.
- v2: as now (Tinkerer's gift, chamber keeps them through a new life). v3 + f12: the Mad Tinkerer offers once; turn it
  down and he's warmer with you and the gift comes back a few days later with Tock already awake and talking; take it
  the first time = as now. (`TockGift`, Kingdoms `TinkererLab`.)
- r1: when the swarm pulls back together on the ground, the cubes tumble edge over edge toward you (flying cubes as now).

## PR 5: steering, pairing and the chip [bot, after PR 4 merges]
- c3: pairing: if your nanites get onto someone's Octo Core arms or Rig (a torn piece they grabbed, PR 2's s7, or a
  nanite dart, s8), for 20 s their arms stop obeying them and fight for you. Iron golems your nanites touch shut down
  10 s. (Rig's Mind already has a tech override: `rig/RigOverride`.)
- c4: the Octo Core gets a control chip from the Rig Forge. A heavy lightning or electric hit can burn it; then the
  arms' Mind fights whoever's near until you fit a new one (rare, warning crackle first).
