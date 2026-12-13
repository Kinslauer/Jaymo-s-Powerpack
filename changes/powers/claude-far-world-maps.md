# Far worlds show their real land from deep space

From deep space, the Pale Moon, Rustfall, Glacia and the Verdant World now show their real ground instead of their painted pictures: each world's land round its middle, read from its own generator when the server starts (no chunks made), coloured by its biomes, seas and heights with hill shading, and lit from deep space's sun. A world's map is a disc laid over its ball from the north pole down, so worlds that turn (Rustfall, Glacia) turn their real land with them, the Pale Moon keeps one face to home and the Verdant World one face to its giant. The maps are kept in the world's folder and sent on joining; the painted ball shows until then.

Cinder and the Maw keep their painted look: Cinder is roofed like the Nether, so a view from above would show only its bedrock roof, and the Maw is a void of wrecks with no ground to map.

Classes: FarMap (new, server), FarMapClient (new, client), HomeMap (its map making now serves both), HighSkyClient (`farLand`, `spin`), Solar (`spin`, split out of `turned`), HomeMapClient (colours shared).

Not tested in game: the colours on each far world, the smear at each far world's south pole where the map's rim meets, and how long the four maps take to make on first start.
