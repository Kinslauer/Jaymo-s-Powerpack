# Hitting back is self-defence; a Hollow is a monster
- **Self-defence**: hitting back at someone who hurt you in the last 10 seconds, or who is set on you by any fight (a Hollow, a vampire hunting you, a caster, a changeling stalking you), is no assault. Nobody squares up, nobody joins on their side, and nothing goes on your charge sheet (`SelfDefence`, `Retaliation`).
- **Fair game**: a Hollow or any outlaw (looter, assassin, bandit, camp folk), a vampire that has shown itself, a turned werewolf, a symbiote's host or a known crook can be struck without it counting as an assault.
- **MCA's guards**: a fair blow no longer raises MCA's village bounty, so guards don't warn you ("That's enough!") and then set on you. A guard or soldier on you for the law's sake still brings the others (`McaFairHitMixin`).
- **A Hollow fighting in town is a monster**: the timid scream and run, and guards and the brave go for it (`Bloodshed`, `Frights`, `Emergencies`, `HollowCaptains.foeOf`).
- **Wrong brawls undone**: if someone you struck turns out to be fair game within 10 minutes (shown as a vampire, turned, slain as one), the brawl ends, the assault comes off your record, a guard taking you in lets you go, and a held hearing comes at once with nothing standing (`Hearings.pardon`, `HeldBack.pardon`).
- Server log: `[brawl]` lines for who struck whom first, who joined, and why it was or wasn't an assault.
- Built; not played.
