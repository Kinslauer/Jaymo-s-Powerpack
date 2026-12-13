# interact key on right-click - a guard so one click doesn't do two things
- **Interact bound to right-click** (the same button as Use): the key works only on what the crosshair is on, never the walk-up pick, and only does what right-click itself doesn't: lighting and snuffing candles and campfires, and picking up items on the ground and lanterns. Doors, chests, stations, rides, trades and bodies are left to right-click, so a tap on a body is the drag, not a drag and a search.
- On right-click the key tells the server the prompt it showed, and nothing happens if that changed (a candle right-click snuffed isn't lit again, a door it opened isn't shut).
- Classes: `client/interact/InteractKey` (`ON_USE`), `interact/Interact.Use.expect`.
- Built by CI only; not played.
