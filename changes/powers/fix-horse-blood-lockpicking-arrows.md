# bug blood cap and no stuck arrows on severed limbs
- **Bug blood**: stomped bugs (`jaymoskingdoms.squashed`) no longer trigger a second full hit spray in `BladeBlood.hit`; stomp splats are reduced (`SQUASH_DROPS = 1`, `SQUASH_FLECKS = 1`, `SQUASH_SPLAT = 0.35F`), and normal hits on bug-blooded mobs cap drops, stains, pool size, blunt pools, and screen spatter (`BladeBlood`).
- **Severed limbs**: detached limb render states clear stuck arrows (`StuckArrowsLayer.KEY`, `avatar.arrowCount`, `avatar.stingerCount` in `SeveredPartRenderer`) and skip `LodgedLayer` whenever `Dismembered.ONLY` is set.
- Built; not played.
