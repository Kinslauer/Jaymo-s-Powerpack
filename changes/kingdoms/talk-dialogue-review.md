# talk dialogue review - no more dead ends, "Is that so?", vipers, limbs and gender
- **Reworded**: 121 talk lines that made no sense, promised something the game never gives, or ended on a question nobody
  could answer (Andy's edits on the dialogue review page, and the suggested fix for the rest).
- **They ask, you answer** (`TalkAsk`): 41 lines that ask or dare you something now put it to you, with one reply of yours and
  one more answer of theirs, or you let it go. Any line gets it by having `<key>.ask`, `.ask.i_say` and `.ask.said` in the
  lang file (`talk-asks.json`). Works for talk replies, the ends of conversations, talk openings, bubbles, typed chat,
  approaches and a workmate's greeting on the job screen (`Careers`).
- **"Is that so?"** (`GoOn`): the plain reply gets one more thing out of them that suits what they opened with, once a talk
  (`<key>.go_on`, or its set's, in `talk-go-on.json`). An opening without one still gets the general answers.
- **Vipers** (`Vipers`): desert folk call the animal mods' snakes vipers. They shout when one is near you both (at most every
  90 s a player), name it and its direction when asked about danger, and complain of them in small talk. Desert towns'
  boards can carry a bounty on 3 to 5 of them (four times likelier with one within 48 blocks) and a warning notice. None of
  it happens without a mod that adds snakes.
- **Limbs and gender** (`GearTalk`): lines about a stand-in, Frostborn-made or missing limb say arm or leg; the gilded plate
  talk says son and my lord, daughter and my lady, or child and your worship if you never chose a look in MCA.
- Not changed: the supper offer and the pledge's thanks, flagged by mistake on the page. MCA's own stock lines are still
  there until Andy has seen the new ones.
- Built; not played.
