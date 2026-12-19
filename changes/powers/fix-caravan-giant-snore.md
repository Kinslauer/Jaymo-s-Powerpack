# The caravan's sleeping giant snores again
- The sleeping giant on a Z Fighter caravan escort was meant to snore every 2 seconds but, in most sessions, never did: the check used the world's game time inside a walk paced by the server's tick count. It now uses the server's tick count (`power/zfighter/ZFighterEscorts`).
- Built by PR checks; not played.
