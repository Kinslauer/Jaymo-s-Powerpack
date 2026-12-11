# talk wheels - one word per slice, options on buttons, no preview of your line
- **Slices**: every first-ring slice of the hail wheel, MCA's talk and the illager talk shows one word (Reply, Ask,
  Relations, Favours, Pet, Talk/Bow/Introduce, Quests; Friendly/Introduce/Confront for strangers), shrunk to fit
  instead of cut ("Relatio..."). A slice that stands for one option has an arm out to a vanilla button with the
  option's whole label, as the later rings have; the button can be clicked too. The hail wheel's first ring is a
  little bigger (48).
- **No preview of your words**: the box under the talk wheels (MCA's talk, our talk boxes, the illager talk) that showed
  the exact line you'd say for the option pointed at is gone (Andy's pick: no box at all). Your words only show when
  your character says them; the quest tip still shows there when nothing is pointed at.
- Classes: TreeWheel (slices with buttons, sliceBoxes, sliceRightRoom, sliceBelow; sayBox removed), TalkFirst (word, button;
  preview removed), HailsClient, McaDialogueBoxMixin, TalkScreen, IllagerTalkScreen; lang talk-trees.json.
- Built; not played.
