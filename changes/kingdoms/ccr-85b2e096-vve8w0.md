# Reactor Implant - notebook gadget and the Implant perk
- **Reactor Implant in the notebook** (`Mimic.REACTOR`, with Jaymo's Powers only): studied like every other gadget, by seeing an Octo Core's arms out (another player's, or your own), then built at a bench (6 iron, 2 pistons, 4 copper, a block of redstone). The Mad Tinkerer sells it and teaches its drawing like the rest. The item is Powers' (`jaymospowers:reactor_implant`).
- **Implant** perk (Tinkerer tree, row 3 col 4, level 15, 3 points): lets a Tinkerer put a Reactor Implant into a chest, their own or someone else's. Powers asks `TinkerPerks.implanter` by reflection.
- **The Mad Tinkerer's fee** for putting one in: 15 silver in the coin of the place (`MimicBench.implantFee`, `implantPrice`, called from Powers' talk menu).
- **Gear talk**: the Rig folk notice now comes from Powers' `Rig.seenWorn`, so an implant counts when no chestplate covers it, and not under one.
- Classes: `tinker/Mimic` (`REACTOR`, `foreign`, `listed`), `tinker/MimicGadgets` (`gadget`), `tinker/MimicBench`, `tinker/MimicStudy`, `TinkerPerks`, `trees/TinkererTree`, `PowersCompat` (`octoArmsOut`, `rigWorn`), client `MimicBenchScreen` (lists `Mimic.listed`, data by ordinal), lang.
- Built; not played.
