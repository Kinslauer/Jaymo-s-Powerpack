# Waking in daylight and waiting for chosen starts

New players no longer wake into night after character creation or slow start loading, and the start-loading pipeline and hold screen no longer give up on a chosen start while its land is still generating.

- **Daylight on wake (`StoryBegin`)**: The Overworld clock is paused while every online player is still in character creation, start loading, or waiting on Begin Journey, so a slow start search does not turn day into night behind the loading screen. When a player clicks Begin Journey with nobody else out in the world, the clock resumes and advances dusk or night to morning daylight.
- **No automatic give-ups (`StoryGround`, `StoryHoldScreen`, `FarmhandWake`)**: `StoryGround.ahead` (both overloads for chosen starts), `StoryGround.harbour`, `StoryGround.milestone`, and `StoryGround.citadelWhenLoaded` now wait as long as chunk generation takes instead of timing out, and `StoryGround.foundInVillage` keeps its timer fresh while chunks are still loading. `StoryHoldScreen` no longer times out while chunks around the player have not yet arrived on the client, and `FarmhandWake` does not expire while waiting behind the hold screen.
- **Written start placement (`WrittenStarts`, `LifeStory`)**: `WrittenStarts` now requests every unloaded chunk overlapping a build's footprint and 1-block margin, and `LifeStory` tries multiple candidate spots for `Start.WRITTEN` before giving up.
- **Not tested in-game**: Verified by compiling Kingdoms and running `tools/pr_checks.py`; not played in a live client or server session.
