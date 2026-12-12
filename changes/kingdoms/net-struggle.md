# struggle out of nets
- **Nets**: a netted player can now fight their way out. Every fresh press of jump, sneak or a walk key, or a swing at nothing, is a heave (one counts every 4 ticks); 20 heaves tear the net, fewer with more Might, down to 10. Stop heaving and the tear slips back a little each half second. The old ways still work alongside: the Might save every 3 s, a blade cut, and the net rotting off after 40 s. A swing that hits someone is still just a weak blow, not a heave.
- Works on the thrown rope net, on spell webs and roots, and on Rogues' spell net (Warlord and Ranger's Throw Net).
- Each heave jerks the draped net, creaks the rope (or rustles the web) and sheds a little string; a small "Netted!" bar in the HUD focus band fills as the net tears. Netted NPCs and beasts thrash in their nets now too, only for the look: their odds of getting out are the same as before.
- Classes: `Nets` (`HEAVED_AT` attachment, Rogues net_trap struggle, NPC thrash), `Struggles` (the shared heave packet, tear count and bar, for later holds too), client `StruggleClient` (key presses, bar), `NetRender` (jerk). Lang part `struggle.json`.
- Built; not played.
