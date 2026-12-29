# past days - every day of the Overworld is kept
- **Nothing to see yet.** This is the first part of going back in time (Andy, 2026-12-29): from the first start with it, every Minecraft day of the
  Overworld (with the Aether and the Nether stacked on it) is written down, so it can be walked into once the next parts are in. Days before that can't be had.
- **What's kept** (`past/PastDays`, `PastStore`, `PastSection`, in the world's `jaymospowers/past`): the day each chunk was first in a player's view (land
  made ahead doesn't count; what was already lived in counts as found on the first day), a copy of each sixteen blocks cubed the first time something in
  it changes on a new day, chests and all, and where players walked, twice a second.
- **What isn't:** growing, melting, flowing and grass spreading aren't changes, so those may look like today's. Paintings, item frames and animals aren't kept.
- **Room:** it stops at 5 GB, or with under 15 GB free on the disk. Each day's cost is in the server's log ("Day 12 is kept: ..."); `/past` says it now (operators).
- Built and game-tested; not played, and not tried on the Deck.
