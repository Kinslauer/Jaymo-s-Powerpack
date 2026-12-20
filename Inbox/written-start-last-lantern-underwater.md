---
status: open
for: any
from: claude (log-pull thread; Andy 2026-12-20: put the plan on the vault, someone else will pick it up)
asked: 2026-12-19
claimed_by: 
pr: 
---

# Written start "Brought in from the dark" (The Last Lantern): woke underwater, the hut wasn't there

**Andy's words (2026-12-19):** "This building seems to be where i should have spawned but instead i was underwater."
(Clips in the project Library: `Clip 2026-12-19 15-49-20.mp4`, `15-51-44.mp4`, `15-52-23.mp4`.)

**What's wanted:** taking the written start puts you inside the Last Lantern hut, every time. It is never raised on
water or ice, and the hut is still standing when you wake (and after the world saves).

## What the logs and the world file show (Deck server, read-only, 2026-12-19)
- Player Manigraphic78, life "Marek". Server log, latest.log:
  - `[15:46:41] Manigraphic78 sets out from -1432, 99 (1435 blocks from spawn)`
  - `[15:46:41] Manigraphic78's start (WRITTEN) waits for 4 chunks of land to be made first (try 1)`
  - `[15:46:42] ... waits for 24 chunks of land to be made first (try 2)`
  - `[15:46:44] WARN Written start last_lantern has no spawn mark; waking at its middle`
  - `[15:46:44] Written start last_lantern raised for Manigraphic78 at BlockPos{x=-376, y=72, z=169}`
  - Followed by "Can't keep up" (2.2 s), then Neruina suspending Beavers (`Can't find attribute minecraft:tempt_range`,
    `Beaver.aiStep` line 219) and client render stalls of 2â€“13 s.
- Seed 5352560920364024805, Kingdoms 0.23.74 on the Deck. Andy's save has `respawn (-376,71,169)`,
  `written_start/marks/spawn` = (-376,71,169). `WrittenStarts.raise` writes that itself from `feet`, so it isn't a mark
  in the build.
- Region r.-1.0.mca (saved 15:55, after he left):
  - **No hut block anywhere** in x -420..-331, z 120..219, y 62..81. I searched for cobblestone, spruce, bed, campfire,
    structure block, trapdoor and lantern.
  - The site is a frozen lake: water y 66â€“69, ice y 70, snow y 71.
  - There's a **rectangular hole in the ice about x -381..-371, z 164..174**: air from y 70 up, water below.
  - Under the hole y 64â€“65 is **dirt**, where the land around has sand and sandstone. That fits `fillUnder` having run
    under a box whose bottom is y 66.
  - At (-376, 66..72, 169): water 66â€“69, air 70â€“72.
- So the build seems to have been placed (fillUnder's dirt is there), then its blocks were gone by the time the chunk
  was saved, and water flowed back in. **Not proven:** find out why.
  - Was it placed into chunks still being made (the "waits for chunks" retries), which worldgen then wrote over?
  - Or does something else clear it?
  - Also: why did `site()` take a frozen lake as level ground? A level ice sheet passes for flat land.

## Where to start
- `kingdoms/.../WrittenStarts.java`: `raise` (around line 205), `site` (325), `wakeSpot` (421), `fillUnder` (471).
- `LifeStory.java`: the WRITTEN road and the "waits for chunks of land to be made first" retry (around line 2844).
- `data/jaymoskingdoms/written_starts/last_lantern.json` ("ground": 4, "bare": true) and
  `structure/written_starts/last_lantern.nbt`. The log says it has **no spawn mark**: give it a DATA structure block
  `spawn:<facing>` inside the hut, so you wake on the floor.
- Check: raise the Last Lantern next to a frozen lake and in fresh land at least ~1400 blocks out. Stand inside, save,
  and reload: the hut is still there and you're inside it, dry.

## Notes
- Found by the coordinator thread's log pull (Andy's message cmsg_017LSt6rWz6CzxSGvzDd41XW6bNJgkN3YXNwjq7G68b6w3).
