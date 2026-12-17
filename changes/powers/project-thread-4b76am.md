# /unlockall - unlock everything for testing, no op needed
- **/unlockall**: any player may use it on themselves while the testing switch is on (`config/jaymos-testing.properties`, `unlockall=true`, written on first use; set it false for release). Ops can always use it. One chat line, no fanfares; works in single player.
- Opens this mod's part: every ability and the last Mastery rank, Z Fighter forms, God form and ki sense, Xenoform forms, every learnable swing, boxing styles mastered, every enchantment level, every costume pattern, every recipe in the recipe book, all of alchemy, the twinblade, every expression, the Within. Then Kingdoms' part.
- **/unlockall undo** puts back every saved mark of ours the unlock changed, and forgets the recipes it taught.
- Classes: core/TestUnlocks (+ ZFighterTraining.unlockAll). Built; not played.
