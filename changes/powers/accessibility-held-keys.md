# accessibility 2 - hold a key instead of mashing, mouse-button holds, Left Alt only dodges when bound
- Andy's Game Accessibility Guidelines picks (2026-12-19), second of three.
- **Hold instead of mash**: every mash now also takes a held key as steady presses, four a second (a quick masher still gets out sooner). Covers struggling out of a grapple, an execution lock, webbing, straps, a hilt lock and being carried (`StruggleKeys`), coming round when knocked out, fainted or carried off cold (sneak, `HeldMash` in `Downed`/`Fainting`), the blade bind (attack held), the Great Ape fit, the clash of blows (attack held, `BlowClashHold` -> `BlowClash.HeldTap`) and the beam clash (X held). Nothing new on screen.
- **Holds bound to a mouse button work**: wheels and menus that close on letting go, Sneak-zoom, the dodge key, ready moves, meditate, the Chrono rewind hold, the symbiote screen and the nanite wheel read mouse buttons as well as keys now (`HeldKeys`, through SDL like the game). Mouse button names in move hints (LMB/RMB/MMB) were off by one and are fixed.
- **Left Alt** only dodges while Dodge is bound to it; rebinding Dodge frees Left Alt.
- Built; not played.
