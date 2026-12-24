# Cold Sweat picks, wave 3 - the chameleon and its molt armour

Andy's Cold Sweat picks (2026-12-24), ported from Cold Sweat by Mikul (GPL-3.0; an unofficial port with his blessing,
`licenses/cold-sweat/`, art, animations and sounds listed in its `NOTICE.txt`).
- **The chameleon** (`chameleon/Chameleon`): a lizard of the jungles (Cold Sweat's weights: jungle and bamboo jungle 80,
  sparse jungle 35, desert 1), alone. It turns red in hot lands and blue in cold ones, and fades when it's hurt.
  - **Trust**: hold out a spider eye or a fish and it follows; use it on the chameleon to toss it one, and its tongue
    snaps it up. Three in ten win its trust. Once it trusts you, the same food heals it or readies it to breed.
  - **Riding**: with an empty hand, a trusted player's use puts it on their head; double-tap sneak to let it down.
  - **Pointing the way**: fed a hot thing (dead bush, nether wart, cactus), a cold thing (snowball, beetroot, sweet
    berries) or a humid thing (slime ball, fern, cocoa beans) by someone it trusts, it hunts for the nearest land of
    that kind and points its tail there, with green sparks, until you get within 20 blocks or 5 minutes pass.
  - **Silverfish**: it eats them.
  - **Shedding**: now and then its skin loosens; use it to pull the molt off (1 to 3), or the skin flakes away after a
    while. A grown chameleon also drops a molt when it dies, and one sheds as it grows up.
- **Chameleon molt armour** (`Chameleons`): Hood, Coat, Leggings and Boots sewn from chameleon molt (Cold Sweat's numbers:
  defence 2, 6, 5, 2, durability 12, enchantability 15). They keep the cold off in the cold and the heat off in the
  heat (Kitchen's new `adaptive_clothing`), never feel stuffy, and show red in hot lands and blue in cold ones. They wear
  Cold Sweat's own frilled shapes (`client/chameleon/ChameleonArmour`).
- Differences from Cold Sweat: it climbs on only from an empty hand; no advancements, death message or dispenser use;
  the armour's red and blue skins switch with the land instead of blending in.
- Not built or played in the cloud; the PR's checks are the compile and start-up test.
