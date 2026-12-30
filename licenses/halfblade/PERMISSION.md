# Halfblade (Vis)

Halfblade 1.0.0 (Fabric 26.3, from the pack "Halfblade-100-Agents"). The jar's own licence field says All-Rights-Reserved.

Andy (Kinslauer) asked Vis on Discord whether they minded Andy decompiling the mod, and maybe using its ElevenLabs voices too. Vis
answered: "Not at all, just give me a shout if you need any tweak to the script! [...] feel free to rip those ElevenLabs voices
whenever you want." Andy said on 2026-12-29 that the permission covers everything, not just the voices, and kept a screenshot of
the exchange.

What is taken from it, rewritten on our own systems:

- Jaymo's Kitchen, `MobRagdolls.hover`: how a body held by telekinesis follows the hold, a spring that is lazier the heavier the
  body, and the dip as its weight is first taken (Halfblade's `Grasp` and `Swing`). The limp limbs are our own ragdolls.
- Jaymo's Kingdoms' cutscenes, `StageClient.sway`: the mix of noise that shakes the camera, and the noise itself (`Cam`, `Noise`).
  `SceneCamera`'s `eyes` and `path` shots follow the way its scenes (`*Cut`) are filmed.

- Twelve of its recorded voice lines, unchanged but for their names, in `kingdoms/src/main/resources/assets/jaymoskingdoms/sounds/voice/halfblade/`,
  with their words (`lang/parts/spoken-lines.json`), said by townsfolk (`SpokenLines`).

None of its other sounds, models, textures or scenes are used so far. Vis is credited in
`src/main/resources/assets/jaymospowers/texts/credits.json` and `docs/PackPage-Credits.md`.
