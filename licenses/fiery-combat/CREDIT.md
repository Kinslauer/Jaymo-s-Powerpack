# Fiery Combat (fieryabyss)

"Fiery Combat", a Minecraft Bedrock add-on by fieryabyss (CurseForge; https://www.patreon.com/fieryabyss). Its page says
"All Rights Reserved unless otherwise explicitly stated." Andy (2026-12-08): "We have been asked by the creator to port
the mod, so we have permission."

Jaymo's Powerpack ports from it, under that permission: player and NPC combat animations (guard, parry, stance,
stunned, roll and backward roll), its combat numbers and rules (guard, parry, poise, clash, slowed swings), and its
sounds and particles. Each ported class or file names its Fiery Combat source.

The animation converter is `ports/fiery-combat/convert_animations.py`. `convert_feedback.py` carries the unmodified OGG
recordings for metal clashes/guards, slams, blunt/slash hits and weapon whooshes, and splits the `parry.png`,
`clash.png` and `circle_48.png` sheets into the particle frames under `assets/jaymospowers/textures/particle/fiery/particle/`.
The impact-frame shader and orange HUD burst are our own art, not Fiery's impact-frame model. Thank you, fieryabyss.
