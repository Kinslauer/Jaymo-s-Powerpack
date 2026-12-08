# Fiery Combat animations and combat feedback
- **Weapon bodies**: fieryabyss's sword, rapier, greatsword and gauntlet stances, moving/standing guards and alternating parries now play in third person, alongside ported stun, roll and backward-roll clips. Existing first-person arms stay intact.
- **Combat feel**: credited Fiery metal, hit, slam and weapon recordings play from ordered server feedback packets, with every co-tick event preserved, plus textured spark and ring flipbooks. Guarded hits do not produce the red damage-edge flash.
- **Impact frames**: a perfect parry, clash win or finisher briefly makes the world high-contrast monochrome with an orange ring. The existing impact-frames client setting disables it.
- **No readouts**: the guard timing bar is no longer registered; no combat text was added.
- Fiery Combat by fieryabyss, ported with the creator's permission; see `licenses/fiery-combat/CREDIT.md`. Converters and sources are under `ports/fiery-combat/`.
- Built and asset-checked; not played in game. Server state and ordered feedback packets are integrated by the sibling server track.
