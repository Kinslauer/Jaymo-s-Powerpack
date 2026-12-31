---
type: plan
status: half built
page: https://claude.ai/artifact/Haj2iqCqiJsWuNH3esb3jV (db picks/answers)
created: 2026-12-31
tags: [plan, symbiote, black-reef]
---

# The Reef King comes: what's built and what's left

Hand-over from the Claude thread that was building it. Andy, 2026-12-31: "put what you have on the vault, and i'll have someone else finish".
Task: [[reef-king-finish]]. First draft of the list: [[King-in-Black pick-list]]. Written 2026-12-31 against master 2247aa7db (Powers 0.41.59).

Andy picked **all 25** ideas on 2026-12-30: **15 are in the game, 5 are written and waiting in open PRs, 5 haven't been started.** Nobody has played any of it.
Reason only.

## His answers

- **How much at once:** one more thing each night. "Each night brings the drakes and one of the things you tick, and it gets worse the longer he's up there."
- **His one note, on the star's host:** "this can give a non solmeri their power and gravitas, and give a solmeri a new ultimate like Ea or the event horizon". Built, #4561.

## Rules the page promised him

- Whatever comes with his sky stops when the sky breaks.
- Nobody he takes dies of it. People, animals and pets all get up again.
- Only a few run at once, and only near a player, to spare the Deck.
- Our own names and looks. Nothing from the comics.
- No player commands and no chat text. Operators get a way to start each one.
- Andy reads any lore paragraph before it goes in. None has been written for this.

## In the game (15)

| Pick | PR | Op test |
|---|---|---|
| Light brings the drakes; he takes animals too | #4517 | `/blackshell thing beasts`, `/blackshell raid` |
| Ring a hole in the sky | #4518 | `/blackshell shut 100`, `/time set noon`, `/blackshell hole` |
| Shadows of him | #4520 | `/blackshell thing shadow` |
| Everyone you free weakens him; pull your symbiote back | #4521 | `/blackshell king` in a black or red symbiote |
| Wake the Living Blade; ride a drake into a wall | #4522 | none, use the blade and a web slinger |
| One minute inside the black; the hound | #4526 | `/blackshell thing nest`, `/blackshell hound`, `/give @s jaymospowers:white_capsule` |
| A harpoon with lightning in it | #4553 | `/give @s jaymoskingdoms:storm_harpoon` |
| Vampires come out at noon | #4555 | sky shut, noon, a haunted castle |
| The star takes a host | #4561 | `/blackshell star` |
| A sapling that grows into a house; a splinter of raw magic | #4563 | `/give @s jaymospowers:hollow_sapling`, `/blackshell thing splinter` |

Every test starts with `/blackshell start`. How each one works, class by class: `docs/Reef-Invasion-Plan.md` in the repo.

## Written, in open PRs (5)

Three PRs, **stacked in this order**. Each branch holds the ones before it, so merge them in order, as **merge commits, not squash** (a squash makes the next one conflict).

| Order | PR | Branch | Picks | Op test |
|---|---|---|---|---|
| 1 | #4566 | `claude/reef-crypt-ship` | Something wakes in a crypt; a ship going down | `/blackshell thing tomb`; `/blackshell thing ship` by the sea |
| 2 | #4569 | `claude/reef-jail-deep` | Let the prisoners out; wake the deep | `/blackshell thing jail` in a town; `/blackshell thing deep` by an ocean |
| 3 | #4570 | `claude/reef-nether-truce` | The black gets into the Nether | `/blackshell nether`, in the Nether |

Checks at 09:42 UTC on Dec 31: **#4566 and #4570 all green**, no conflicts. On #4569 everything passed but Kingdoms' game tests, still running after 12 minutes. #4570 holds all of #4569's code and passed the same tests, so it's most likely the known hang: cancel that job and run it again.

None of the three has been played.

There is no work outside those branches. The old session's machine is gone, and everything it had written was pushed.

## Not started (5)

The words in **bold** are what Andy ticked, word for word from the page. "Start at" is a pointer from reading the code. "Suggested" is Claude's idea and Andy hasn't seen it.

### A giant walks with him `L` ^kib-colossi
**When he comes down to fight, something about 100 blocks tall comes over the hill wearing the black. Bring it down, and a Tinkerer or nanite user can climb in and walk it for a few minutes.**
![[Assets/reef-king-picks/r-colossus.webp]]
- Start at: Kingdoms `colossus/PatronColossus` and `Colossi` (an 80-block figure that already walks where nothing else ticks, but is never solid and never hit), `docs/Colossus-Model-Spec.md`, `ReefKing`, and `ShellNights` for when he comes down.
- Suggested: hit it at the ankles and knees so nothing 100 blocks tall needs real collision, and make its steps particles and shakes near players only.

### Cut what keeps him alive `L` ^kib-blade-tether
**A headless giant drifts between living and dead, full of the people he's killed, each dreaming their best day. Wake them and cut the thread, and he dies where he falls. Nobody has to carry him to the sun.**
![[Assets/reef-king-picks/r-tether.webp]]
- Start at: `KingSeized` (how he's finished today: carried into our sun or the Reef's star), `ReefCrown` (who takes his place), `BlackShell#breaks`, `ReefWorld`.
- Keep: finishing him this way must still give the crown to whoever does it, and the two endings there are now stay.

### A spire that hears everything `M` ^kib-hive-spire
**For symbiote hosts. Put your hand on it and you know where every drake, hive and taken person is, and loose symbiotes come when you call. He hears you too, and that night he comes to you.**
![[Assets/reef-king-picks/r-spire.webp]]
- Start at: `WebHive` (it already raises a small spire over a hive's heart), `ReefHosts` (what the Reef makes of each strain), `Taken`, `WebSymbioteBlob` (loose ones), `ShellNights` (where he comes that night), `ReefHeart` for the look of the red veins.
- Suggested: this is a good first one. It's the smallest of the five.

### Die, and wake up inside the black `L` ^kib-hive-purgatory
**Only while the sky's shut, and only if your bond is deep. You wake in a pale copy of the place, with others who wore it before you. Break the pale drake's chains and ride it back to your body.**
![[Assets/reef-king-picks/r-wake.webp]]
- Start at: `WebSymbioteBond` (how deep the bond is), `ReefDrake` and `DrakeReins` (riding one), `BlackShell` (is it shut).
- Watch: what happens to the body and its things while they're in there, and that a player who logs out inside gets home.

### The people who hunt symbiotes `M` ^kib-guardsmen
**Once it's over, heavy plate and sonic fists come looking for anyone who wears one. Follow them home and you'll find who they've locked up.**
![[Assets/reef-king-picks/r-hunters.webp]]
- Start at: `BlackShell#breaks` (it's over), `WebSymbiote#noise` (what a loud noise does to a symbiote), and the sonic moves in `mortal/gravitas`, for effects only.
- This is the one thing that comes *after* the sky breaks, so it isn't a `ShellThings` night.

## How the nights work

- Add one with `ShellThings.add(id, fromNight, Thing)`: `begins`, `tick`, `ends`. The first night is 0. What hasn't come yet goes first, one at a time, all over by dawn. `/blackshell thing <id>` starts it.
- One that lives in Kingdoms goes through `KingdomsThing`: a Kingdoms class with static `begins(ServerLevel, Vec3, int)`, `tick(ServerLevel)` and `ends(ServerLevel)`. `KingdomsThing.Fought` also sends drakes once `fighting()` says so.
- New attachment classes have to be named in `JaymosPowers.registerAttachments()`.
- Add a numbered patch to `docs/Reef-Invasion-Plan.md` and a note in `changes/<mod>/` with each PR.

See **Building it from the cloud** in [[Unknown-Regions-Plan]] for the CI lessons; they hold here too.
