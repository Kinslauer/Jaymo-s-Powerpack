# ops see locked starts locked again
- **Life story**: being an op no longer opens any start. An op sees the same locked starts as any player (the "Locked" count and greyed cards on "What sets you on the road now?"), and the server refuses them the same way (`RoadLocks.allowed`, `RoadLocks.opened`). The op check `RoadLocks.op` is gone.
- The peoples on "Raised by another people" and the havens on "Born in a haven" no longer open for ops either (`RaisedPeoples.open`, `RaisedPeoples.havenOpen`).
- `/kingdom roads unlock <start|all>` still opens starts for everyone (including those two cards' peoples and havens), and `/kingdom roads lock` still shuts them.
- Built; not played.
