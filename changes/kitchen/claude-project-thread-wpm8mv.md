# Throw a dragged body, set a body down where you point
- Andy (2026-12-01): "I'd also like a way to throw bodies from a drag, or at least dropping them where your cursor is."
- **Dragging a body:** sneak + right-click heaves it along your look (`CorpseEntity.heaveFromDrag`: the carried throw's
  reach, 0.8 of it since it's swung from one end; smaller bodies and more brawn go further). A plain right-click on a
  block swings it over and lets go so it lands on that spot (`swingTo`). A click at the air still just lets go; butcher
  blocks, the great spit and meat hooks work as before.
- **Carrying a body:** a plain right-click on a block now sets it down on that spot with a short lob (`setDownAt`)
  instead of dropping it at your feet. A click at the air still drops it; sneak still throws; butcher blocks, campfires,
  the great spit, hooks, horses and butchers work as before.
- The spot is where the crosshair meets the block (its top, or just off the side clicked), checked on the server to be
  within your reach. `Payloads.DropCarried` carries it. The "Dragging it" line says the new controls.
- Built (Kitchen compileJava + client); not played. Dragged downed people (Jaymo's Powers' carry) are unchanged: sneak +
  right-click still lifts them.
