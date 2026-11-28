# Shift + Left Alt zoom, take three: zoomed where the projection is built
- **Andy (2026-11-28, on Powers 0.28.60, which has #2359): "shift alt now does Nothing at all. I rebound zoom to C and it
  has the old bug, where the gui shifts but there is no zoom."** Both zooms changed the camera's field of view inside
  `Camera#calculateFov`: OK Zoomer's, and ours, which ran last there (priority 3000). In his game something still undoes
  a change made there. Our zoom never touches the HUD, so with the zoom undone it shows nothing at all. With OK Zoomer only
  its HUD scaling shows.
- **The zoom now narrows the field of view as `Camera#update` hands it to `setupPerspective`**, which builds the world's
  projection (`ZoomFovMixin`, a `@ModifyArg` on that call). That is after `calculateFov` and every mod's change to it.
  Same gesture, same 4× zoom, same 8-tick ease in and out, same slower mouse.
- **The cause is still not proven.** The mods in his Prism instance that hook `calculateFov` are OK Zoomer, TaCZ (its
  Fabric port runs the world's field of view through a smoothing filter), Shoulder Surfing, JI AFK Cinematic and Combo
  Clash. None of them, nor Sodium's or Iris's projection hooks (shaders are off), was seen undoing it in their code.
- **New log line for the next try:** fully zoomed, once a hold, `latest.log` says `Zoom: fully in, the camera's field of
  view A drawn at B (x4.0)`. No line means the gesture never zoomed in. A line with B a quarter of A but no zoom on
  screen means something past the projection undoes it.
- Built in CI; not played.
