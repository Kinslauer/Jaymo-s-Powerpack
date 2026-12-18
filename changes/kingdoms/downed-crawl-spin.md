# Walkers' path help skips downed bodies
- `PathNavigationMixin` no longer runs `Unstick` (hops and the water heave), `GapJumps`, `Climbing` or `Passages` for a downed body crawling its own path (Powers' `DownedCrawl`). The heave out of the water and the stuck-hop were what flung the downed NPC on the shore into the air. `Unstick.State.reset` is public for this.
- Built; not played.
