# flying fast into new land gets you about half as far again
- The game fills in the land round you in rings, a chunk behind you as soon as one ahead, so on a fast flight most of what it made was behind you by the time it was done. Now the land straight ahead of anyone going faster than 10 blocks a second (flight, elytra, a mount, a vehicle) is made and loaded first, and it stays first while you're held at the edge.
- Five flights on a cloud test server, asking for 48 blocks a second over land nobody had made: 12.4 and 13.0 without it, 19.0, 20.2 and 20.4 with it, all at 20 ticks a second.
- `core/RoadAhead`: short loading tickets along the way, looked at twice a second for each player; nothing runs on that land. Game test `RoadAheadTests`. Reason only. Built; not played.
