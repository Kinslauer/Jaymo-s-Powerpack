# Xeno-Band as a wearable wrist bauble
- Both the Xeno-Band and the Rival Band are now wrist baubles (`jaymospowers:baubles/wrist`) you can put on and take off freely, by right-clicking in hand or placing them in the worn panel's wrist slot.
- Someone without a power gets all of the band (full charge, mastery, ascension and Ultimates), and taking it off remembers their Xenoform progress for when they put it back on.
- Someone who already has another power can now wear the band too, at half its charge and without Ultimates; taking it off returns their own power with its mastery and fate untouched.
- Aliens, reforges, modules, skills and looks are kept on the band item itself as they change, so taking the band off, swapping it, dropping it on death or tearing it off a downed wearer always keeps everything the band learned. Existing wearers from older saves are moved into the wrist slot on join.
- Whoever wears the band counts as having its power everywhere: the Xenoform costume, tips, dodges and the Tuning Fork ask `Powers.activeId`. A power that comes to someone while they wear it no longer loses what the band had learned.
