# layered camp horns - longer calls, answers from the camp, and warbands that sound off as they come into sight
- Andy (2026-12-23): "All the encampment blares should be layered and longer, the orcs the longest, playing the drums as they
  crest the hill"; answers on the Camp horn questions page.
- **Longer, layered alarms**: goblin camps 8 s, barbarian camps 11 s, orc camps 15 s (were about 3 s). Each builds up: drums
  or one horn first, then more horns, chants and a war-cry. Four versions each. Made again by `tools/gen_camp_alarm_sounds.py`,
  with the long tusk-horns, war horns and drums of the teaser's opening.
- **The camp answers**: one or two others, clear of the fighting and well apart, raise a horn and take the call up from where
  they stand.
- **Cut short**: kill (or down) the one blowing and the call stops; anyone already answering carries on, and the camp is still
  roused. The blower now stands and blows for the whole call.
- **Heard farther**: orc alarms carry 144 blocks; barbarian and goblin ones stay at 96.
- **Warbands coming into sight**: the first time a player has a clear line (within 96 blocks) to a raiding band on the march,
  its call goes up once: orcs 9 s of drums and horns, barbarians 6 s, goblins 4 s. The orc and barbarian marching drum carries
  on after it. New sounds have subtitles.
- Classes: `CampCalls` (new: the sounds, lengths and reach), `CampAlarm`, `WarDrums.crest`, `Raids`.
- Built; not played, and the sounds were checked by level, not by ear.
