# Land made on an empty server no longer stays in memory
- Every smeltery part, casting table and chest of ours in newly made land was kept in memory after its land unloaded, for as long as nobody was in that world. They're let go with the land now.
- `FreshBlockEntities`, `LevelFreshBlockEntitiesMixin`, `NeoEventHooks`.
