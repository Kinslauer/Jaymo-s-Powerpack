# Structure searches no longer freeze the server waiting on a chunk read
- **Crash fixed**: setting out on a life story froze the Deck server for 90 s and the watchdog ended it
  (2026-12-02 21:54). Scout's structure search asks vanilla's structure check what a made chunk holds, and that check
  waited on the server thread, with no time limit, for the chunk's saved data while c2me's workers were busy making land.
- `ChunkReads` + `StructureCheckReadMixin`: on the server thread that read now waits at most 0.5 s (1 s a tick in all).
  A read that runs out of time ends as vanilla's failed read does ("one could start here", nothing cached), so Scout's
  prediction answers; reads are then skipped for 30 s. Everything else about the check (caches, datafixing, references)
  stays vanilla's. Covers every search through the check: Scout in Kingdoms and Powers (Z-Fighter starts and chapel),
  explorer maps, /locate. Other threads wait as before.
- Built; not played. Not tested with a jammed read queue.
