# interact outline - fades in and out, and lies flat over a downed body
- **The interact key's gold outline** now eases in as something becomes the key's, holds for about a second, and fades away; it's softer than before (three quarters strength at most). The "X: ..." prompt beside the crosshair stays as long as it applies. Looking away and back, or walking up to something new, shows the outline again.
- **On a body lying down** the outline fits the body, not the standing hitbox: a limp ragdoll or a corpse by its bones, and someone downed (with Jaymo's Powers) by how they lie, read through the object share key `jaymospowers:lying_box`.
- Classes: `client/interact/InteractKey` (`fade`, `corners`, `FADE_IN`, `FADE_FROM`, `FADE_GONE`, `OUTLINE_ALPHA`, `LYING`).
- Built by CI only; not played.
