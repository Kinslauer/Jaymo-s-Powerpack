# Rings of power

Andy asked (2026-12-29) whether the rings of [The Rings of Power](https://www.curseforge.com/minecraft/mc-mods/the-rings-of-power) can be baubles. His picks: https://claude.ai/artifact/8WBpdtqfjWnhbUCcdTY2QY

**Licence.** The mod (Hummel009, github.com/Hummel009/The-Rings-of-Power) is GPL v3, and its page credits its textures to Hummel009 and Iliamakar/Kenddie. The twenty pictures are used unchanged under that licence (`src/main/resources/licenses/rings-of-power/`). The code is ours. The licence says nothing of Tolkien's names, so the names are ours too.

**Rules he picked.** All twenty; one of each in the world, as the sigil wreaths; found, never made; our names; no night vision; the heavy curses; and in place of the mod's right-click, every ring wakes by itself near death.

## What they all do
- Go in either ring slot, and do nothing till a rest bonds them (they count among the three bonds).
- **One of each.** While a ring is out in the world no other is found. Burned or otherwise destroyed as a dropped item, it can be found again. A second one (from a command) is a likeness: it does nothing while the one is out.
- **Wake:** hurt to below a quarter of their health, the wearer gets four more hearts and quick healing for 10 seconds, once a Minecraft day whichever ring they wear. Dying doesn't bring it back sooner.

## The rings

| Ring | What it does | Where it is |
|---|---|---|
| Unseen Band | Invisible, as the mod's One Ring. Always clings | Halvard the Hollow, when he falls for good |
| Emberheart Ring | Fire can't hurt, as the mod's Narya | Bastion treasure, 1 chest in 12 |
| Calm Sea Ring | Breathe under water; half a heart every 5 s in it | Sunken palaces and buried treasure, 1 in 12 |
| High Wind Ring | Speed II and Jump Boost II, as the mod's Vilya | Peak harpy nests and End city treasure, 1 in 12 |

The seven patrons' rings are on that patron's champion (1 in 3). Each digs a tenth faster and takes a twentieth off every hurt, and:

| Ring | What else |
|---|---|
| Hearthkeeper's | Hunger a third slower |
| Anvil-Father's | Tools and armour wear half as fast |
| Deep Mother's | A fifth less hurt while wet |
| Green Huntsman's | Arrows 15% harder |
| Lantern Warden's | The undead hurt a fifth less |
| Crowned Sun's | Half a heart every 10 s under an open daytime sky |
| Ash Whisperer's | Blasts hurt half as much |

The nine dead kings' rings are on the cryptbound revenants under the barrows (1 in 4, any that is still to be found). Each hits half a heart harder and always comes with one of the four curses, which a cleric can lift, and:

| Ring of the | What else |
|---|---|
| First King | A hit weakens for 3 s |
| Frost King | A hit slows for 2 s |
| Blind King | Whoever hurts you is outlined for 5 s |
| Red Queen | A heart more a hit below half health |
| Plague King | One hit in four poisons |
| Shadow King | In the dark, monsters notice you from half as far |
| Horse King | A quarter harder from the saddle |
| Mad King | Every fifth hit in a fight half as hard again |
| Hound King | Your wolves bite a third harder |

The chances, and the numbers the pick page didn't give, are guesses to tune: the constants at the top of `PowerRings` and `RingEffects`.

## Where the code is
- `baubles/rings/PowerRing` (the twenty), `PowerRingItem`, `PowerRings` (one of each, curses, where they turn up), `RingEffects` (what they do), and the mixins in `baubles/rings/mixin`.
- Jaymo's Kingdoms says who fell through `PowersCompat.ringFalls`: `PatronChampions`, `barrow/Revenant`, `GreatNecromancer`.
- Without Kingdoms only the three chest rings can be found, and none is cursed.
