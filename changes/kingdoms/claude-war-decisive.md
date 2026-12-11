# wars stay decided: no more war declared and called off every few seconds between allies
- **Wars no longer flicker on and off**: a realm pledged to a side in a war (by a treaty of aid or a holy war's rally)
  no longer gets a war of its own booked against each realm of the other side, and once a fiefdom's seat is taken its
  old war is not declared again between its new overlord and that overlord's own ally. On the Deck, two allies in one
  war were declared at war and called "one realm" again every 5 seconds, stopping their builders and soldiers and
  loading the server.
- **Peace holds**: when a war ends, by peace or otherwise, the WAR between its realms is lifted at once, so the same
  war is not booked again the moment it ends (the truce now starts before anything else).
- A war only starts from a stored WAR between two sides that are genuinely opposed, by the same test that ends a war
  whose sides have become one (`Wars.oneSide`); a pair whose war just ended that way can't be put at war again for two
  minutes. A realm that becomes a fiefdom by losing its seat drops its pledge (`GreatWars.unpledge`); a fiefdom and its
  overlord are allied again when a war between them is lifted.
- **Worlds already caught in the loop mend themselves**: within seconds of loading, a war that only repeats an older war
  in which a pledge already sets the same two realms against each other is folded into the oldest such war (a
  war only counts if it was booked without the usual warm-up, and a realm counts only through its own pledge while
  free, never its overlord's, so a war declared the usual way always stands), with nothing paid or taken, and a
  fiefdom drops a pledge it still held to a side of a war (its overlord's side decides now).
  (`Wars.absorbDuplicates`, `GreatWars.dropFiefPledges`, every 5 seconds with the war check.)
- Built; not played.
