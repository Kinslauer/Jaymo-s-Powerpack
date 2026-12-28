# cutscenes that act you out - the cutscene engine
- **Cutscenes** (Andy: "a reliable in game cutscene engine ... so your character can act things out without your direct input"): a story scene can now be acted out. Your own body walks, turns, kneels, strikes and speaks in it with everyone else, the camera cuts between them, and your choices come up in between. `/kingdom scene rehearsal` plays a short one about two brothers and an axe.
- **They play the same every time**: every walk is worked out before the scene begins and runs on one clock; the cast do nothing of their own; someone who's missing is played by a stand-in; nothing can hurt you or them; monsters and passers-by in the way of the camera aren't drawn.
- **Skipping** (Esc or Backspace) ends a piece where it would have ended, so nothing is missed. With films set to none, only the choices come up.
- **Two players** can be in one scene, and a choice can need both to agree.
- Tales have a `cutscene` step; docs/Cutscenes.md has the format, and `tools/story_scene_check.py` checks every scene file (`Staging`, `SceneRoute`, `SceneTrack`, `SceneActs`, `StageClient`, `SceneCamera`, `ScenePose`). The older story scenes play as before.
- The raider who begs for his life no longer has a long dash in his last line.
- Game-tested on a server; not seen in the game itself: the poses and the camera need Andy's eye.
