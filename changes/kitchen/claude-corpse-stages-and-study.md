# bodies rot in one piece: swelling, bursting, drying, bones
- **One sequence** (Andy, 2026-12-31, after a Red Dead Redemption 2 clip): a body goes pale and its belly swells, the belly bursts (a quiet squelch) as the first sores open there, the sores spread to the limbs with hands and feet last, what's left dries to hide and shrinks onto the ribs with the skull bare first, then only bones are left. How long a body lasts, when its meat spoils and when the dead get up are unchanged.
- **Dead villagers rot**: MCA draws people as skin, clothes, hair and face layers, and the rot was only painted on a body model it never draws, so they lay fresh until they were a skeleton. Each layer now rots its own way: clothes stain and wear into holes, hair falls out, eyes sink to dark sockets.
- **Bones match the body**: a skeleton left by rot has scraps of dried hide on it. Red scraps are kept for bodies that were eaten or butchered.
- **No swelling** for a body that was cut open, gutted, eaten or burnt, nor with streamer safe on.
- **Eaten bodies** keep the bone that was bared as the rest of them dries.
- `Wear` (swelling, drying, `DRY_BIT`), `Decay`, `CorpseEntity#rotShare`/`#swell`, client `RotPaint`, `Swell`, `McaRot`, `McaLayerRotMixin`.
- Stages looked at in an offline render of the player and cow models; not seen in game. GeckoLib bodies are painted as before and don't change shape.
