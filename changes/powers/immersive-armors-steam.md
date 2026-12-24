# Steampunk armour: the steam jet takes its own press beside your air jumps, and its gauges fade with Auto HUD

- Andy's Immersive Armors picks (2026-12-23). Conczin's Immersive Armors still ships unchanged; these are our hooks.
- "Steam double jump" (ar3): the steampunk leggings' steam jet now goes on a fresh press of Jump of its own, in turn
  with everything else that uses Jump in the air: the cloud in a bottle first, then the jet, then a power's second jump
  (Wind's air hops after that) or a sorcerer's, one each and never two on a press. A press that a bullet jump, a
  freerun cling or wall move, a late jump off an edge or a kick off a foe takes is left to that move, and in a flight,
  on a web line, gliding or riding the jet keeps still. The boots' fall brake is kept as he made it. (`client/jump/
  SteamThrustClient`, `client/compat/immersivearmors/SteamThrustMixin`)
- Fixed: jumping in the air near a steam town guard in steampunk leggings made him hop on your screen (his leggings read
  your Jump key for anyone wearing them). Now only the leggings you wear answer your key.
- "Clock and compass" (ar2): the steampunk chestplate's clock and compass by the hotbar now slide and fade with Auto
  HUD's hotbar instead of staying on screen. Without Auto HUD they show as before. (`client/compat/immersivearmors/
  SteamGauges`)
- Built; not played.
