# talk dialogue review - no more dead ends, "Is that so?", vipers, limbs and gender
- **Reworded**: 121 talk lines that made no sense, promised something the game never gives, or ended on a question nobody
  could answer (Andy's edits on the dialogue review page, and the suggested fix for the rest).
- **They ask, you answer** (`TalkAsk`): 40 lines that ask or dare you something now put it to you, with one reply of yours and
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
- **Our own stock talk** (`StockTalk`, `McaStockTalkMixin`): hellos, chats, jokes, stories, handshakes, hugs, flirting, family,
  trades, guards, staying and hiring now use 789 lines of ours, in five voices shared out among MCA's personalities, instead of
  MCA's. The server picks the line, so "Is that so?" can follow a hello, and a player doesn't hear the same line again for the
  next 24 while there's another to say. Add more by number in `stock-talk.json` (from 0, no gaps). MCA's own words stay for
  gifts, weddings, children, chores, cries and rock, paper, scissors.
- **Ruin Keepers**: each city's keepers tell how it fell, why they ask for emeralds and where the map goes in their own words
  (24 paragraphs, approved by Andy).
- Not changed: the supper offer and the pledge's thanks, flagged by mistake on the page.
- Built; not played.
