# Villagers' blood moves
- `HeritageMoves.npcSunflare` and `npcThunderclap`, called by Kingdoms for Dawnborn and Stormborn villagers and townsfolk in a fight. Sunflare is the player's flash (same radius, burn, heal and blinding) with the villager's side: its foes and monsters blinded, players and villagers healed. Thunderclap is a real bolt; an awakened villager's arcs on to more of its foes nearby, as a player's does to monsters.
- `HeritageMoves.npcWoodPath`: a Sylvan villager walks the wood path to a point as a player does.
- `FrostBeam.npcBeam`: the Frostborn beam (and the vampire's Blood Gaze) for villagers, harm from the caster as magic.
- Built; not played.

# Spyglass as a bauble
- Andy: "can you make the spyglass a bauble? that way when you zoom you get the spyglass instead?" The spyglass now goes in the amulet or charm bauble slot. Zooming (Shift + Left Alt) with one worn is the spyglass's view: 10 times in, up in about two ticks, its raise and lower sounds, the spyglass overlay, hidden hands, slower mouse and no crosshair (`SneakZoom.spyglass`, `WornSpyglassMixin` makes the local player count as scoping). Kingdoms' bleeder vampires vanish through it as through a held spyglass. Without one the zoom is as before.
- Not done: the worn spyglass isn't drawn on the body, and other players don't see the spyglass held up.
- Built; not played.
