# logging out while downed wakes you; player-left handlers run on the server thread
- **Logging out downed**: leaving while your wake was under way (or lying left for dead) now wakes you where you lie, hurt
  as the cause left you, instead of throwing "ThreadLocalRandom accessed from a different thread" and dropping the wake.
- **Every player-left handler** (Powers, Kingdoms, Kitchen and other mods) now runs on the server thread, just before the
  player is taken out of the world and saved, instead of on the network thread the moment the socket closed. So what they
  change (the wake, a dropped body, a held death let go) is saved with the player and can't race the server tick. A
  handler that throws there is logged, not let through to crash the server.
- Classes: `mixin/LeaveOnServerThreadMixin` (wraps Fabric's `AbstractNetworkAddon.handleDisconnect`),
  `mixin/ServerPlayNetworkAddonAccessor`, `core/wounds/Mortality` (came-to-where-lying injury guarded).
- Built; not played.
