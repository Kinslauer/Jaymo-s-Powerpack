# Red symbiote body no longer drawn black; inhabited, the off hand empties
- **Black body fixed**: the red symbiote's slender body (and its arms in your own first person) drew as a black
  silhouette with red blotches. Its glow sheet was opaque black wherever it didn't glow, and 26.3 draws glow
  (`RenderTypes.eyes`) as see-through, no longer added on, so the black painted over the body. The glow sheets now have
  a clear background (dim pixels fade with their brightness): `web_symbiote_slender_glow`, `web_symbiote_bighead_glow`
  (the black and white big heads had the same fault) and the Plasma, Vespera, Viridian and Hybrid forms' emissive
  sheets.
- **Off hand emptied** (Andy: "The shield and any other offhand should be unequipped when inhabited"): while the
  symbiote's big body is on you, whatever is in your off hand goes back into your inventory (or falls at your feet if
  it's full) (`WebSymbiote.freeOffHand`). A mob or villager it inhabits drops what it held in its off hand
  (`WebInhabit.tick`).
- Debug: `/powerdebug web symbiote takeover` starts a takeover; `/powerdebug web symbiote big on|off` holds the big body
  (the red one's) on or off.
