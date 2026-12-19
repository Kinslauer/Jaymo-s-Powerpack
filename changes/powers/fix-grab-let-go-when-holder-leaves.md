# A grabbed body is let go when its holder leaves
- If a player holding a mob limp disconnected, timed out or changed dimension, the mob was never let go and hung frozen where the hands were until its chunk unloaded. The hold's end now finds the body in any loaded level and lets it go (`combat/Seize`).
- Built by PR checks; not played.
