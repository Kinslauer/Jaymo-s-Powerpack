# Story screen's note button: left click narrator, right click music
- **One button, two clicks** (Andy: "left clicking the top right icon should stop the narration, right click should stop
  music"): the ♪ in the top right corner of the life story and the "Your story is ready" screen still squelches the
  narrator on a left click (or Enter/Space). A right click now stops the music: whatever song or track is playing stops
  at once, and the game picks no new song (and shows no "now playing" toast) while a story screen is up. Right click
  again and a song for here starts straight away.
- The tooltip says which click does what, and what each does now: "Left click: squelch the narrator / let the narrator
  speak again", "Right click: stop the music / let the music play again". The note is dim while the narrator is
  squelched and struck through while the music is stopped.
- Both choices are kept for every later story (the music's in `config/jaymoskingdoms-story-music.txt`); the music one
  only rules the story's screens, so music comes back as usual once you're set down.
- `NarratorSetting` (`musicStopped`, `flipMusic`, `holdsMusic`, tick), new `tweaks.StoryMusicMixin`
  (`Minecraft.getSituationalMusic`), lang part narrator-squelch.
- Built; not played.
