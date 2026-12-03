# downed bodies: no more lying through each other
- Andy (2026-12-03): "dead bodies still seem to be clipping, can they ALL have collision?" The downed lie their length along the ground, but the game only pushes people apart by their narrow standing boxes, so two who went down side by side lay one through the other. A downed mob lying across another downed body is now eased off it sideways (up to 0.06 blocks a tick) until their lengths only touch; against a downed player, the mob does all the moving (`DownedSpacing`).
- Severed heads and limbs come down on bodies lying under them (Kitchen's corpses, the limp, the downed) instead of through them (needs the Kitchen from this same change).
- Not covered: two downed players (each player's own client moves them).
- Built; not played.
