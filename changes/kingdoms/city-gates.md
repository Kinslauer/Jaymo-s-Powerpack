# city gates - walled cities shut at night, manned towers, a watch on the walls
- **Gates** (`CityGates`): a walled city's gates stand open by day and shut at dusk, and the moment a siege of the city
  starts. Shut, the portcullis comes down at the passage's outer end and heavy plank doors close behind it; the chains and
  doors are heard from the guard room. By night a player on foot at a gate is let through, and it shuts again behind them;
  never while the city is besieged. A shutting leaf never closes on someone standing in it.
- **Manned wall**: every tower roof becomes one of the realm's archers' posts, so it takes on archers for them
  (`WalledTowns.post`, `WallArchers`) and a prosperous realm sets its bolt throwers there (`WallEngines`). Each gate's guard
  room is the first post a standing guard takes, facing out of the gate. One town guard in three walks the wall walk as
  the watch, a stop halfway along each stretch between towers (`GuardBeats`, `CityWallPlan.rampart`).
- **Engine yard**: a wealthy realm keeps a trebuchet on open ground behind the wall beside a gate, crewed by one of its
  archers. While the city is besieged it throws at the besiegers' engines outside the wall (`SiegeEngine` wall aim,
  `CityGates.enemyEngine`). It goes if the realm grows poorer. Bolt throwers no longer count the trebuchet toward their
  number.
- **Fix to the walls**: arrow slits in the gallery and the towers were two blocks high, so a person could climb out
  through them (the walk-through found a way out of a lake town with every gate shut). They are one block high now, at
  the eyes of someone stood in the gallery.
- `tools/city_walls/WallWalk.java` now also checks every tower post, guard room and watch stop can be reached, and shuts
  every gate to check nothing outside can be: 240 rings pass.
- Built; not played. Not checked in game: guards taking the guard rooms and the wall walk (their way up is the gatehouse
  and tower stairs), the trebuchet finding open ground, and the sounds.
