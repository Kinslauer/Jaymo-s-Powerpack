# Captors leave a calm captive be: no camp horn, searches or rally on their own captive; hired sellswords count as captors
- **Why the whole camp jumped you in chains** (Andy, 2026-12-17 clip, Deck log 19:31): you fought Yrskrot, fell on its punji stakes and were taken to that same camp. A camp member then saw you on its ground, took you for a trespasser and blew the horn (`SpottedWord`, from the stealth picks). On alert, every fighter of the camp was aimed at each "foe" on its ground every quarter second, straight onto the villagers' brains, which the captive rules never saw. Searches begun before the capture also found you at the stake ("Found you, rat") and set the finder on you.
- **Now** a captive in a camp's chains is never that camp's foe, whatever they did before they were taken:
  - the horn isn't blown for them, the alert's fighters don't go for them, and being taken clears them from an alert already running; a captive lashing out is still dealt with by the one captor who saw it (`CampAlarm`, `SpottedWord`, `StoryHard`);
  - no one is set on a captive their captors spare by any rally or order (`Comrades.aim`);
  - captors don't grow suspicious of them, go looking for them, follow their blood, or "find" them in a search begun before the capture (`GuardWatch`, `Senses`, `SearchPlans`, `BodyFound`).
- **Hired sellswords** (scalebanes, froglins, plague bearers, the watch beast) count as captors of the camp that keeps them: a scalebane kept its old aim after the capture and shot the downed captive again and again (`CaptiveConduct.captor`).
- **Server crash fix**: a villager finishing a drink with nothing left in hand crashed the server ("Item must be non-empty", `WaterChores.drank`).
- Built; not played.
