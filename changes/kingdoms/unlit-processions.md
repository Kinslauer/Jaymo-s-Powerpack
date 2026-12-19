# Unlit night processions, word in villages, and talking with them
- **Processions** (Andy's pick d2, beside The Graveyard's horde, which stays): on about half the nights a player is within
  160 blocks of one of the Unlit's standing crypts, a line of them comes up over it after dark, out of sight. A leader by
  the land's tier (Deacon, Bonereader or acolyte), two acolytes bearing a bier under a black pall, a Gravewright with his
  spade from the Wildlands on, and acolytes with lit candles. They walk to the nearest settlement within 420 blocks, or one
  of The Graveyard's graveyards near, ringing a bell and chanting in the Illager tongue.
- Out walking they go only for someone alone, or a player drunk on Kitchen's drink, that no guard sees; never the rest of a
  village. Whoever they bring down is carried to a cell of their crypt, and they turn home.
- At the town they dig up a grave laid in the last 4 days (Graves), leave it open, and lay the body on the bier under a
  grey shroud. A dead player's body is put back in the ground.
- They turn home late in the night; at the crypt, or once dawn comes with nobody within 32 blocks, they're gone, and a body
  they bring home is counted to the crypt (`Held.bodies`, for the rite to come). Bring them all down on the road and the
  body lies where the bier fell. Nothing of a procession is saved: any of them or a bier left in the world after a restart
  is taken out (`UnlitProcessions.MARCH`, `BIER_TAG`).
- **Word in villages** (d6): new word from the road, told on the hail wheel's "Any news?": `unlit_missing` (who was taken,
  named), `candles_seen` (a villager who saw the candles on the road), `grave_robbed`. Never where the crypt is. Those the
  Unlit hold are missed at their own town (`TownTroubles.missing` without a camp, from the town's seat), not the cell's.
- **Talking with them** (d7), two hail acts (the last two of 128): "Let me out", shackled in one of their cells, to one of
  them: if you pass (malice, a corrupted power or the Ash Whisperer) the chain comes off and the cell door opens, else
  they say no. "Sell them": someone alive on your lasso goes to a free cell (6 emeralds' worth, 10 for a librarian or
  cleric, 4 malice), a villager's body in your arms to the crypt (2, 1.5 malice). Cells full: they say so.
- Loading hint 443. `UnlitProcessions`, `UnlitTalk`; `Unlit.look` (procession prey, no post), `UnlitCrypts`
  (bodies, missed, cellOf/open/shut), `Graves.fresh`, `TownTroubles.missing(..., camp)`, `Hails.Act.UNLIT_FREE/UNLIT_SELL`.
- Built; not played. MCA's own night schedule may pull at the walkers (they're steered by walk targets every quarter second).
