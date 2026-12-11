# stall watch - freezes of a second or more name their cause in the log
- **Nothing changes in play.** When the game or the server freezes for a second or more, the log gets one `[stall]` line saying how long it lasted and what code the game was stuck in, mixin handlers included, so the mod at fault is named. It covers the server thread (each tick) and, on a client, the game's own thread (a gap of a second between client ticks).
- Andy's fight clip of 2026-12-11 froze his game four times (up to 3.7 s) and the Deck server for 6.4 s, and neither log said why.
- `core/StallWatch`: a daemon thread samples the stuck thread's stack every 100 ms. Full reports stop after 40 a run; after that each stall gets one short line.
- Built; a 2.5 s test freeze outside the game logged the right stack. Not played.
