# Quicksoil's speed cap costs less each tick
- The server's quicksoil check gathered every entity within 48 blocks of each player into a new set every tick, in every dimension, to slow the rare fast one on quicksoil. The search now keeps only entities on the ground and moving faster than the cap, so a normal tick builds nothing (`aether/QuicksoilSpeed`). Nothing changes in play.
- Built by PR checks; not played.
