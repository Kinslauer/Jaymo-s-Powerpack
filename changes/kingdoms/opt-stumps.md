# Tree stumps and chopped logs keep their pieces instead of rebuilding them every frame
- Looks exactly the same: the same model pieces in the same order (picked by the same seed), the same bark and end-grain textures, the same tint and light.
- Less work per frame near felled trees: each stump or chopped log in view no longer looks up its biome, makes a new list, seeds a new random and collects its model's pieces every frame. They're worked out once and kept until its log, its model (after a resource reload) or its place changes; a stump that's broken, unloaded or left behind with its world drops out on its own (`ChoppedLogRenderer`).
- Built by PR checks; not played.
