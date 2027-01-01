# The bodies' two proofs

Test only. They answer, for any two versions: does a guard stop, and a blow land on, exactly what it did; and is a big fight any
slower. Nothing here is shipped, and nothing here changes the game's own code.

**To play them again:** put the versions' full commit ids in `request.json` and push `claude/flesh-perf-probe`. `old` is the version
to be held to, `new` the one under test, and `base` the master the new one grew from, so what master itself changed isn't laid at
the new one's door. Jars are built once a commit. The numbers come out as the run's artifacts (`report`, `grid-*`, `code`).

| file | what it does |
|---|---|
| `JarDiff.java` | Compares two built jars method by method, as compiled code, and says which of it a server can run. |
| `rig/.../PerfPowers.java` | Powers: every stroke, guard, bash and shield pose on both hands, 25 looks, on the ground, crouched, in the air and riding; blades against guards and the bodies behind them; whole bouts; what a broken posture does. |
| `rig/.../PerfKitchen.java` | Kitchen's own copy, which runs only without Powers: limbs, lines through them, blows at a raised guard, bashes, kicks and shoves. |
| `compare.py` | Compares two versions' grids by checksums of the raw bits. The job also puts 0.000000000001 blocks into one guard to show that's seen, and plays the same version twice. |
| `rig/.../Crowd.java` | The fight: 60 armed mobs in pairs and 20 beasts in a yard, 4 shoves asked for a tick by the game's own shoving code. |
| `rig/.../PerfServer.java` | Times whole server ticks with four players by, counts what one of them is sent, and what one shove alone sends. |
| `rig/.../PerfClient.java` | A real client watching the same fight: three pictures a tick and the client's own tick. |
| `analyse.py` | Medians, 95th percentiles, spread, and the change with a 95% range from drawing machines and runs again. |
| `Hot.java` | Where a thread's time went in a recording, our own methods first. |

**What the times can't tell.** They come from a rented four-thread PC that draws by its processor, not its graphics chip. So only
the drawing thread's own processor time is compared, never pictures a second, and nothing here says what the graphics chip does.
On a Steam Deck every figure is another; a share (new over old) carries over only roughly.
