# foes don't get you up, robbing reads as robbing, whom people serve
- **Foes keep away while you're down**: nobody from the side that downed you comes to tend you while that fight is on.
  That means anyone who hit you or whom you hit, anyone of their side (a realm's or camp's people, a band; a guard of no
  realm only near the fight) and anyone who just robbed you. Others still come by temperament. A fight is forgotten
  5 minutes after the last blow (`DownedFoes`, `Downed.findHelper`).
- **A kindhearted foe** never comes while the fight is on. Once it's been calm a minute, with none of theirs fighting
  near, they may come back and patch you up ("Not like this. Hold still."), and the nearest of their side scolds them
  (`DownedFoes.comesAnyway`).
- **Foe lines as you go down**: the side that downed you says a foe's word by temperament ("Stay down.", "That's that,
  then.", a laugh from the spiteful). The worried lines ("Someone's down! Fetch help!") come only from people not
  fighting you (`TemperamentWays.downed`).
- **Mugging reads as robbing**: the robber kneels at your belt and pack, not by your head. He pulls each thing out, holds
  it up a moment in his free hand, then tucks it away, with the rustle as before. Struck down with it in hand, he drops
  it (`Muggings`).
- **Tenders work with a bandage in hand** (a camp's folk a rag), only while kneeling, never kept or dropped (`HandProps`).
- **Jade shows whom someone serves**, under their name: "Guard of the fief of X", "Archer of X", "X's camp",
  "Serves no realm", "Fallen realm: X". It shows only once you know their colours (been in their land or camp, or seen
  one of their guards close) or they've told you (introduced). Townsfolk show nothing (`Allegiances`, `JadeNpcServe`).
- Built; not played.
