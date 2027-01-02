# People and people-shaped mobs walk on their feet
- **Walking mobs** built like a person (guards, townsfolk, zombies, skeletons, piglins, illagers, villagers, witches) keep each foot where they set it down, then lift it and set it down ahead, instead of their legs swinging to and fro as they slide along. Also sideways, backwards, turning and stopping.
- Players and endermen walk as before, and so does anything that has another pose for its legs.
- **Shoved as they walk**, they start from the step they were in, and walk on from where the shove left their feet.
- **Shoved in the middle of a spell's gesture, or as they draw or put away a weapon**, a mob catches its balance with trunk, head and legs while the arms go on. It used to stand as if nothing had happened until the gesture was over. (`BalanceDraw`)
- **Animals at a fast run** no longer drag a foot for a moment as it lands; one that bursts off from a stand leaps off. A horse's tail swings into its swish. (`BeastGait`, `BeastDraw`)
- **Killed while down**: the body starts from the way they last lay, head and all.
- Only drawing: how fast they go and where they are is as it was.
- `PersonGait`, `WalkDraw`, `LastLook`.
