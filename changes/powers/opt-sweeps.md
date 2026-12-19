# Nanite folk's fighting no longer walks every entity each tick
- Nothing changes in play. The Mad Tinkerer and the Swarm folk long-punch, barrage and rise over walls as before; the server keeps a list of the nanite bodies loaded instead of looking over every entity in the world each tick to find them, and looks the whole world over once a second only for a body given a nanite tag after it came in (such a body can start fighting the nanites' way up to a second after it's tagged) (`power/nanite/server/NanoNpcs`).
- Built by PR checks; not played.
