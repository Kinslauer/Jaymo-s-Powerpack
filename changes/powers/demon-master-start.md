# Raised by a demon master: the castle start found, a view of the Nether at the end, scene lines keep their mood
- **The Forbidden Castle start** (Andy: "this start also needs to be in the specified structure"): the start looks for a
  Forbidden Castle throne hall further out (4 rings of Incendium's spacing, not 2) and tries up to 6 castles in turn.
  Before, it took only the nearest castle and fell back to a demon village if that one stood in the ash barrens rather
  than the Gloam (castles rise in both), was someone else's start or had no floor in its throne hall. Castles in the
  ash barrens count now. It still searches from the Gloam, or from under spawn when no demon biome is found. A
  fallback to the village is logged as a warning, and each castle passed over is logged with its reason
  (`ZFighterStarts.throneHall`, `Scout.find` with an accept test).
- **The walk out ends looking at the Nether** (Andy: "it ended with a view of netherrack in my face"): in a demon village
  you walk out whichever of the four ways looks furthest into the Nether from the yard's edge (west past his post when
  none is clearly better). When the film lets go, you face the longest clear sightline from where you stand, favouring
  the way you walked (`ZFighterDemonHome.villageLane`, `openView`). The castle's hall walk ends the same way.
- **His lines are a scene's**: every Powers line said through Kingdoms' speech bubbles goes through Kingdoms'
  `Speech.scene`, so the speaker keeps that scene's mood (see the Kingdoms note). The one he raised also knows his name
  from the start (Kingdoms' introductions), so he is never shown or greeted as a stranger to them.
- Built; not played. Not checked: how far a real castle search reaches on the Deck world, or how long it takes there.
  The log lines `Demon master start: castle search ...` give the time of each try.
