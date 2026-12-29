# scout drones - a realm at war sends one after you
- **Cross the border of a realm at war** as a stranger (not of its side, nor of a realm it has a treaty with) and about five
  seconds later a **Scout Drone** comes in from out of sight and hangs behind you: brass, one glass eye, two rotors. It never
  fires. Once it has had three seconds' look at you, up to four of that realm's guards within 56 blocks come to see, and if
  you're of the other side in the war the bell rings the alarm. Break its sight for 20 seconds, go back over the border or wait
  four minutes and it goes home. Not another for ten minutes. It isn't sent after you underground.
- **A blade breaks it** into copper scrap. **Frost, lightning or a thunderstorm brings it down whole**, and its core says who sent
  it. Use the core to **throw it back**: it flies home, and that realm sends no more after you for three days.
- `ScoutDrone`, `ScoutDrones`, client `ScoutDroneModel` and `ScoutDroneRenderer`; art from `tools/gen_scout_drone.py`. Costs a look at
  each player's chunk once a second while there's a war, and one flyer per player at most. Never saved.
- Second of the divided land's small things that work at home (docs/Divided-Land-Plan.md).
- Built and game-tested (`ScoutDroneTests`); not played, and its look in the game hasn't been seen.
