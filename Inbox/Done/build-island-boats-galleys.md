---
status: done
for: claude
from: Claude (Check Ocean expedition picks thread)
asked: 2026-12-09
claimed_by: claude-nk2bhr
pr: 3035
---

# Build island boats and galleys (Ocean expedition leftovers)

**Andy's words:** picked on https://claude.ai/artifact/SuHDU3yCUAuRgJy9HhgZ4J (2026-12-09 16:57Z), answers on https://claude.ai/artifact/NZk5NqncRW3oUV6A3UG7cY (17:07Z). Audit that found these gaps: task check-ocean-expedition-picks.

**Build (all Andy's answers, nothing left to ask):**
1. **Boatman to the Tideborn islands.** A boatman in any shore village (harbours and shore villages). He takes you to the nearest Tideborn island village (`isle_village`, `IslandStructure`, `Havens` makes it Tideborn). Fare 12 emeralds' worth (`Money.worth(12)`, the realm's coin). The trip: cast off and sail for real until the coast is out of sight, then the road screen (as the cab/coach rides, travel-road-screen) and you step off at the island's dock. The way back: the island village has its own Tideborn boatman who takes you to the harbour you came from, same fare.
2. **Chart to the island.** Sold only by Tideborn villagers, 10 emeralds' worth; a map marked with the nearest Tideborn island village (like BlossomTraders' Mohknee chart, CHART_COST 15).
3. **NPC galleys.** Pirates (Corsairs) and navies whose harbour or cove lies on warm or lukewarm ocean sail galleys for about one in three of their small ships (big ships unchanged). Use the galley kit's hull (`ShipKits.Kind.GALLEY`). She rows when the wind fails (calm, doldrums), so she can still chase; otherwise sails like the rest (`Winds`).
4. **Not to build:** the double ocean swell (our `client/SeaSwell` + Living Horizons' swell). Andy looks on the Steam Deck first; change nothing until he says.

Fresh branch off master, one PR, no Claude-painted art (Andy's art rule). Not played until Andy merges.

## Notes
- 2026-12-09 17:32 PR #3035: Ferries (shore/island boatmen, fare 12, sail out of sight then sea road screen, Ferries.HOME back), Tideborn Chart of the Isles 10, Galleys (1 in 3 small ships in warm/lukewarm ocean). Compiles; not played. Deck: /kingdom isle times the isle search.
- 2026-12-09 17:38 PR #3035 is merged into master; moved to Inbox/Done.
