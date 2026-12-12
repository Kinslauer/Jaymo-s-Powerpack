# blood puddles cheaper to draw
- **Smoother frames around blood**: Andy's spark profile of 2026-12-12 put drawing blood puddles at about 8.7% of the render thread. Puddles look exactly the same, but each frame now does much less work per puddle: the soaked-in stain works out its 25 grid corners once instead of 64, allocates nothing, and full-block ground skips splitting its shape into boxes.
- `BloodPuddle.onBlock` (full-cube fast path, no `TreeSet`), `BloodPuddle.soak` (shared grid corners, reused arrays), `BloodDecals.blockSprite` (block texture looked up once per block state, cleared on resource reload).
- Built by the PR checks; not played.
