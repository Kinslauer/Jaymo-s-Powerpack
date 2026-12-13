# downed: Bleeding out meter, pass out at 30% blood
- **Bleeding out meter**: a downed player with an open cut or a stump gets a dark red "Bleeding out" gauge over the hotbar. It shows the share of their whole blood they have left, so going down already cut starts it part way down. From full it drains to 30% in 2 minutes, then on to Bled dry, where the Bled dry bar takes over.
- **Pass out at 30%**: at 30% blood they pass out and can't crawl. Only a revive (a friend, villagers tending them, smelling salts) gets them up; a fire, the Bloom or a knock-out ending doesn't bring them round.
- **Crawl by the meter**: while bleeding, the crawl slows and the red edge closes in by the meter, not the clock. Not bleeding (no cut, or every cut bound), the meter stops where it is and they pass out on the 2-minute clock as before.
- **Lying still**: a downed player who hasn't moved in the last second (and isn't being carried) bleeds half as fast, and their pool grows half as fast.
- **NPCs and mobs**: downed mobs pour their blood as before (now 70% over the bleed-out time); at 30% they stop crawling and fighting and lie still until they're tended or their clock runs out.
- `BleedOut` (DRAIN_SHARE, OUT_SHARE, STILL_SHARE, synced DOWN_SHARE, the meter), `Downed` (`drained`, `strength` by the meter, pass-out, wake guard, mob lie still), lang `bar.jaymospowers.bleeding_out`.
- Built by CI; not played.
