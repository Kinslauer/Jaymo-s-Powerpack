# finished land out to 1,000 blocks is sent for Distant Horizons to draw
- Andy's fast flight picks (2026-12-27): "Send it out to 1,000 blocks". Distant Horizons only had a server's land where you'd already been. Now your game asks the server for the finished chunks it's missing, nearest first, out to 64 chunks, and hands them to Distant Horizons (`farland/FarLand`, `client/farland/FarLandClient`).
- The server reads them from the world's files, loads and makes nothing for it, and sends a thin copy: what can be seen from outside whole, everything buried as solid rock (`ThinLand`). Players come first: it stops while ticks average over 45 ms (it falls behind at 50) or anyone still has land to come, and sends ten chunks a second at most for everyone together.
- What your game has is kept in Distant Horizons' own folder for that server. On a new world on the same server it's all asked for again, so the last world's far land gets covered over.
- Nothing is asked for in low-end mode (it hides far land) or outside the Overworld. Dedicated servers only; no settings, no text.
- Reason only. Game tests `FarLandTests`. Built; not played.
