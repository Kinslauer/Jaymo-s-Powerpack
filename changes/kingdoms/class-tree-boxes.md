# class trees: a picture in every box, a name you can read, no two perks on one spot
- **One box each**: sixteen pairs of perks shared a spot in the Thief's, Brute's and Ranger's trees, one drawn over the other, so the
  lower one couldn't be seen or pressed. They have boxes of their own now (the Ranger's archery perks stand below the spell
  upgrades). What each needs, costs and does is unchanged. `FeatureNodes`, `RangerTree`, `ThiefTree`. The log says so if two ever
  share one again (`ClassTrees.shared`).
- **Pictures**: every perk's box has its picture (its spell's, its school's, or an item for what it does), dimmed while it can't be
  learnt; they were all empty. `ClassTreeIcons`.
- **Names and lines**: the columns stand further apart where the window has room, a long name slides in its own space on a dark
  strip, and a line that would run behind another perk's box isn't drawn (the panel says what a perk needs). The Mage's sixteen
  columns are too close for names: the picture and the hover box tell them. `ClassTreeTab`.
- **Skills page**: the names round the star (Combat Arts, Weapon Forms...) find a free place by their badge instead of running into each
  other. `SkillScreen`.
- **Class list**: each row has a dark plate, so its words can be read with a bright sky behind. `PickerLayout`.
- Type-checked, and every class's tree laid out and looked through for shared spots; not played.
