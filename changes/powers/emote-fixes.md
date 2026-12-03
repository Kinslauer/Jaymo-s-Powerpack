# Emotes show on your body, in third person and with First-person Model
- **Third person**: none of the ] wheel's emotes showed (Andy's test): Fresh Animations and Touch'n Motion animated the arms back down over them. While an emote plays they now step aside, as they do for our other poses (`EmotePose.on` in `PoseTakeover`), and the emote is laid on the body MCA draws too (`ModelPoses`).
- **First person**: with First-person Model on, your own body (your MCA look) shows the emote on its arms, and the held-item hands step aside while it plays, instead of a separate pair of grey arms drawn in view. Without First-person Model the emote's hands are still drawn in view; the clap's hands now meet in the middle.
- The bow sets its body offsets instead of adding them, so it can't bend twice as deep.
- Built (compileClientJava); not played.
