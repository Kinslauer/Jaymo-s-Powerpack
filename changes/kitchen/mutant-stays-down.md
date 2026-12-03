# mutant zombies blown apart or beheaded stay down
- **No getting up headless**: a mutant zombie lies down when it dies and gets back up on a spare life. Blown apart, or with its head (or a half of itself) gone, it now stays down for good on the spot. It bursts into chunks there, or leaves a body like any other mob, with its loot and the kill credited as at its last death. Before, its own death never reached the point where a body is left, so it was never blown apart, and it would have got up again headless.
- Classes: `corpse/Corpses` (new `gets_up` tag, `downForGood`), `mixin/LivingEntityMixin` (the game's own death dealt past the mutant's).
- Built; not played.
