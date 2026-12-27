# New towns no longer hold the server up while they look for a site
- **Flying over new towns**: a farming town that lacks a mill, a butcher or a healer (and a town in tornado country without a storm cellar) looks for a site for it soon after its land loads. That search tried up to hundreds of sites, three designs each, all in one tick. On a test server with the whole pack, a flight over new land had one of these take a 1.5 s tick by itself. The search now takes about 8 ms of a tick and goes on in the next ones, as the builders' own planning already did, so the same buildings go up on the same kinds of sites, a little later.
- `TownNeeds` (SEARCHING), `StormCellars`, `Planner.plan` (forced searches keep their own place, so the builders' planning isn't woken by them).
- Built; not played.
