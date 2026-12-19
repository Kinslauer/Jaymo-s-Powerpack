# Ask the way to their home; freed captives can be lost and ask a local

Andy (2026-12-18): "you should be able to ask them the way to their home, there is a chance they dont know". His picks h1-h4.

- Ask the Way has a new row, Your Home, for anyone (`HomeWay`, `Directions.Place.HOME`).
  - In their own town they point you to their house, or walk you there like any other place, with lines of their own
    ("My house? Come, I'll show you.", "Here we are. This is where I live.").
  - Away from home (past 192 blocks from their bed: a freed captive, a wayfarer, someone met on the road) they tell you
    which way their home town lies and how far, and turn to point. A lone house with no town is told as such. One with no
    home at all says so.
- A freed captive can be lost (h2): sure of the way within 300 blocks of home, less and less likely farther out, and only
  1 in 10 past 1500; a child is sure only within 64 blocks and a fifth as likely past that. Each one's sense of direction
  is fixed, so asked again nearer home they know the land, and while following you they say so of their own accord
  ("Wait, I know these hills!"). A lost captive's plea in chains names home but not the way, and the take choice stays.
- Lost and brought into any town not their own (h3), they ask the nearest grown local, who answers, and then they tell
  you the way. A local knows the towns of their own realm and any within 1500 blocks of their town; one who doesn't say
  so, and the captive tries the next town.
- No shared tongue (h4): Your Home works without one (`Languages.SIMPLE_COMMANDS`). They turn and point, shown as a
  `*gesture*` anyone follows, and the rest is in their tongue, heard word by word. Below fluency the gesture comes first
  for anyone part-heard too. Other places on Ask the Way still need a shared tongue.
- Lang: `directions.json` (`directions.jaymoskingdoms.home.*`), `captive-talk.json` (`captive.ask.<who>.lost`,
  `captive.gesture.lost`), `gui.json` (`gui.button.way.home`). `tools/check_lang_keys.py` families for both.

Built; not played.
