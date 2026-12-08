# Fiery Combat animations for humanoid NPCs
- **Humanoid fighters**: fieryabyss's four weapon stances, moving/standing guards, alternating parries, stun and recoil clips play through Kingdoms' existing mob animator. NPC dodge rolls use the ported roll, with the backward clip when movement shows a retreat.
- **Illagers included**: their separate arm parts are exposed for the clips instead of leaving their arms folded.
- The clips are generated into Kingdoms by `ports/fiery-combat/convert_animations.py`; Fiery Combat by fieryabyss is used with the creator's permission.
- Built and asset-checked; not played in game. Powers supplies the state and clip choice through the client bridge; the sibling server track publishes it.
