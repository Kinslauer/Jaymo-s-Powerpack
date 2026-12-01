# Mordhau-style push and pull in combat
- **No more true combos**: a landed light blow flinches the foe for 8 ticks (no attacking) but they can raise F or dodge after 3, so the next blow of a string can be parried, blocked or dodged, not out-swung. A hit during your windup spoils your swing; a hit on its last tick is a trade.
- **Recovery**: 6 ticks after a light hit, 12 after a miss (heavies 10 and 16). F does nothing from the start of your windup to the end of release, comes back 3 ticks into a hit's recovery and stays off through a miss's. A dodge still cancels a windup and either recovery.
- **Riposte**: a parry readies a riposte, your next blow winds up in 3 ticks and can't be spoiled. A grab right after a parry (takedown, Great Ape grab) keeps half its windup instead (special cancel).
- **Feints**: F during your windup (not its last tick) draws the swing back for 1 feather, raises your guard, and you can swing again 4 ticks later. Works on held heavies.
- **Mobs fight back**: a melee mob with poise left answers your hit at once (at most once a second); breaking its poise flinches it 8 ticks and spoils its swing. Miss near one and it punishes with a quick 6-tick swing.
- **Darktide**: a parry with Darktide's guard or in Gedan now readies the riposte too. Dark Strike (R) started right after starts half charged, the blade or fist already halfway back; Undertow (V) sinks you in 4 ticks instead of 8.
- Classes: `combat/Tempo` (new), `ComboClashCompat`, `CombatManagerMixin`, `AttackTells`, `GuardKey`, `GuardKeyClient`, `Dodge`, `DodgeClient`, `Wrestle`, `ApeGrab`, `DarktideMoves`, `DarktideGuard`, `DarktideGedan`.
- Built; not played. Of the powers only Darktide takes the special cancel so far; piglins and hoglins don't answer.
