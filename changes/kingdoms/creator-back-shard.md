# Back through the character creator, the Reason logo, and the spark shard on the hotbar
- **Back from every screen of character creation** (Andy: "it pushed me through the creator and i couldnt go back to
  modify the hair i wanted"):
  - MCA's "Who are you?" page has a Back beside Accept. It goes back into the life story, on its last page with every
    answer as it was. The server untells the story told before the creator (as `/kingdom story reset` does) and puts back
    the patron state from before it. MCA's creator is owed again with the look made so far kept, and it opens again once
    the story is told. A story skipped onto the creator's Life tab goes back to be told, as that tab's own button does.
    Only while the road is still to choose.
  - "What sets you on the road now?" (after the creator) had its Back greyed out. Back now opens MCA's creator again,
    straight on its looks; finishing it comes back to the road.
  - Not undone by going back: reputation a noble upbringing raised, the patron book a devout start gives, and a power
    affinity when the new story has no turn page. The temperament message can show again.
- **Reason logo**: the Minecraft Comes Alive banner on the "Who are you?" page is the pack's Reason logo (the title
  screen's, copied into Kingdoms' assets).
- **Lists start at the top**: each page of the life story starts scrolled to its top (the answer list, the info panel
  and the page); before, the answer list kept the last page's scroll. The skills screen (K) opened from the world starts
  its lists at their tops too (the tab it was on is kept).
- **Spark shard** (Andy: a crystal "in the middle of the hotbar" in place of the XP number, "grey and dormant until some
  new sort of ultimate ability is unlocked", "resemble an amethyst shard ... with no box"): a pixel-art amethyst shard
  on the hotbar's top edge, centred. The XP level number is no longer drawn. Grey and dormant; amethyst with a soft
  glow hugging its outline and a twinkle while a spark is held; pale violet and blazing once an ultimate is unlocked
  (no ultimate exists yet, so that look never shows: `SparkCrystalHud.ultimate` is where one hooks in).
  - It drifts to dark red as your karma darkens (blood and malice stages against light, the coarse marks every client
    already sees; about five steps, eased over a few seconds). The karma number itself still never reaches the client.
  - A corrupted power (Powers' Fate) turns it void purple with a pale negative outline, still reddened by the karma.
- Classes: client `SparkCrystalHud`, `McaCreatorReopen`, `mixin.mca.McaDestinyBackMixin`, `LifeStoryScreen` (`retell`,
  `canRetell`), `ui.PickerLayout.toTop`, `SkillScreen`, `ClassTreeTab.toTop`; `LifeStory.Retell`, `Patrons.restore`,
  `McaCompat`/`McaBridge.destinyAgain`.
- Built (build); not played. The MCA creator's Back and the creator reopened from the road are untested in game.
