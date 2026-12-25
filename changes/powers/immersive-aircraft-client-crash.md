# The game starts again with Immersive Aircraft in
- **Every client crashed at start-up** with Immersive Aircraft in the pack: its camera hook asked for a timer that Minecraft 26.3 no longer passes there. It reads the game's own timer now, so the view still tips with the aircraft in first person.
- `ports/immersive-aircraft` (`GameRendererMixin`), now 1.7.0-26.3-jaymo.2.
- A test client started with both Immersive mods, applied every one of their hooks, and rode each aircraft and machine once on the ground in third person. Not flown, and not started with the rest of the pack.
