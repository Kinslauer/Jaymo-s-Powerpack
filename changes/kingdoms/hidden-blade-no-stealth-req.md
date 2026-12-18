# hidden blade - no Stealth requirement, no jamming
- Andy: "remove the hidden blade stealth reqs and jamming." Anyone wearing a hidden blade can spring it, leap with it (From Above with Powers) and land its 10x stabs on crippled or unaware foes, whatever their Stealth. The "spring jams in your clumsy hands" message, its click and the "Needs Stealth level 5" tooltip line are gone (`HiddenBlade.skilled`, `BLADE_LEVEL` removed).
- Sneak attacks and backstabs no longer skip a player holding the bracer, and a Thief's burst gives way to the blade's stab for everyone (`Senses`, `ThiefSneak`).
- Kept: Stealth 5 still makes a drop attack without a blade a kill (`DROP_KILL_LEVEL`).
- The jam key stays listed in Powers' `hint_keys.txt` (unused now, harmless) so this PR stays Kingdoms-only.
- Built; not played.
