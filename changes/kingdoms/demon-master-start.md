# NPCs keep a scene's mood; the demon master is a Flame Avatar
- **A scene's mood holds** (Andy: "when NPCs speak to you they should have a theme or mood to the conversation and stick
  to it until given reason to do otherwise"): after the demon master said goodbye to the one he raised, he called out
  "Lovely day for it, stranger!" like anyone in a town. Now anyone who has just said a line of a story scene (all of
  Jaymo's Powers' lines, through the new `Speech.scene`) keeps that mood for 3 minutes (`SceneMood`). During that time,
  passing greetings, neighbours' meetings and routine pastimes leave them alone. If you talk to them or hail them
  yourself, they answer as usual.
- **Powers' characters speak in their own voice**: the demon masters, the Judge, the Keeper, a demon village's people
  and the rest of `ZFighterFolk` no longer greet, stare, follow or step in with a temperament's everyday lines
  (`TemperamentWays`).
- **The demon master is a Flame Avatar** (Andy: "The master should also be a flame avatar or dragon born like the other
  npcs there"): every demon master is of Emberborn blood and burns like the avatar camps' people: charred skin, glowing
  lava veins, embers and flame. He is not a member of any camp. Masters already standing in a world change the next time
  they are near a player (`ZFighterFolk.step`, `flameAvatar`, `VillagerLooks`).
- Built; not played.
