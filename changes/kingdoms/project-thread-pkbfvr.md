# guided first hour: cutscenes and one road
- **Cutscenes at the big beats** of the guided first hour (`tales/the_first_hour.json`), acted on the story-scene camera
  with your own body in them: waking (the keeper sets the water down by the bed and sits, then you answer her), out to the
  ring (she walks you there and hands over the practice sword), the thief (she hears the hens, and you see the thief
  kneeling at them), the parting at the gate (she walks you down and lifts the bar), and walking into the town. Any length
  the scene needs (`story_scenes/first_hour_*.json`).
- **Skipping**: a left or right click (or Esc) skips an acted scene, in every acted scene, not just these. A skipped scene
  still does all it was meant to. When any scene ends, the camera glides back into your eyes instead of cutting, and your own
  body isn't drawn while it's that close.
- **One way out**: the yard wall gets a fence rail (no stepping over it) and its gap three fence gates. They're held shut
  until the keeper opens them, at the parting or when you tell her "I'll take my chances" (`WrittenStarts.held`, kept per
  player; a scene opens one with the hook `written_gate.<key>`).
- **She keeps you on the road** (`TaleTending`, a tale's `"tending"`): wander off and she calls you back by your character's
  name, then walks over to you. Stand a minute without doing the one thing asked and she says it again, over her head,
  never in chat (a step's `"nudge"`).
- **Only the one thing to do**: a lesson step in a tale shows just its current move and its keys in the lesson box (the
  drill card, with the count), not the whole lesson.
- Tale cutscene steps take `after` (seconds to wait), `toward` (face the stage from `at` toward another place, so a turned
  build's marks stay right) and wait up to 10 s for a cast member who isn't there yet. A scene and a place's entrance film
  wait for each other.
- Story scene speakers: a player is named by their character's name, never the account name, and a real person keeps
  their own name unless the scene gives them one.
- The waking scene's choices have your character say their own line, different from the button's.
- Checks: `tale_check.py` knows `tending`, `nudge`, `after`, `toward` and `who` on a cutscene.
- Built; not played.
