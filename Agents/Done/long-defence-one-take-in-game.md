---
status: done
task: The Long Defence restaged in the game as the one-take film
branch: claude/project-thread-hgxy4z
with: 
pr: 4027
mods: Kingdoms
versions: 
started: 2026-12-23
owns:
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/LoreFilmClient.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/LongDefenceTake.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/LongDefenceSet.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/FilmCamera.java
  - kingdoms/src/main/java/com/jaymoskingdoms/films/LoreFilms.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/films/long_defence.tape
  - kingdoms/tools/humanoid_moves.py
---
# Long Defence, one take, in the game

**Task:** Andy (2026-12-23): "can you do an in game render for both now?" (The Long Defence one-take video and the Reason teaser). First the Long Defence: the game's own film is restaged as the one take (hero to hero down the line, clearings spread through the wood, then the chase, about two minutes) and replaces the 57 s film. The teaser follows in parts, each its own PR.

## Plan
- New timeline, places and one continuous camera path in LoreFilmClient, to the drawn film's timing.
- Soldiers each stamp out the fires their own way (new moves in humanoid_moves.py).
- Record the new tape in the cloud, check stills.

## Notes
- Andy's answers: Decisions.md 2026-12-23, "Both films, drawn by the game".
- The drawn film's source: project files art-overhaul/long-defence/one-take/src.

## Done
- PR 4027 (open, waiting on Andy to merge and watch it in the full pack). The film is the script `LongDefenceTake` on the
  set `LongDefenceSet` (real blocks, on the viewer's screen only) with the camera in `FilmCamera`; `LoreFilmClient` is
  the stage. Tapes carry version 2. Stamping clips are in `kingdoms/tools/humanoid_moves.py`.
- Played in the cloud six times (staged in normal mode, replayed from the shipped tape in low-end mode, 118 s both).
  Not checked: shader packs, sound, a kingdom's seat, multiplayer, the full pack.
- The film no longer shows the four fighting in pairs back to back (Lore, "How they fought it"); Andy has been told.
- Next for this thread: the Reason teaser in the game, in parts (frozen field's opening and ending first).
- Andy's capture feedback (2026-12-23): "very lpw framerate, and wooden signs seem to be dropping everywhere". Second
  commit on PR 4027: one shield in three of the line's and the host's can break (11 of 25 break, 6 at the ford; it was
  23 and 17), a break throws two stick-thin slivers gone after 50 ticks, new tape (436 KB). The cloud game draws 3 to 7
  frames a second, so a capture for Andy is made with `tick rate 2` and sped up ten times (60 fps, 51 to 60 new frames
  a second). Replayed from the shipped tape at normal speed in low-end mode (118 s).
- 2026-12-23 23:23 PR #4027 is merged into master; moved to Agents/Done.
