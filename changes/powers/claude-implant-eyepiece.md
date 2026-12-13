# Brass eyepiece: lens on the skill bar
- With a brass eyepiece fitted, the skill bar has Brass Eyepiece: lower the lens, or raise it again (whatever is in hand).
- Lens down: Shift + Alt zooms seven times instead of four; monsters within 32 blocks show outlined red on your screen alone, and anyone else who is fighting amber; looking at an MCA villager reads their mood over the hotbar (miserable, unhappy, getting by, content, cheerful).
- The lens comes up by itself if the eyepiece is taken out. Implant moves join the bar through `combat.Takedowns#moves`.
- Classes: `implant.ImplantMoves`; client `implant.EyepieceClient`, `mixin.EyepieceOutlineMixin`; `SneakZoom`, `DarkSightGlowMixin`.
- Built in CI; not played.
