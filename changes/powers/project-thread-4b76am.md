# /unlockall - unlock everything for testing, no op needed
- **/unlockall** (or **/unlockall <player>** for someone else): anyone may use it while the testing switch is on (`config/jaymos-testing.properties`, `unlockall=true`, written on first use; set it false for release). Ops can always use it. Works in single player without cheats.
- Plays the big milestone fanfare once, with a gold line saying what opened.
- Opens this mod's part: every ability and the last Mastery rank, Z Fighter forms, God form and ki sense, Xenoform forms, every learnable swing, boxing styles mastered, every enchantment level, every costume pattern, every recipe in the recipe book, all of alchemy, the twinblade, every expression, the Within. Then Kingdoms' part.
- **No power yet**: the powers screen opens on every power to pick one (Xenoform too); the Z Fighter has a "Choose as Legendary" button that makes you a Legendary Warrior-born (heritage made Warrior-born). The picked power comes unlocked.
- **/unlockall undo [player]** puts back every saved mark of ours the unlock changed (a picked power goes again), and forgets the recipes it taught.
- Settings page (H menu gear): a "Testing (ops)" section with Unlock everything and Put it back, shown to ops only.
- Classes: core/TestUnlocks, Powers.choose, PowerScreen, SettingsCatalog, ZFighterLegendary.bornLegend, ZFighterTraining.unlockAll. Built; not played.
