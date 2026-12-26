# leveling window - a hub map for your power, and you choose which ability opens next
- **You choose**: the first ability still comes by itself (it is the one your starter grows into). After that a full mastery bar
  waits for you: the leveling page shows the abilities you may take, and the one you pick opens. The last one left opens by itself.
  Mastery earned while it waits is kept: it can leave the next one to choose at once, and past the fourth it goes to the ranks.
  The badge's next pip and its bar pulse while a choice waits, and H opens the page once. Everybody keeps what they know.
- **Leveling page** (H > Powers > Leveling, the inventory's power tab, and the Mastery tab of the Powers page): your power in the middle,
  a hub for each key (R, G, V, B, Z, X, C) and that key's moves round it. What isn't yours yet is a question mark; what comes next shows
  itself. On the right you as you stand, the picked move's keys and words, and Customize; under the map your mastery and the five ranks,
  with what each gives in its hover box.
- **Customize** opens the costume designer to plan a suit anywhere. It is still sewn at a Costume Table or by a tailor.
- Classes: `Mastery` (`CHOSEN`, `choosing`, `choose`), `PowerPayloads.LearnAbility`, client `level/` (`LevelScreen`, `LevelPages`, `PowerPage`,
  `HubLayout`, `MoveIcons`), `PowerControls.moves`, `CostumeScreen.plan`. Op test: `/power ready <player>` fills the bar to the next ability.
- Cost: nothing while the page is shut but one pulse on the badge; open, the map is worked out once a tick and laid out only when it changes.
- Built; not played.
