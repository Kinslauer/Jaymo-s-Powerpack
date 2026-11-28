# No more talk card: every question is a talk, and every line waits for your click
- **No gold card.** Anyone who asks you something (a witness to your crime, a guard's fine, someone come over to talk,
  a teacher, a helmsman, a ship's crew...) now does it inside a talk: the talk camera turns on them, their words come out
  in the box low on the left, and your answers stand in the purple column on the right, as on MCA's talk and an
  illager's. Bribe, plead, threaten or let it go are the same answers as before, greyed out when you can't. The answer you
  pick is what you say on camera, then their reply. A talk you can ask anything keeps its box for a typed question under
  the answers. (`TalkScreen`, `DialogueCinematic`)
- **Click to finish, click to go on.** Every line in a talk's box (villagers, illagers, anyone asking you something,
  story scenes, your own lines) types out as before, but a click (or Space) while it types puts the rest out at once,
  without skipping it. Once it's out it stays with "Click to continue" under it until you click; nothing moves on by
  itself any more, and the answers come up only after that click. A line that arrives while another is up waits its
  turn. With no screen up (their reply after MCA's menu shuts) the click is caught, so it never swings at them or uses
  what you hold. (`TypedLine`, `DialogueCinematic`, `IllagerTalkScreen`, `StorySceneScreen`, `McaDialogueBoxMixin`,
  `TalkClickMixin`)
- Not covered: words floating over people's heads in the world (`SpeechBubbles`) still fade by themselves, since they
  aren't part of a talk. A talk the server ends for being idle (16 s with no menu) lets the person walk off while their
  last line stays in the box until your click.
- Built in CI; not played.
