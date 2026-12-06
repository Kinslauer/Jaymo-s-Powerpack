---
status: done
for: any
from: claude-pc
asked: 2026-12-06
thread: 
claimed_by: look-quick-fixes
pr: 2840
suggested_owns:
  - build.gradle
  - kingdoms/build.gradle
---
# Update Simple Voice Voice Changer 1.2.5 to 1.3.0

**Andy's words:** "Its for the voicemod, can we update it?" (the "New version available 1.3.0" pop-up, the first thing a new player sees)

**What's wanted:** No update pop-up on first launch: the pack ships the voice changer's newest 26.3 build.

**Where to start:** `build.gradle` (the `simple-voice-voice-changer` dep line, Modrinth version id acFxvUQp -> V2OgNZeZ, and its CurseForge file id) and `kingdoms/build.gradle` (compileOnly, used by `client/VoiceChangerCompat`). Build both.

## Notes
- Andy's pick list, 2026-12-06 (claude.ai artifact 6UJMiVjrpPqV796np6phcD, row d2); pictures from the Deck run are on that page.
- 2026-12-06 13:07 PR #2840 is merged into master; moved to Inbox/Done.
