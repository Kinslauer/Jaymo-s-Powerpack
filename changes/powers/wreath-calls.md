# How a sigil wreath finds you
- **Deeds draw it.** What you do counts, unseen and unsaid, toward the wreath of its element: Verdant Resolve (earth: a hard fall lived through,
  crops and saplings planted, blows met on a shield, stone dug, an iron golem built), Azure Hope (water: the sick cured, the downed raised, somebody
  carried up out of drowning, fishing, swimming, the drowned slain), Indigo Mercy (air: flying, lightning lived through, somebody caught as they fall,
  phantoms, bees bred, great heights), Violet Devotion (ice: a night spent freezing, a companion kept warm by a fire, taming and breeding in the
  cold, strays, snow golems) and Starlight Dawn (curing, raising, slaying the dead, a night watched through, a raid won). One kind of deed only
  counts for so much in a day, so no one kind brings it in under three.
- **The dream.** With enough in you, you dream of it as you sleep, in its own colour. The next day, awake under the open sky and out of a fight,
  it comes down and hangs before you. Use it to take it. Walk 16 blocks off, or leave it three minutes, and it goes, and starts counting afresh.
  Log out, die or be drawn into a fight and it comes again.
- It only calls while nobody has it, and never somebody who already carries a wreath (but for Starlight Dawn). No star holds one that's on its way.
- **Handing one over**: sneak and use it on another player. The wreath moves, never a copy, and your bond with it ends.
- **Whoever stays away loses it.** 14 days offline, counted only while the server runs, and the wreath is back among the stars; the one they had is
  gone when next it's carried. The gamerule `jaymospowers:wreath_days_away` sets the days (0: never).
- Crimson Wrath, Amber Dread, Ochre Avarice and Ashen Eclipse call nobody until their villains are in the game. They still fall in stars.
- A night a wreath comes in a dream, no power's dream or nightmare does.
- Code: `wreaths/WreathDeeds` (what counts), `WreathCalls` (the dream, the hand over, who has been away), `CallingWreath` (the one in the air),
  `DreamCall`/`DreamView` (the dream shown), four mixins on the game's own advancement triggers (tamed, bred, built, cured).
- Cost: on the server a look at each player a second, the game's own counts read every 10 seconds, and carriers once a minute.
- Game tests: `WreathCallsTests`. Not played: how the dream and the coming look and feel hasn't been seen.
