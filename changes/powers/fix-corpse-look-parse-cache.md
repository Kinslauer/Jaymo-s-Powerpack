# corpse cut faces no longer re-read the corpse every frame
- **Smoother frames near corpses**: the colour of a corpse's or severed limb's cut face (heritage, bone, goo, blood colour) was worked out by re-parsing the corpse's whole saved look every frame for every corpse on screen. Andy's spark profile of 2026-12-12 showed this at about 3.5% of the render thread. Each look is now parsed once and remembered (up to 256 looks), so cut faces look the same but cost almost nothing.
- `Dismembered`: `resolveSnbtHeritage` and `resolveSnbt` read from a small cache of parsed looks (`LookInfo`).
- Built by the PR checks; not played.
