# Nanites gather for you

- **Drops come to you.** What's lying within 3 blocks, in sight and with room for it, is drawn in along a thread of cubes. Never what a
  person dropped or owns: nothing thrown by hand (yours included), nothing that fell from a friend or a living villager, nothing set
  down to stay (keepsakes, quest finds). Your own things, spilled as you died, do come back to you. Not while you're disguised.
- **What your nanites pick up.** A new screen, on the powers screen and the power wheel's new Gathering page, laid out like the creative
  menu: paint any kind of thing Pick up, Leave or Eat, one at a time, by dragging, or everything shown. The swarm shot leaves alone what
  you've told them to leave, too.
- **Eat junk**, off until you switch it on: you keep one stack of each kind painted Eat (cobblestone, dirt, gravel and such to begin
  with), and what you pick up past that is eaten. Never anything named or enchanted, or what a person dropped or owns.
- **Long reach.** You reach blocks 2 farther, to dig, build and use them, never to hit. Past your usual reach the block is outlined in
  amethyst light and a strand of cubes flicks out to it.
- Drops come to you opens early for a new host, and the long reach a little later. A host with every power gets both as they use the nanites.
- Technical: new `PullServer`, `JunkServer`, `ReachPower`, `PickupFilter`, `Belongings`, `NanitePickupMixin`, `PullLook`, `ReachLook` and
  `PickupScreen`. Ported from Nanotech Body (MIT); whose a thing is, is ours. Game tests cover all four. The screen, the thread and
  the outline were not seen in a game.
