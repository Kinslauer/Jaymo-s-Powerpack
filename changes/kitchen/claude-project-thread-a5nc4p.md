# bare ribcage - a skeleton's ribcage is taken in one hand and tossed, thrown or set down like a head or a limb
- **A bare ribcage** (a skeleton's body, or one rotted to the bone, with its skull and all four limbs gone; Andy's picks, 2026-12-18) is taken up in one hand by the spine at once with a right-click, no hold. In hand: tap right-click to toss it a short way, hold and let go to throw it harder (full after 1 s), Shift + right-click to set it down on the block you look at; at the air nothing happens. A butcher block, campfire or horse doesn't take it.
- Only with Jaymo's Powers (its held parts work the same way); Vanilla+ is unchanged.
- `corpse/CorpseEntity` (`bareRibcage`, `oneHanded`, `takeUp`, `tossHold` tap share, pickup hint `message.jaymoskitchen.corpse.ribcage`), client `mixin/MinecraftUseMixin`, `client/corpse/TossHoldClient.startPlain`.
- Built; not played.
