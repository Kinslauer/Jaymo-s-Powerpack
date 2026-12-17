# Stealth: bodies found, a town's alert, searches like people's, on edge after, your look remembered, word of a trespasser
- **A body found** (Andy's stealth pick b1): a guard or a camp's fighter who sees one of its own dead (a body of its realm or camp, or a villager of its town) or downed (of its side) cries out. It goes to the body with up to three of its side from within 16 blocks, and they search round it for the killer. The townsfolk still cry a body as before (`BodyFound`).
- **The bell and the alert** (b2): when a town's guard finds a body, or the townsfolk cry one, the town's bell is swung (heard at the seat if there's no bell). Its guards go on alert for 5 minutes (longer the higher the world tier about):
  - they see a quarter further;
  - the nearest four come to the body and search;
  - those walking the beat go in pairs;
  - every guard without a post tries for a gate or a door.
  A camp's fighter who finds one of its own blows the horn (`TownAlert`, `GuardBeats`, `CampAlarm.raise`).
- **Hiding bodies** (b3): bodies are found by the same sight rules as you. The dark cuts how far one is seen to a quarter, and a light in the looker's hand lights it close by. Tall grass, bushes and leaves halve it, and water cuts it to 0.4. The looker must be facing it, and a closed door hides it. Used by the townsfolk too (`BodySight`, `DeadWord`).
- **Coming round** (b4): a downed guard or fighter who comes round (or is revived) says so. Everyone of its side within 24 blocks then knows the look of the player who downed it, and where that player is, and goes to look (`BodyFound`).
- **Blood** (b5): where a person or a player was hurt, the spot stays marked for 3 minutes. It isn't drawn; the mark is only for the guards. A guard or fighter who sees fresh blood within 12 blocks, with no body by it, says something and goes to look about there. That is a lighter pull than a body, about as strong as a faint noise. Those who saw the blood shed take no notice of it (`BodyFound`).
- **Not forgotten** (b6): a guard is posted where a body was found till the next dawn, standing and looking about. The town stays on alert while the body lies there (`TownAlert`).
- **Searching like people** (m1): a person who lost you, or goes to look into you, goes to where you were seen. Then it tries two or three likely hiding places 4 to 12 blocks off, in the direction you went (all round, for a body):
  - tall grass, bushes and leaves;
  - beside a door;
  - round a corner, out of sight of the last spot;
  - up on a low roof, which it looks up at.
  The whole search lasts 15 to 25 seconds (longer the higher your world tier and the more watchful they are). At a bush they prod it with their weapon, and anyone within 1.6 blocks of them or of the bush is found. A searcher who found you after a fight goes for you; one that was only suspicious looks you over (`SearchPlans`, `GuardWatch.see`).
- **Searching together** (m2): several of one side searching for the same player near the same spot split up. The first takes the last-seen spot and the others each take a different hiding place first. After its first spot, one calls to another ("Anything?") and gets an answer ("Nothing here.") (`SearchPlans`).
- **On edge** (m3): after a search that found no one, a person stays on edge for 3 minutes:
  - it sees a quarter further;
  - it notices you in three quarters of the time;
  - it looks up twice as often;
  - a faint sound or a glimpse that would only make it stop and stare sends it straight to look (`OnEdge`).
- **Your look remembered** (m4): a person who was set on you or fought you knows your look for the rest of the day. It then notices you twice as fast and grows suspicious twice as fast, and the meter says "known". Your look is what you wear over your body (its kind and dye, not its wear) and which hood or mask you have on, so a change of any of it resets it (`Looks`).
- **Being spotted brings friends** (h1): one of a camp who is set on you, or sees you on its ground where you aren't welcome, blows the horn at once instead of waiting for a strike. A town's guard or fighter who sees you trespassing in someone's house, or in the keep after dark, shouts. A moment later everyone of its side within 20 blocks shouts it on, person to person, and each goes to where you were seen. A side shouts about the same player once a minute at most (`SpottedWord`, `Trespass.trespassing`).
- **Longer camp alerts** (h2): a camp stands down only after 3 minutes with no foe on its ground, and never before 5 minutes. At night on alert its fighters carry lights, and with no foe in sight, two of them hold the palisade on the side the last foe was (camps have no gates, so it's that stretch of palisade they hold) (`CampAlarm`).
- New lines in `lang/parts/wary.json`: body, report, blood, found, call, answer, posted, shout, pass.
- Built; not played.
