# Power parity 2: Web Slinger (payout, C zip-kick, B air-yank juggle, symbiote arms swap)

Web Slinger now has stylish-combat parity across its kit:

- **Flourish payout** (`WebPower.flourish`, `WebShooters.fire`): each Flourish tier shaves ticks off Zip and Yank cooldowns every second and adds a per-tier chance to save web shooter fluid on each shot.
- **C entity zip-kick & symbiote corruption** (`WebPower.onUltimate`, `WebZipStrike`, `WebAscension`, `WebSymbiote`): pressing `C` once Zip is unlocked zips feet-first into a locked-on or aimed creature for a staggering kick that rebounds you airborne for a jump cancel (ascended Web Strike still takes priority when ready). Bonding any symbiote strain except Anti (`WebSymbioteStrain.WHITE`) now corrupts Web Slinger, and purifying to Anti purifies the power.
- **Upward yank juggle & manual midair B upkeep** (`WebPower.yank`, `WebLead`): `Sneak + B` yanks a foe straight upward into the air; hits while they are airborne hold them up briefly (and hover an airborne slinger with them). There is no automatic pull-back—press `B` from midair to manually yank the foe back up to you and reset the air-hold counter to keep the combo going.
- **Mid-string symbiote weapon arms swap** (`WebMorph`, `WebSymbioteClient`, `lang/parts/web.json`): while in the symbiote suit or Living Armor, tapping `X` cycles the tendril weapon arm (Blade, Hammer, Whip, Claws) mid-string without breaking the combo (`SwapString.modeChanged`) and morphs an active gather in place; holding `X` still opens the symbiote radial menu.

Built cleanly with `./gradlew.bat build --no-daemon`; not yet tested in-game or in multiplayer.
