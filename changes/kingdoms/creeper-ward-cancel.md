# creeper ward no longer crashes the server
- **Court wizard creeper ward**: when the ward fizzled a creeper, the server crashed (the blast hook tried to cancel an
  explosion it was not allowed to cancel). The ward now stops the creeper itself just before it goes off, so the fizzle
  plays and nothing blows up. Creepers that get through still blow up and the ward still puts the blocks back.
- New `CreeperWardMixin` (cancellable, on `Creeper.explodeCreeper`); `ServerExplosionMixin` keeps the horse and
  villager reactions only.
- Built; not reproduced or played in game.
