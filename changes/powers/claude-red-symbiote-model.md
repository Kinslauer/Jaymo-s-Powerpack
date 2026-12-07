# Red symbiote body no longer drawn black; inhabited, the off hand empties
- **Black body fixed**: the red symbiote's slender body (and its arms in your own first person) drew as a black
  silhouette with red blotches. Its glow sheet was opaque black wherever it didn't glow, and 26.3 draws glow
  (`RenderTypes.eyes`) as see-through, no longer added on, so the black painted over the body. The glow sheets now have
  a clear background (dim pixels fade with their brightness): `web_symbiote_slender_glow`, `web_symbiote_bighead_glow`
  (the black and white big heads had the same fault) and the Plasma, Vespera, Viridian and Hybrid forms' emissive
  sheets.
- **No slabs in first person**: in your own first person (with the body shown), the upper tendrils swung forward over
  your shoulders. On the strain's own body (the red one's slender body, the big body) they're the crown's size, so they
  filled the view in giant red slabs. There they now keep their back-and-shoulder rest in first person too
  (`WebTendrilLayer.TendrilModel.setupAnim`); strikes still reach out to their target.
- **Off hand emptied** (Andy: "The shield and any other offhand should be unequipped when inhabited"): while the
  symbiote's big body is on you, whatever is in your off hand goes back into your inventory (or falls at your feet if
  it's full) (`WebSymbiote.freeOffHand`). A mob or villager it inhabits drops what it held in its off hand
  (`WebInhabit.tick`).
- Debug: `/powerdebug web symbiote takeover` starts a takeover; `/powerdebug web symbiote big on|off` holds the big body
  (the red one's) on or off.
- Played in a test instance: the red slender body and its first-person arms draw red-veined, the shield left the off
  hand, first person is clear apart from one low tendril's edge at the bottom left. Not tried: the black and white
  big heads, the four mutation forms' glow, an inhabited mob dropping its off-hand item, tendril strikes in first
  person.
