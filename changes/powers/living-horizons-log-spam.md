# Living Horizons' world light compiles; a broken post effect no longer floods the log
- **Living Horizons' world light** (its sun-light pass, `livinghorizons:post/world_light`) never compiled on 26.3: its
  shader names a variable `cast`, a word GLSL keeps for itself, and 26.3's own shader compiler stops at it. The game
  tried again every frame, ~60 log lines a frame, until Prism stopped reading the log at 100,000 lines (Andy's
  latest.log: 285 MB, 52,851 tries in 26 minutes). `client/mixin/ShaderReservedWordMixin` renames that word in any
  shader as the game reads it (in memory; Living Horizons' jar is untouched), so the pass now compiles and its world
  light shows for the first time.
- **A failed post effect is tried once per resource load** (`client/mixin/FailedPostChainOnceMixin`): Remove Reloading
  Screen hid such failures from vanilla's "don't try again" memory, outside reloads too, so any broken full-screen
  shader would be compiled and logged every frame. F3+T or a pack change still gives it a fresh try.
- Compiled; the fixed shader compiles to SPIR-V with glslang (the original fails on the same line as in game). Not played.
